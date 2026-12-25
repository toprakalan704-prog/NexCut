using System.Diagnostics;
using System.Net;
using System.Net.Http;
using System.Net.Http.Headers;
using System.Net.Http.Json;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Text.Json.Nodes;
namespace NexCut;

/// Optional home cloud: a small server people run on their own PC (cloud/ in the Ozvia repository).
///
/// It backs up project files, which hold edits and file paths but never media. Google and Microsoft
/// sign-in happens in the default browser and returns to a loopback listener on 127.0.0.1 (PKCE style:
/// a code is useless without the verifier held here). The session is encrypted for the current Windows
/// user with DPAPI. Nothing here connects anywhere until the user enters a server address.
sealed record CloudProject(string Name,DateTime Saved,string Json);

sealed class CloudException(string message):Exception(message);

sealed class AccountService:IDisposable
{
    // The server only ever redirects to these loopback ports. The first free one is used.
    public static readonly int[] LoopbackPorts=[53682,53683,53684];
    const string App="cutvia-studio";
    const int MaxAnswer=5_000_000,MaxProjects=100;
    static string StateFile=>Path.Combine(Local.Root,"cloud.bin");
    static readonly byte[] Entropy=Encoding.UTF8.GetBytes("Cutvia Studio home cloud v1");
    sealed record Saved(string Server,string? Token,string? Email);

    readonly HttpClient http=new(new SocketsHttpHandler{AllowAutoRedirect=false,UseCookies=false,ConnectTimeout=TimeSpan.FromSeconds(5)})
        {Timeout=TimeSpan.FromSeconds(20),MaxResponseContentBufferSize=MaxAnswer};
    string? token;
    public string Server{get;private set;}="";
    public string Computer{get;private set;}="";
    public string? Email{get;private set;}
    public string[] Ways{get;private set;}=[];

    /// Opens the browser. Replaced in tests.
    internal Action<string> Browse=url=>Process.Start(new ProcessStartInfo(url){UseShellExecute=true})?.Dispose();

    public AccountService(){
        http.DefaultRequestHeaders.UserAgent.ParseAdd("Cutvia-Studio");
        try{
            var saved=JsonSerializer.Deserialize<Saved>(ProtectedData.Unprotect(File.ReadAllBytes(StateFile),Entropy,DataProtectionScope.CurrentUser));
            if(saved!=null&&Address(saved.Server) is {} known)(Server,token,Email)=(known,saved.Token,saved.Email);
        }catch(Exception e) when(e is IOException or CryptographicException or JsonException or UnauthorizedAccessException){}
    }

    /// Https, or plain http to this same PC. Anything else would show the session to the network.
    internal static string? Address(string? text){
        var raw=text?.Trim().TrimEnd('/')??"";
        if(raw.Length==0||!Uri.TryCreate(raw.Contains("://")?raw:"https://"+raw,UriKind.Absolute,out var url)||url.UserInfo!=""||url.Host=="")return null;
        if(url.Scheme!="https"&&!(url.Scheme=="http"&&url.IsLoopback))return null;
        return url.GetLeftPart(UriPartial.Authority);
    }

    public async Task Connect(string address,CancellationToken stop){
        var next=Address(address)??throw new CloudException("Enter an https:// address. http:// works only for this PC (127.0.0.1).");
        // A session belongs to the server that made it and is never sent to another one.
        if(next!=Server){token=null;Email=null;}
        Server=next;Ways=[];Computer="";
        var health=await Call(HttpMethod.Get,"/health",null,false,stop);
        if(!Texts(health["apps"]).Contains(App))throw new CloudException("That server is too old for Cutvia. Update Home Cloud on your PC.");
        Ways=Texts(health["signIn"]);
        Computer=Text(health["name"]) is {Length:>0} name?name[..Math.Min(40,name.Length)]:new Uri(Server).Host;
        await Store(stop);
    }

    public async Task SendCode(string email,CancellationToken stop)=>
        await Call(HttpMethod.Post,"/auth/email/start",new{email=email.Trim(),app=App},false,stop);

    public async Task VerifyCode(string email,string code,CancellationToken stop)=>
        await SignedIn(await Call(HttpMethod.Post,"/auth/email/verify",new{email=email.Trim(),code=code.Trim()},false,stop),stop);

    /// [provider] is "google" or "microsoft".
    public async Task SignIn(string provider,CancellationToken stop){
        if(!Ways.Contains(provider))throw new CloudException("This sign-in is not set up on your server.");
        var verifier=Base64Url(RandomNumberGenerator.GetBytes(32));
        var challenge=Base64Url(SHA256.HashData(Encoding.ASCII.GetBytes(verifier)));
        HttpListener? listener=null;int port=0;
        foreach(var candidate in LoopbackPorts){
            var attempt=new HttpListener();
            try{attempt.Prefixes.Add($"http://127.0.0.1:{candidate}/callback/");attempt.Start();listener=attempt;port=candidate;break;}
            catch(HttpListenerException){attempt.Close();}
        }
        if(listener==null)throw new CloudException("Couldn't open a local sign-in port. Close other apps and try again.");
        string? code=null,error=null;
        using(listener)
        using(var timeout=CancellationTokenSource.CreateLinkedTokenSource(stop)){
            timeout.CancelAfter(TimeSpan.FromMinutes(5));
            using var unblock=timeout.Token.Register(listener.Stop);
            Browse($"{Server}/auth/{provider}/start?app={App}&port={port}&challenge={challenge}");
            try{
                while(code==null&&error==null){
                    var context=await listener.GetContextAsync();
                    if(context.Request.Url?.AbsolutePath.TrimEnd('/')!="/callback"){context.Response.StatusCode=404;context.Response.Close();continue;}
                    code=context.Request.QueryString["code"];
                    error=context.Request.QueryString["error"]??(code==null?"No sign-in code was returned.":null);
                    await Reply(context,error==null);
                }
            }catch(Exception e) when(e is HttpListenerException or ObjectDisposedException or InvalidOperationException){
                stop.ThrowIfCancellationRequested();
                throw new CloudException("Sign-in timed out. Try again.");
            }
        }
        if(error!=null)throw new CloudException(error[..Math.Min(120,error.Length)]);
        await SignedIn(await Call(HttpMethod.Post,"/auth/app",new{code,verifier},false,stop),stop);
    }

    public async Task<List<CloudProject>> Projects(CancellationToken stop)=>Read(await Call(HttpMethod.Get,"/sync?app="+App,null,true,stop));

    /// Adds or replaces one project by name. Every other saved project stays.
    public async Task<List<CloudProject>> Save(string name,string json,CancellationToken stop){
        var answer=await Call(HttpMethod.Get,"/sync?app="+App,null,true,stop);
        var list=Read(answer).Where(p=>!p.Name.Equals(name,StringComparison.OrdinalIgnoreCase)).Prepend(new(name,DateTime.UtcNow,json)).ToList();
        return await Write(answer,list,stop);
    }
    public async Task<List<CloudProject>> Remove(string name,CancellationToken stop){
        var answer=await Call(HttpMethod.Get,"/sync?app="+App,null,true,stop);
        return await Write(answer,Read(answer).Where(p=>p.Name!=name).ToList(),stop);
    }
    async Task<List<CloudProject>> Write(JsonNode answer,List<CloudProject> list,CancellationToken stop){
        if(list.Count>MaxProjects)throw new CloudException($"Home cloud holds up to {MaxProjects} projects. Remove one first.");
        long version=answer["version"] is JsonValue v&&v.TryGetValue<long>(out var n)?n:0;
        await Call(HttpMethod.Put,"/sync?app="+App,new{version=version+1,data=new{projects=list.Select(p=>new{name=p.Name,saved=p.Saved,json=p.Json})}},true,stop);
        return list;
    }
    static List<CloudProject> Read(JsonNode answer){
        var list=new List<CloudProject>();
        if(answer["data"] is not JsonObject data||data["projects"] is not JsonArray items)return list;
        foreach(var item in items.OfType<JsonObject>().Take(MaxProjects)){
            if(Text(item["name"]) is not {Length:>0 and <=120} name||Text(item["json"]) is not {Length:>0 and <=2_000_000} json)continue;
            DateTime.TryParse(Text(item["saved"]),CultureInfo.InvariantCulture,DateTimeStyles.AdjustToUniversal|DateTimeStyles.AssumeUniversal,out var saved);
            list.Add(new(name,saved,json));
        }
        return list;
    }

    public async Task DeleteData(CancellationToken stop){
        await Call(HttpMethod.Delete,"/sync?app="+App,null,true,stop);
        await SignOut(stop);
    }
    public async Task SignOut(CancellationToken stop){token=null;Email=null;await Store(stop);}

    async Task SignedIn(JsonNode answer,CancellationToken stop){
        token=Text(answer["token"])??throw new CloudException("Sign-in failed. Try again.");
        Email=Text(answer["email"]);
        await Store(stop);
    }

    async Task<JsonNode> Call(HttpMethod method,string path,object? body,bool signed,CancellationToken stop){
        if(Server=="")throw new CloudException("Enter your server address first.");
        using var request=new HttpRequestMessage(method,Server+path);
        if(signed)request.Headers.Authorization=new AuthenticationHeaderValue("Bearer",token??throw new CloudException("Sign in first."));
        if(body!=null)request.Content=JsonContent.Create(body);
        JsonNode? json=null;HttpStatusCode status;
        try{
            using var response=await http.SendAsync(request,stop);
            status=response.StatusCode;
            try{json=JsonNode.Parse(await response.Content.ReadAsStringAsync(stop));}catch(JsonException){}
        }catch(Exception e) when(e is HttpRequestException||e is TaskCanceledException&&!stop.IsCancellationRequested){
            throw new CloudException("Could not reach your server. Is Home Cloud running?");
        }
        if((int)status is >=200 and <300)return json as JsonObject??throw new CloudException("That address is not a Home Cloud server.");
        if(status==HttpStatusCode.Unauthorized&&signed)await SignOut(stop);
        var message=json is JsonObject o?Text(o["error"]):null;
        throw new CloudException(string.IsNullOrEmpty(message)?$"Server error {(int)status}.":message[..Math.Min(120,message.Length)]);
    }

    async Task Store(CancellationToken stop){
        Directory.CreateDirectory(Local.Root);
        var temp=StateFile+".tmp";
        await File.WriteAllBytesAsync(temp,ProtectedData.Protect(JsonSerializer.SerializeToUtf8Bytes(new Saved(Server,token,Email)),Entropy,DataProtectionScope.CurrentUser),stop);
        File.Move(temp,StateFile,true);
    }

    static string? Text(JsonNode? node)=>node is JsonValue v&&v.TryGetValue<string>(out var s)?s:null;
    static string[] Texts(JsonNode? node)=>node is JsonArray a?a.Select(Text).OfType<string>().ToArray():[];

    static async Task Reply(HttpListenerContext context,bool ok){
        var text=ok?"Signed in to Cutvia Studio. You can close this tab and return to the app."
                   :"Sign-in didn't complete. Close this tab and try again in Cutvia Studio.";
        var bytes=Encoding.UTF8.GetBytes($"<!doctype html><meta charset=utf-8><title>Cutvia Studio</title><body style=\"font:16px system-ui;background:#05080f;color:#f6f9fd;padding:3em\"><p>{text}</p>");
        context.Response.ContentType="text/html; charset=utf-8";
        context.Response.Headers["Cache-Control"]="no-store";
        context.Response.ContentLength64=bytes.Length;
        await context.Response.OutputStream.WriteAsync(bytes);
        context.Response.Close();
    }

    static string Base64Url(byte[] data)=>Convert.ToBase64String(data).TrimEnd('=').Replace('+','-').Replace('/','_');
    public void Dispose()=>http.Dispose();
}
