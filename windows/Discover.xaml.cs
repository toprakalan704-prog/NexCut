using System.Windows;
using System.Windows.Input;
using System.Net;
using System.Text;
using Microsoft.Web.WebView2.Core;
using AngleSharp.Html.Parser;
namespace NexCut;
public partial class Discover:Window
{
    sealed class Page {
        public List<Uri> History=new();
        public int Index=-1;
        public Uri? Current=>Index<0?null:History[Index];
        public override string ToString()=>Current?.IdnHost??"New tab";
    }
    readonly Transfer net=new();
    readonly string folder=Path.Combine(Path.GetTempPath(),"NexCut-"+Guid.NewGuid().ToString("N"));
    Page Tab=>(Page)Tabs.SelectedItem;
    CancellationTokenSource? pending;
    Dictionary<string,Uri> links=new();
    internal readonly TaskCompletionSource Ready=new(TaskCreationOptions.RunContinuationsAsynchronously);
    public Discover(){
        InitializeComponent();
        Loaded+=async (_,_)=>{
            try{
                var env=await CoreWebView2Environment.CreateAsync(null,folder);
                var options=env.CreateCoreWebView2ControllerOptions();
                options.IsInPrivateModeEnabled=true;
                await View.EnsureCoreWebView2Async(env,options);
                var core=View.CoreWebView2;
                var s=core.Settings;
                s.IsScriptEnabled=s.AreHostObjectsAllowed=s.IsWebMessageEnabled=s.AreDevToolsEnabled=false;
                s.AreDefaultContextMenusEnabled=s.AreBrowserAcceleratorKeysEnabled=s.AreDefaultScriptDialogsEnabled=false;
                s.IsPasswordAutosaveEnabled=s.IsGeneralAutofillEnabled=false;
                core.NewWindowRequested+=(_,e)=>e.Handled=true;
                core.PermissionRequested+=(_,e)=>e.State=CoreWebView2PermissionState.Deny;
                core.DownloadStarting+=(_,e)=>e.Cancel=true;
                core.LaunchingExternalUriScheme+=(_,e)=>e.Cancel=true;
                core.ServerCertificateErrorDetected+=(_,e)=>e.Action=CoreWebView2ServerCertificateErrorAction.Cancel;
                core.FrameNavigationStarting+=(_,e)=>e.Cancel=true;
                core.AddWebResourceRequestedFilter("*",CoreWebView2WebResourceContext.All,CoreWebView2WebResourceRequestSourceKinds.All);
                core.WebResourceRequested+=(_,e)=>e.Response=env.CreateWebResourceResponse(null,403,"Blocked","");
                core.NavigationStarting+=(_,e)=>{
                    if(e.Uri=="about:blank"||e.Uri==document)return;
                    e.Cancel=true;
                    if(e.IsUserInitiated&&links.TryGetValue(e.Uri,out var target))
                        Dispatcher.InvokeAsync(()=>Visit(target));
                };
                Title="Media Hub  ·  Cutvia Studio";
                Bar.IsEnabled=true;NewTab(this,new());Ready.SetResult();
            }catch(Exception ex){Status.Text="Reader unavailable. Check Microsoft Edge WebView2. "+ex.Message;Ready.TrySetException(ex);}
        };
        Closed+=(_,_)=>{pending?.Cancel();View.Dispose();};
    }
    internal async Task Cleanup(){
        for(int i=0;i<20;i++){
            try{
                if(!Directory.Exists(folder))return;
                var root=new DirectoryInfo(folder);
                if(root.Attributes.HasFlag(FileAttributes.ReparsePoint))return;
                root.Delete(true);return;
            }catch(IOException){}catch(UnauthorizedAccessException){}
            await Task.Delay(150);
        }
    }
    void NewTab(object s,RoutedEventArgs e){if(Bar.IsEnabled&&Tabs.Items.Count<12)Tabs.SelectedIndex=Tabs.Items.Add(new Page());}
    void Remove(object s,RoutedEventArgs e){
        if(Tab==null)return;
        Tabs.Items.Remove(Tab);
        if(Tabs.Items.Count==0)NewTab(s,e);else Tabs.SelectedIndex=0;
    }
    async void Clear(object s,RoutedEventArgs e){
        pending?.Cancel();net.Clear();Tabs.Items.Clear();NewTab(s,e);
        try{if(Bar.IsEnabled)await View.CoreWebView2.Profile.ClearBrowsingDataAsync();}
        catch(Exception){Status.Text="Session reset. Close the reader to discard its temporary profile.";}
    }
    void Switch(object s,RoutedEventArgs e){
        pending?.Cancel();
        if(Tab!=null)_=Visit(Tab.Current,false);
    }
    void Back(object s,RoutedEventArgs e){if(Tab.Index>0)_=Visit(Tab.History[--Tab.Index],false);}
    void Forward(object s,RoutedEventArgs e){if(Tab.Index+1<Tab.History.Count)_=Visit(Tab.History[++Tab.Index],false);}
    void ExceptionClick(object s,RoutedEventArgs e){
        if(Tab.Current is Uri u){net.AllowCookies(u,Cookies.IsChecked==true);_=Visit(u,false);}
    }
    void Enter(object s,KeyEventArgs e){if(e.Key==Key.Enter)Go(s,e);}
    void Go(object s,RoutedEventArgs e){
        var t=Address.Text.Trim();
        if(t==""||t.Contains('\\')||t.StartsWith('/')||t.Contains('@')||t.Contains(':')&&!t.StartsWith("https://",StringComparison.OrdinalIgnoreCase)){
            Status.Text="Use a public HTTPS link or search words. Keep private paths and credentials out of search.";return;
        }
        string url=t.StartsWith("https://",StringComparison.OrdinalIgnoreCase)?t:
            t.Contains('.')&&!t.Contains(' ')?"https://"+t:"https://html.duckduckgo.com/html/?q="+Uri.EscapeDataString(t);
        if(Uri.TryCreate(url,UriKind.Absolute,out var u))_=Visit(u);else Status.Text="Invalid address.";
    }
    void Pick(object s,RoutedEventArgs e){
        if(Tab.Current is not Uri u||!Send.IsEnabled||Address.Text!=u.AbsoluteUri){Status.Text="Open the new address with Go first.";return;}
        try{using var output=new StreamWriter(Console.OpenStandardOutput(),new UTF8Encoding(false));output.WriteLine(u.AbsoluteUri);}
        catch(IOException){Status.Text="Studio closed. Reopen Media Hub from the editor.";return;}
        Close();
    }
    const string Home="<h1>Find media you can use</h1><p>Paste a direct HTTPS file link or search for a public page. Search terms go to DuckDuckGo. Sites see your requests.</p><p>This temporary reader shows text and links. Scripts, popups, embedded trackers and third-party cookies are blocked. Interactive sites and logins may be unavailable.</p><h2>Bring it into Studio</h2><p>Open a direct MP4, MOV, M4A, WAV, FLAC, MP3, JPEG or PNG link. Confirm your rights and choose a new local filename. Use official exports for streaming services.</p>";
    string document="";
    void Draw(string html){var content="<!doctype html><meta charset=utf-8><meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; style-src 'unsafe-inline'; base-uri 'none'; form-action 'none'\"><style>body{background:#05080f;color:#a3b3cc;max-width:740px;margin:6vh auto;padding:0 32px;font:17px/1.55 Segoe UI;overflow-wrap:anywhere}h1,h2{color:white;font-weight:600}a{display:block;color:#2fd08c;text-decoration:none;border-bottom:1px solid #2b4066;padding:12px 0}a:hover{text-decoration:underline}small{display:block;color:#a3b3cc}</style>"+html; document="data:text/html;charset=utf-8;base64,"+Convert.ToBase64String(Encoding.UTF8.GetBytes(content));View.NavigateToString(content);}
    internal async Task Visit(Uri? u,bool add=true){
        pending?.Cancel();
        using var request=new CancellationTokenSource();pending=request;
        var ct=request.Token;
        links.Clear();Send.IsEnabled=Cookies.IsEnabled=false;Cookies.IsChecked=false;
        Origin.Text="PRIVATE READER   /   Popups blocked";Status.Text="Search with DuckDuckGo or paste a public HTTPS address.";
        Address.Text=u?.AbsoluteUri??"";
        try{
            if(u==null){Draw(Home);Address.Focus();return;}
            Draw("<p>Checking address…</p>");
            net.Check(u,Transfer.Media(u));
            var page=Tab;
            string html;
            if(Transfer.Media(u)){
                html="<h1>Direct media</h1><p>"+WebUtility.HtmlEncode(u.IdnHost)+"</p><h2>"+WebUtility.HtmlEncode(Path.GetFileName(u.AbsolutePath))+"</h2><p>Send to Studio to review rights and conversion options. No file has been downloaded.</p>";
                Send.IsEnabled=true;Status.Text="Public files only   /   256 MiB maximum   /   No cookies sent";
            }else{
                Status.Text="Loading…";
                using var bytes=new MemoryStream();
                u=await net.Read(u,bytes,false,ct);
                var result=await Task.Run(()=>Parse(u,Encoding.UTF8.GetString(bytes.ToArray()),ct),ct);
                ct.ThrowIfCancellationRequested();
                (html,links)=result;Cookies.IsEnabled=true;Cookies.IsChecked=net.Cookies(u);
                Status.Text=$"{links.Count} links   /   Scripts, popups and embedded requests blocked";
            }
            if(add){page.History.RemoveRange(page.Index+1,page.History.Count-page.Index-1);page.History.Add(u);page.Index++;}
            else page.History[page.Index]=u;
            Address.Text=u.AbsoluteUri;Origin.Text="HTTPS   /   "+u.IdnHost;
            Tabs.Items.Refresh();Draw(html);
        }catch(OperationCanceledException)when(ct.IsCancellationRequested){}
        catch(Exception ex){if(!ct.IsCancellationRequested){Status.Text=ex.Message;Draw("<h1>Unable to open this address</h1><p>Check the address or use a public static page.</p>");}}
        finally{if(pending==request)pending=null;}
    }
    static (string,Dictionary<string,Uri>) Parse(Uri u,string text,CancellationToken ct){
        using var doc=new HtmlParser().ParseDocument(text);
        var map=new Dictionary<string,Uri>();
        var body=new StringBuilder();
        var prefix="https://nexcut.invalid/"+Guid.NewGuid().ToString("N")+"/";
        bool search=u.IdnHost=="html.duckduckgo.com"&&u.AbsolutePath=="/html/";
        var seen=new HashSet<string>(StringComparer.Ordinal);
        var elements=doc.QuerySelectorAll(search?"a.result__a[href]":"h1,h2,h3,p,a[href],audio[src],video[src],source[src],img[src]");
        if(search)body.Append("<h1>Search results</h1>");
        foreach(var el in elements.Take(600)){
            ct.ThrowIfCancellationRequested();
            if(body.Length>300000)break;
            var link=el.GetAttribute("href")??el.GetAttribute("src");
            var label=WebUtility.HtmlEncode(new string((el.GetAttribute("alt")??el.TextContent).Trim().Take(700).ToArray()));
            if(link==null){var tag=el.LocalName=="p"?"p":"h2";body.Append($"<{tag}>{label}</{tag}>");continue;}
            if(link.StartsWith('#')||link.Length>4096||!Uri.TryCreate(u,link,out var dest)||dest.Scheme!="https"||dest.UserInfo!="")continue;
            if(dest.IdnHost=="duckduckgo.com"&&dest.AbsolutePath=="/l/"&&Uri.TryCreate(System.Web.HttpUtility.ParseQueryString(dest.Query)["uddg"],UriKind.Absolute,out var actual)&&actual.Scheme=="https")dest=actual;
            if(dest.UserInfo!=""||dest.AbsoluteUri.Length>4096||!seen.Add(dest.AbsoluteUri))continue;
            if(search&&(dest.IdnHost=="duckduckgo.com"||dest.IdnHost.EndsWith(".duckduckgo.com")))continue;
            var id=prefix+map.Count;map[id]=dest;
            body.Append($"<a href='{id}'>{(label==""?WebUtility.HtmlEncode(Path.GetFileName(dest.AbsolutePath)):label)}<small>{WebUtility.HtmlEncode(dest.IdnHost)} {(Transfer.Media(dest)?" · DIRECT MEDIA":"")}</small></a>");
            if(search&&el.Closest(".result")?.QuerySelector(".result__snippet") is {} info)
                body.Append("<p>"+WebUtility.HtmlEncode(new string(info.TextContent.Trim().Take(320).ToArray()))+"</p>");
        }
        if(search&&map.Count==0)body.Append("<p>No readable results. Try different search words or paste a direct public HTTPS address.</p>");
        return (body.Length==0?"<p>No supported text or links found.</p>":body.ToString(),map);
    }
}
