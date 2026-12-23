using System.Net;
using System.Net.Http;
using System.Net.Sockets;
using System.Net.Http.Headers;
namespace NexCut;

internal sealed class Transfer
{
    const int Limit=256*1024*1024;
    readonly Dictionary<string,CookieContainer> sessions=new();
    public bool Cookies(Uri u)=>sessions.ContainsKey(u.Authority);
    public void AllowCookies(Uri u,bool allow){
        if(allow)sessions.TryAdd(u.Authority,new CookieContainer());
        else sessions.Remove(u.Authority);
    }
    public void Clear()=>sessions.Clear();
#if STUDIO_TESTS
    internal Uri? Fixture;
    internal System.Security.Cryptography.X509Certificates.X509Certificate2? Trust;
#endif
    internal static bool Public(IPAddress ip){
        if(ip.IsIPv4MappedToIPv6)ip=ip.MapToIPv4();
        var b=ip.GetAddressBytes();
        if(b.Length==16){
            if((b[0]&0xE0)!=0x20)return false;
            if(b[0]==0x20&&b[1]==0x02)return false;
            if(b[0]==0x20&&b[1]==0x01&&(b[2]<=0x01||(b[2]==0x0D&&b[3]==0xB8)))return false;
            return true;
        }
        return b[0] switch{
            0 or 10 or 127 or >=224=>false,100=>b[1] is <64 or >127,
            169=>b[1]!=254,172=>b[1] is <16 or >31,
            192=>b[1] is not (0 or 88 or 168),198=>b[1] is not (18 or 19 or 51),
            203=>b[1]!=0,_=>true
        };
    }
    static bool LoopbackOrPrivate(IPAddress ip){
        if(ip.IsIPv4MappedToIPv6)ip=ip.MapToIPv4();
        if(IPAddress.IsLoopback(ip))return true;
        var b=ip.GetAddressBytes();
        if(b.Length==16)return b.All(x=>x==0)||(b[0]&0xFE)==0xFC||(b[0]==0xFE&&(b[1]&0xC0)==0x80);
        return b[0] is 0 or 10 or 127||(b[0]==100&&b[1] is >=64 and <=127)||(b[0]==169&&b[1]==254)||
               (b[0]==172&&b[1] is >=16 and <=31)||(b[0]==192&&b[1]==168);
    }
    public static string Ext(Uri u)=>Path.GetExtension(u.AbsolutePath).ToLowerInvariant();
    static readonly Dictionary<string,string[]> types=new(){
        [".wav"]=["audio/wav","audio/x-wav","audio/wave"],[".mp3"]=["audio/mpeg"],
        [".mp4"]=["video/mp4"],[".mov"]=["video/quicktime"],[".m4a"]=["audio/mp4","audio/x-m4a"],
        [".flac"]=["audio/flac","audio/x-flac"],[".png"]=["image/png"],[".jpg"]=["image/jpeg"],[".jpeg"]=["image/jpeg"]
    };
    public static bool Media(Uri u)=>types.ContainsKey(Ext(u));
    public void Check(Uri u,bool media){
        if(!u.IsAbsoluteUri||u.Scheme!="https"||u.UserInfo!=""||u.AbsoluteUri.Length>4096||u.IdnHost.EndsWith('.'))
            throw new InvalidDataException("Use a public HTTPS address without credentials.");
        var host=u.IdnHost.ToLowerInvariant();
        if(media&&(!Media(u)||new[]{"youtube.com","youtu.be","googlevideo.com","youtube-nocookie.com","tiktok.com","tiktokcdn.com","spotify.com","netflix.com"}
            .Any(h=>host==h||host.EndsWith("."+h,StringComparison.Ordinal))))
            throw new InvalidDataException("Direct media files only. Use official exports for streaming platforms.");
#if STUDIO_TESTS
        if(Fixture?.Authority==u.Authority)return;
#endif
        if(!u.IsDefaultPort||u.HostNameType!=UriHostNameType.Dns||!host.Contains('.')||host.EndsWith(".local")||host.EndsWith(".localhost"))
            throw new InvalidDataException("Only public HTTPS sites on port 443 are supported.");
    }
    HttpClient Client(Uri u,bool media){
        var h=new SocketsHttpHandler{AllowAutoRedirect=false,UseProxy=false,UseCookies=false,
            ConnectTimeout=TimeSpan.FromSeconds(10),MaxResponseHeadersLength=32,MaxResponseDrainSize=0};
        if(!media&&sessions.TryGetValue(u.Authority,out var jar)){h.UseCookies=true;h.CookieContainer=jar;}
#if STUDIO_TESTS
        if(Fixture?.Authority==u.Authority){
            if(Trust!=null)h.SslOptions.CertificateChainPolicy=new(){
                TrustMode=System.Security.Cryptography.X509Certificates.X509ChainTrustMode.CustomRootTrust,
                CustomTrustStore={Trust},RevocationMode=System.Security.Cryptography.X509Certificates.X509RevocationMode.NoCheck};
            return new(h);
        }
#endif
        h.ConnectCallback=async (ctx,ct)=>{
            var ips=await Dns.GetHostAddressesAsync(ctx.DnsEndPoint.Host,ct);
            var allowed=ips.Where(Public).ToArray();
            if(allowed.Length==0||ips.Any(LoopbackOrPrivate))throw new IOException("Non-public destination blocked.");
            var socket=new Socket(SocketType.Stream,ProtocolType.Tcp);
            try{await socket.ConnectAsync(allowed,443,ct);return new NetworkStream(socket,true);}
            catch{socket.Dispose();throw;}
        };
        return new(h);
    }
    static bool Matches(string ext,ReadOnlySpan<byte> b)=>b.Length>=12&&ext switch{
        ".wav"=>b.StartsWith("RIFF"u8)&&b[8..].StartsWith("WAVE"u8),
        ".mp3"=>b.StartsWith("ID3"u8)||b[0]==255&&(b[1]&224)==224,
        ".flac"=>b.StartsWith("fLaC"u8),".png"=>b.StartsWith(new byte[]{137,80,78,71,13,10,26,10}),
        ".jpg" or ".jpeg"=>b[0]==255&&b[1]==216&&b[2]==255,
        _=>b[4..].StartsWith("ftyp"u8)
    };
    public async Task<Uri> Read(Uri start,Stream output,bool media,CancellationToken cancel,
        IProgress<double>? progress=null,Hold? hold=null){
        using var timeout=CancellationTokenSource.CreateLinkedTokenSource(cancel);
        timeout.CancelAfter(TimeSpan.FromMinutes(media?15:.5));
        var ct=timeout.Token;
        var u=start;
        int hops=0,total=0;
        long lastReport=Environment.TickCount64-100;
        EntityTagHeaderValue? tag=null;
        try{
            while(true){
                Check(u,media);
                if(media&&(u.Authority!=start.Authority||Ext(u)!=Ext(start)))throw new InvalidDataException("Media redirect changed origin or type.");
                using var client=Client(u,media);
                using var req=new HttpRequestMessage(HttpMethod.Get,u);
                req.Headers.UserAgent.ParseAdd("CutviaStudio/0.6");
                if(total>0){req.Headers.Range=new(total,null);req.Headers.IfRange=new RangeConditionHeaderValue(tag!);}
                using var res=await client.SendAsync(req,HttpCompletionOption.ResponseHeadersRead,ct);
                if((int)res.StatusCode is 301 or 302 or 303 or 307 or 308){
                    if(total>0||++hops>4||res.Headers.Location==null)throw new InvalidDataException("Redirect blocked.");
                    u=new Uri(u,res.Headers.Location);continue;
                }
                var head=res.Content.Headers;
                var size=head.ContentLength;
                int max=media?Limit:1024*1024;
                if(res.StatusCode!=(total==0?HttpStatusCode.OK:HttpStatusCode.PartialContent)||
                    head.ContentEncoding.Count>0||size>max-total||size==0||media&&size==null)
                    throw new InvalidDataException("Unsupported response or transfer too large. Media requires a known size up to 256 MiB.");
                var mime=head.ContentType?.MediaType?.ToLowerInvariant();
                if(media?!types[Ext(u)].Contains(mime):mime!="text/html")throw new InvalidDataException("Unsupported content type. Use an HTML page or a direct media file.");
                if(total>0&&(!Equals(res.Headers.ETag,tag)||head.ContentRange?.From!=total||head.ContentRange?.Length!=hold!.Length||
                    head.ContentRange.To!=hold.Length-1||size+total!=hold.Length))throw new InvalidDataException("Server changed the file. Retry from the start.");
                tag=res.Headers.ETag;
                if(hold!=null)hold.Enable(tag is {IsWeak:false}&&res.Headers.AcceptRanges.Contains("bytes"),(int)size!+total);
                using var stream=await res.Content.ReadAsStreamAsync(ct);
                var buffer=new byte[65536];
                var expected=total+size;
                while(true){
                    int n=await stream.ReadAtLeastAsync(buffer,total==0&&media?12:1,false,ct);
                    if(n==0)break;
                    if(total+n>max||total==0&&media&&!Matches(Ext(u),buffer.AsSpan(0,n)))throw new InvalidDataException("File signature or size rejected.");
                    await output.WriteAsync(buffer.AsMemory(0,n),ct);
                    total+=n;
                    if(expected>0&&(total==expected||Environment.TickCount64-lastReport>=75)){
                        lastReport=Environment.TickCount64;
                        progress?.Report(total/(double)expected);
                    }
                    if(hold?.Paused==true&&total<expected)break;
                }
                if(hold?.Paused==true&&total<expected){res.Dispose();await hold.Wait(ct);continue;}
                if(expected!=null&&expected!=total)throw new IOException("Incomplete transfer.");
                return u;
            }
        }catch(OperationCanceledException)when(!cancel.IsCancellationRequested){throw new TimeoutException("Transfer timed out.");}
        finally{hold?.Enable(false,0);}
    }
}
internal sealed class Hold(Action<bool> state)
{
    TaskCompletionSource? gate;
    internal int Length{get;private set;}
    public bool Paused=>gate!=null;
    public void Enable(bool enabled,int length){Length=length;state(enabled);}
    public void Toggle(){
        if(gate==null)gate=new(TaskCreationOptions.RunContinuationsAsynchronously);
        else{gate.TrySetResult();gate=null;}
    }
    public Task Wait(CancellationToken ct)=>gate?.Task.WaitAsync(ct)??Task.CompletedTask;
}
