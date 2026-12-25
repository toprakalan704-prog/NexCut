#if STUDIO_TESTS
using System.Net;
using System.Net.Sockets;
using System.Net.Security;
using System.Security.Cryptography;
using System.Security.Cryptography.X509Certificates;
using System.Text;
using Microsoft.Web.WebView2.Core;
namespace NexCut;
public partial class Discover
{
    internal async Task LiveSearch(string root){
        await Ready.Task.WaitAsync(TimeSpan.FromSeconds(12));
        Address.Text="Wikimedia Commons public domain";
        Go(this,new());
        for(int i=0;i<700&&pending!=null;i++)await Task.Delay(50);
        await Task.Delay(1000);
        await using var file=File.Create(Path.Combine(root,"search.png"));
        await View.CoreWebView2.CapturePreviewAsync(CoreWebView2CapturePreviewImageFormat.Png,file);
        File.WriteAllLines(Path.Combine(root,"search.log"),[Status.Text,..links.Values.Select(x=>x.IdnHost).Distinct()]);
        if(!links.Values.Any(x=>x.IdnHost=="commons.wikimedia.org"))throw new Exception("No matching public search result. "+Status.Text);
    }
    internal async Task<Uri> Inspect(Uri origin,X509Certificate2 cert,string path){
        net.Fixture=origin;net.Trust=cert;
        await Ready.Task.WaitAsync(TimeSpan.FromSeconds(12));
        bool displayed=false;
        View.CoreWebView2.NavigationCompleted+=(_,e)=>displayed=e.IsSuccess;
        await Visit(origin);
        if(links.Count!=1||View.CoreWebView2.Settings.IsWebMessageEnabled||View.CoreWebView2.Settings.AreHostObjectsAllowed||View.CoreWebView2.Settings.IsScriptEnabled)
            throw new Exception("Reader boundary failed "+Status.Text);
        await Task.Delay(1300);
        await using var file=File.Create(path);
        await View.CoreWebView2.CapturePreviewAsync(CoreWebView2CapturePreviewImageFormat.Png,file);
        if(!displayed||file.Length<9000)throw new Exception("Reader did not render fixture.");
        var picked=links.Values.Single();
        var core=View.CoreWebView2;
        foreach(string type in new[]{"mousePressed","mouseReleased"})
            await core.CallDevToolsProtocolMethodAsync("Input.dispatchMouseEvent",
                System.Text.Json.JsonSerializer.Serialize(new{type,x=View.ActualWidth/2,y=View.ActualHeight*.06+145,button="left",clickCount=1}));
        for(int i=0;i<40&&!Send.IsEnabled;i++)await Task.Delay(50);
        if(!Send.IsEnabled||Tab.Current!=picked)throw new Exception("Direct link unavailable.");
        async Task LoadedPage(){
            for(int i=0;i<100&&pending!=null;i++)await Task.Delay(30);
            if(pending!=null||Tab.Current!=origin||!Cookies.IsEnabled)throw new Exception("Page missing "+Status.Text);
        }
        Back(this,new());await LoadedPage();
        Forward(this,new());
        if(Tab.Current!=picked)throw new Exception("Forward failed");
        NewTab(this,new());
        if(Tab.Current!=null||Send.IsEnabled)throw new Exception("New tab retained previous selection");
        Remove(this,new());
        if(Tab.Current!=picked||!Send.IsEnabled)throw new Exception("Tab restore failed");
        Back(this,new());await LoadedPage();
        if(Text().Contains("cookie-seen"))throw new Exception("Default cookies");
        Cookies.IsChecked=true;ExceptionClick(this,new());await LoadedPage();
        await Visit(origin,false);
        string Text()=>Encoding.UTF8.GetString(Convert.FromBase64String(document.Split(',')[1]));
        if(!Text().Contains("cookie-seen"))throw new Exception("First-party cookie was not sent");
        using(var copy=new MemoryStream())await net.Read(new Uri(origin,"cookie.wav"),copy,true,default);
        Cookies.IsChecked=false;ExceptionClick(this,new());await LoadedPage();
        if(Text().Contains("cookie-seen"))throw new Exception("Cookie persisted after revocation");
        Cookies.IsChecked=true;ExceptionClick(this,new());await LoadedPage();
        Clear(this,new());
        if(Tab.Current!=null||Send.IsEnabled||links.Count!=0)throw new Exception("Reset failed");
        await Task.Delay(300);
        await Visit(origin);
        if(net.Cookies(origin)||Text().Contains("cookie-seen")||Tab.Index!=0)throw new Exception("Clear failed");
        return picked;
    }
}
public partial class Studio
{
    internal async Task CheckHub(string root,Action<string> log){
        using var rsa=RSA.Create(2048);
        var req=new CertificateRequest("CN=localhost",rsa,HashAlgorithmName.SHA256,RSASignaturePadding.Pkcs1);
        var names=new SubjectAlternativeNameBuilder();names.AddIpAddress(IPAddress.Loopback);req.CertificateExtensions.Add(names.Build());
        req.CertificateExtensions.Add(new X509BasicConstraintsExtension(true,false,0,true));
        using var ephemeral=req.CreateSelfSigned(DateTimeOffset.Now.AddMinutes(-1),DateTimeOffset.Now.AddHours(1));
        using var cert=X509CertificateLoader.LoadPkcs12(ephemeral.Export(X509ContentType.Pfx),null);
        using var server=new TcpListener(IPAddress.Loopback,0);server.Start();
        var origin=new Uri($"https://{server.LocalEndpoint}/");
        byte[] wav=File.ReadAllBytes(Path.Combine(root,"bed.wav"));
        bool resumed=false;
        int requests=0;
        async Task Respond(TcpClient client){
            using var socket=client;
            using var tls=new SslStream(client.GetStream());
            try{
                await tls.AuthenticateAsServerAsync(cert);
                using var input=new StreamReader(tls);
                var route=(await input.ReadLineAsync())?.Split(' ')[1];
                if(route==null)return;
                Interlocked.Increment(ref requests);
                int offset=0;
                bool cookie=false;
                while(await input.ReadLineAsync() is {Length:>0} header){
                    if(header.StartsWith("Range: bytes="))offset=int.Parse(header[13..^1]);
                    if(header.StartsWith("Cookie:",StringComparison.OrdinalIgnoreCase)&&header.Contains("reader=1"))cookie=true;
                }
                string type="audio/wav",extra="",code="200 OK";
                byte[] data=wav;
                if(route=="/"){type="text/html";data="<h1>Studio sound test</h1><p>Owned ten-second tone</p><a href='/tone.wav'>Download audio</a><script>window.open('file:///')</script><a href='file:///'>blocked</a>"u8.ToArray();}
                if(route=="/"){
                    extra="Set-Cookie: reader=1; Secure; Path=/; HttpOnly\r\n";
                    if(cookie)data=[..data,.."<p>cookie-seen</p>"u8];
                }
                if(route=="/cookie.wav"&&cookie)code="403 Forbidden";
                if(route is "/tone.wav" or "/downgrade.wav" or "/cross.wav"){
                    code="302 Found";
                    extra="Location: "+(route=="/tone.wav"?"/bed.wav":route=="/cross.wav"?"https://example.org/bed.wav":"http://example.org/bed.wav")+"\r\n";data=[];
                }
                if(route=="/fake.wav")data="MZ executable bytes"u8.ToArray();
                if(route=="/zip.wav")data="PK archive disguised"u8.ToArray();
                if(route=="/wrong.wav")type="application/zip";
                if(route=="/broken.wav")data="RIFF0000WAVEinvalid"u8.ToArray();
                if(route is "/range.wav" or "/changed.wav"){
                    extra="Accept-Ranges: bytes\r\nETag: \""+(offset>0&&route=="/changed.wav"?"v2":"v1")+"\"\r\n";
                    if(offset>0){resumed=true;code="206 Partial Content";extra+=$"Content-Range: bytes {offset}-{wav.Length-1}/{wav.Length}\r\n";}
                }
                var length=route=="/big.wav"?300000000:data.Length-offset;
                await tls.WriteAsync(Encoding.ASCII.GetBytes($"HTTP/1.1 {code}\r\nContent-Type: {type}\r\nContent-Length: {length}\r\n{extra}Connection: close\r\n\r\n"));
                if(route=="/slow.wav"){
                    await tls.WriteAsync(data.AsMemory(0,65536));
                    await Task.Delay(3000);
                    await tls.WriteAsync(data.AsMemory(65536));
                }else if(route!="/big.wav")await tls.WriteAsync(data.AsMemory(offset,route=="/short.wav"?100:length));
            }catch(Exception ex)when(ex is IOException or System.Security.Authentication.AuthenticationException){}
        }
        using var done=new CancellationTokenSource();
        _=Task.Run(async ()=>{while(!done.IsCancellationRequested) _=Respond(await server.AcceptTcpClientAsync(done.Token));});
        var browser=new Discover{ShowActivated=false};browser.Show();
        using var child=System.Diagnostics.Process.Start(new System.Diagnostics.ProcessStartInfo(Environment.ProcessPath!){
            ArgumentList={"--pipe-check"},UseShellExecute=false,RedirectStandardOutput=true,CreateNoWindow=true
        })!;
        if(await child.StandardOutput.ReadLineAsync().WaitAsync(TimeSpan.FromSeconds(20))!="https://example.org/owned.wav")throw new Exception("Pipe failed");
        await child.WaitForExitAsync();
        log("PASS native Send to Studio across process boundary");
        var picked=await browser.Inspect(origin,cert,Path.Combine(root,"reader.png"));
        browser.Close();await browser.Cleanup();
        log("PASS WebView2 static reader, no script or bridge, HTTPS discovery and reset");
        log("PASS WebView2 simulated pointer navigation, history and tab isolation");
        log("PASS session cookie opt-in, revocation, clear and cookie-free media transfer");
        var net=new Transfer{Fixture=origin,Trust=cert};
        var dest=Path.Combine(root,"hub.mp3");
        await ExerciseReview(net,picked,dest,log,()=>Volatile.Read(ref requests));
        var restored=await Local.Open(Local.Recovery,default);
        var note=restored.Credits?.Single();
        if(note?.Creator!="Cutvia Studio"||note.Path!=dest||note.Domain!=origin.IdnHost||note.License!="Original recording"||!note.Uses.Contains("Local editing"))throw new Exception("Lost attribution");
        if(File.ReadAllText(Local.Recovery).Contains(picked.AbsoluteUri))throw new Exception("Full URL retained");
        log("PASS credit fields and domain restored without download URL");
        await CheckCredits(root,log);
        if(restored.Bin.Single().Path!=dest||restored.Clips.Single().Media.Codec!="mp3")throw new Exception("Wrong import");
        log("PASS redirect, download, WAV to MP3, timeline, recovery reopen");
        var original=Path.Combine(root,"hub.wav");
        await Acquire(net,picked,original,true,default);
        if(!File.ReadAllBytes(original).SequenceEqual(wav))throw new Exception("Original changed");
        if(new DriveInfo(original[..3]).DriveFormat=="NTFS"&&!File.ReadAllText(original+":Zone.Identifier").Contains("ZoneId=3"))throw new Exception("Missing Internet zone");
        log("PASS original bytes and decode");
        foreach(var route in new[]{"downgrade","cross","fake","zip","wrong","broken","big","short","tls","rights","cancel","existing","private"}){
            var path=route=="existing"?dest:Path.Combine(root,"blocked.wav");
            var client=route=="tls"?new Transfer{Fixture=origin}:route=="private"?new Transfer():net;
            try{
                await Acquire(client,new Uri(origin,route+".wav"),path,route!="rights",new CancellationToken(route=="cancel"));
                throw new Exception("Accepted "+route);
            }catch(Exception ex)when(ex is IOException or InvalidDataException or System.Net.Http.HttpRequestException or OperationCanceledException){
                if(model.Bin.Length!=2||route!="existing"&&File.Exists(path)||Directory.EnumerateFiles(Local.Root,".nexcut-*").Any())throw;
                log("PASS rejected "+route+" "+ex.GetType().Name);
            }
        }
        var interrupted=Path.Combine(root,"interrupted.wav");
        using(var stop=new CancellationTokenSource()){
            var transfer=Acquire(net,new Uri(origin,"slow.wav"),interrupted,true,stop.Token);
            job=stop;
            Progress.Value=0;
            for(int i=0;i<100&&Progress.Value==0;i++)await Task.Delay(20);
            if(transfer.IsCompleted||Progress.Value is <=0 or >=1||!Directory.EnumerateFiles(Local.Root,".nexcut-*.wav").Any())throw new Exception("Missing partial download");
            Abort(this,new());
            try{await transfer;throw new Exception("Failed to cancel active download");}
            catch(OperationCanceledException){}
            job=null;
            if(File.Exists(interrupted)||model.Bin.Length!=2||Directory.EnumerateFiles(Local.Root,".nexcut-*").Any())throw new Exception("Incomplete cleanup");
            log("PASS cancelled active HTTPS transfer after partial file was observed");
        }
        foreach(var route in new[]{"range","changed"}){
            resumed=false;
            var gate=new Hold(_=>{});gate.Toggle();
            using var output=new MemoryStream();
            var task=net.Read(new Uri(origin,route+".wav"),output,true,default,null,gate);
            for(int i=0;i<100&&output.Length==0;i++)await Task.Delay(20);
            gate.Toggle();
            try{await task;if(route=="changed"||!resumed||!output.ToArray().SequenceEqual(wav))throw new Exception("Bad resume");}
            catch(InvalidDataException)when(route=="changed"&&resumed){}
            log("PASS range "+route);
        }
        done.Cancel();
    }
}
#endif
