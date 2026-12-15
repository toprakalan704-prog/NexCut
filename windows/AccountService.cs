using System.Diagnostics;
using System.Net;
using System.Net.Http;
using System.Net.Http.Headers;
using System.Reflection;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
namespace NexCut;

/// Optional Google sign-in for NexCut Studio through Supabase Auth.
///
/// Flow: OAuth 2.0 authorization code + PKCE in the user's default browser (never an embedded
/// webview), redirect to a loopback listener on 127.0.0.1, then exchange the code with Supabase.
/// Only the refresh token is stored, encrypted for the current Windows user with DPAPI.
/// Nothing here runs unless the user opens the Account window. Editing never depends on it.
sealed record AccountUser(string Email,string? Name);

sealed class AccountService:IDisposable
{
    // Register exactly these redirect URLs in Supabase (docs/AUTH_SETUP.md). The first free one is used.
    public static readonly int[] LoopbackPorts=[53682,53683,53684];
    static string TokenFile=>Path.Combine(Local.Root,"account.bin");
    static readonly byte[] Entropy=Encoding.UTF8.GetBytes("NexCut Studio account v1");

    readonly HttpClient http=new(new SocketsHttpHandler{AllowAutoRedirect=false,UseCookies=false}){Timeout=TimeSpan.FromSeconds(20)};
    readonly string url,key;
    string? accessToken;
    public AccountUser? User{get;private set;}

    public AccountService(){
        url=Setting("NexCutSupabaseUrl").TrimEnd('/');
        key=Setting("NexCutSupabasePublishableKey");
        http.DefaultRequestHeaders.UserAgent.ParseAdd("NexCut-Studio");
    }

    /// Public build-time values from windows/account.local.props (gitignored). Empty = sign-in disabled.
    static string Setting(string name)=>typeof(AccountService).Assembly
        .GetCustomAttributes<AssemblyMetadataAttribute>().FirstOrDefault(a=>a.Key==name)?.Value?.Trim()??"";

    public bool Configured=>url.StartsWith("https://",StringComparison.Ordinal) && key.Length>0;

    /// Uses a stored refresh token (if any) to get a fresh session. Returns false if there is none.
    public async Task<bool> Restore(CancellationToken stop){
        if(!Configured || !File.Exists(TokenFile))return false;
        string refresh;
        try{refresh=Encoding.UTF8.GetString(ProtectedData.Unprotect(await File.ReadAllBytesAsync(TokenFile,stop),Entropy,DataProtectionScope.CurrentUser));}
        catch(CryptographicException){Forget();return false;}
        var session=await Token("refresh_token",new{refresh_token=refresh},stop);
        if(session==null){Forget();return false;}
        return true;
    }

    public async Task<string?> SignIn(CancellationToken stop){
        if(!Configured)return "Sign-in isn't set up in this build.";
        var verifier=Base64Url(RandomNumberGenerator.GetBytes(48));
        var challenge=Base64Url(SHA256.HashData(Encoding.ASCII.GetBytes(verifier)));
        using var listener=new HttpListener();
        string? redirect=null;
        foreach(var port in LoopbackPorts){
            var prefix=$"http://127.0.0.1:{port}/callback/";
            try{listener.Prefixes.Clear();listener.Prefixes.Add(prefix);listener.Start();redirect=prefix.TrimEnd('/');break;}
            catch(HttpListenerException){}
        }
        if(redirect==null)return "Couldn't open a local sign-in port. Close other apps and try again.";

        var authorize=$"{url}/auth/v1/authorize?provider=google"+
            $"&redirect_to={Uri.EscapeDataString(redirect)}"+
            $"&code_challenge={challenge}&code_challenge_method=s256";
        Process.Start(new ProcessStartInfo(authorize){UseShellExecute=true});

        string? code=null,error=null;
        using(var timeout=CancellationTokenSource.CreateLinkedTokenSource(stop)){
            timeout.CancelAfter(TimeSpan.FromMinutes(5));
            using var unblock=timeout.Token.Register(listener.Stop);
            try{
                while(code==null && error==null){
                    var context=await listener.GetContextAsync();
                    if(context.Request.Url?.AbsolutePath.TrimEnd('/')!="/callback"){context.Response.StatusCode=404;context.Response.Close();continue;}
                    code=context.Request.QueryString["code"];
                    error=context.Request.QueryString["error_description"]??context.Request.QueryString["error"];
                    if(code==null && error==null)error="No sign-in code was returned.";
                    await Reply(context,error==null);
                }
            }catch(Exception e) when(e is HttpListenerException or ObjectDisposedException){
                return stop.IsCancellationRequested?null:"Sign-in timed out. Try again.";
            }
        }
        if(error!=null)return "Google sign-in was cancelled or failed.";
        // PKCE: a code injected by someone else can't be exchanged without this verifier.
        var session=await Token("pkce",new{auth_code=code,code_verifier=verifier},stop);
        return session==null?"Sign-in failed. Check your connection and try again.":null;
    }

    public async Task SignOut(CancellationToken stop){
        if(Configured && accessToken!=null){
            try{
                using var request=Request(HttpMethod.Post,"/auth/v1/logout?scope=local");
                using var _=await http.SendAsync(request,stop);
            }catch(Exception e) when(e is HttpRequestException or TaskCanceledException){}
        }
        Forget();
    }

    /// Deletes the account through the delete-account Edge Function. Local projects are untouched.
    public async Task<string?> DeleteAccount(CancellationToken stop){
        if(!Configured || accessToken==null)return "You're not signed in.";
        try{
            using var request=Request(HttpMethod.Post,"/functions/v1/delete-account");
            request.Content=new StringContent("{}",Encoding.UTF8,"application/json");
            using var response=await http.SendAsync(request,stop);
            if(!response.IsSuccessStatusCode)return $"Couldn't delete the account ({(int)response.StatusCode}). Try again.";
        }catch(Exception e) when(e is HttpRequestException or TaskCanceledException){
            return "Couldn't reach the server. Your account was not deleted.";
        }
        Forget();
        return null;
    }

    async Task<AccountUser?> Token(string grant,object body,CancellationToken stop){
        try{
            using var request=new HttpRequestMessage(HttpMethod.Post,$"{url}/auth/v1/token?grant_type={grant}");
            request.Headers.Add("apikey",key);
            request.Content=new StringContent(JsonSerializer.Serialize(body),Encoding.UTF8,"application/json");
            using var response=await http.SendAsync(request,stop);
            if(!response.IsSuccessStatusCode)return null;
            using var json=JsonDocument.Parse(await response.Content.ReadAsStringAsync(stop));
            var root=json.RootElement;
            accessToken=root.GetProperty("access_token").GetString();
            var refresh=root.GetProperty("refresh_token").GetString();
            var user=root.GetProperty("user");
            var email=user.TryGetProperty("email",out var m)?m.GetString():null;
            string? name=null;
            if(user.TryGetProperty("user_metadata",out var meta) && meta.ValueKind==JsonValueKind.Object)
                name=(meta.TryGetProperty("full_name",out var n)||meta.TryGetProperty("name",out n))?n.GetString():null;
            if(accessToken==null || refresh==null || email==null)return null;
            Directory.CreateDirectory(Local.Root);
            var temp=TokenFile+".tmp";
            await File.WriteAllBytesAsync(temp,ProtectedData.Protect(Encoding.UTF8.GetBytes(refresh),Entropy,DataProtectionScope.CurrentUser),stop);
            File.Move(temp,TokenFile,true);
            return User=new AccountUser(email,string.IsNullOrWhiteSpace(name)?null:name);
        }catch(Exception e) when(e is HttpRequestException or TaskCanceledException or JsonException or KeyNotFoundException or InvalidOperationException){
            return null;
        }
    }

    HttpRequestMessage Request(HttpMethod method,string path){
        var request=new HttpRequestMessage(method,url+path);
        request.Headers.Add("apikey",key);
        request.Headers.Authorization=new AuthenticationHeaderValue("Bearer",accessToken);
        return request;
    }

    void Forget(){
        accessToken=null;User=null;
        try{File.Delete(TokenFile);}catch(IOException){}
    }

    static async Task Reply(HttpListenerContext context,bool ok){
        var text=ok?"Signed in to NexCut Studio. You can close this tab and return to the app."
                   :"Sign-in didn't complete. You can close this tab and try again in NexCut Studio.";
        var html=$"<!doctype html><meta charset=utf-8><title>NexCut Studio</title><body style=\"font:16px system-ui;background:#111;color:#eee;padding:3em\"><p>{WebUtility.HtmlEncode(text)}</p>";
        var bytes=Encoding.UTF8.GetBytes(html);
        context.Response.ContentType="text/html; charset=utf-8";
        context.Response.Headers["Cache-Control"]="no-store";
        context.Response.ContentLength64=bytes.Length;
        await context.Response.OutputStream.WriteAsync(bytes);
        context.Response.Close();
    }

    static string Base64Url(byte[] data)=>Convert.ToBase64String(data).TrimEnd('=').Replace('+','-').Replace('/','_');

    public void Dispose()=>http.Dispose();
}
