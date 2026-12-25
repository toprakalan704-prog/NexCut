using System.Windows;
namespace NexCut;
public partial class App:Application
{
    /// Windows 11 version 26H2. Setup.iss checks the same number.
    const int MinimumBuild=26300;
    Mutex? instance;
    /// Same number format on every PC. Set here because a change made inside the async OnStartup is undone when it returns.
    public App()=>CultureInfo.CurrentCulture=CultureInfo.DefaultThreadCurrentCulture=CultureInfo.InvariantCulture;
    protected override async void OnStartup(StartupEventArgs e)
    {
        base.OnStartup(e);
        ShutdownMode=ShutdownMode.OnExplicitShutdown;
        try{
#if STUDIO_TESTS
            if(e.Args is ["--live-search",var root]){
                var browser=new Discover{ShowActivated=false};browser.Show();
                try{await browser.LiveSearch(root);}
                finally{browser.Close();await browser.Cleanup();}
                Shutdown(0);return;
            }
            if(e.Args is ["--pipe-check"]){
                var test=new Discover{ShowActivated=false};test.Show();
                await test.Ready.Task;
                await test.Visit(new Uri("https://example.org/owned.wav"));
                test.Send.RaiseEvent(new RoutedEventArgs(System.Windows.Controls.Button.ClickEvent));
                await test.Cleanup();Shutdown();return;
            }
            if(e.Args.Length==2 && e.Args[0]=="--check"){
                await Checks.Run(Path.GetFullPath(e.Args[1]));
                Shutdown(0);return;
            }
            if(e.Args.Length==2 && e.Args[0].StartsWith("--window-")){
                await Studio.TestWindow(e.Args[0],Path.GetFullPath(e.Args[1]));
                Shutdown(0);return;
            }
#endif
            if(e.Args is ["--discover"] or ["--discover-owned"]){
                var reader=new Discover();
                reader.Closed+=async (_,_)=>{await reader.Cleanup();Shutdown();};
                reader.Show();
                if(e.Args[0]=="--discover-owned"){
                    // The editor owns the only writer. A crash closes it too.
                    await Task.Run(()=>{
                        try{using var pipe=Console.OpenStandardInput();pipe.ReadByte();}
                        catch(IOException){}
                    });
                    if(reader.IsVisible)reader.Close();
                }
                return;
            }
            if(Environment.OSVersion.Version.Build<MinimumBuild){
                MessageBox.Show("Cutvia Studio needs Windows 11 version 26H2 or newer.\n\nOpen Settings › Windows Update to update this PC.","Cutvia Studio");
                Shutdown(3);return;
            }
            instance=new Mutex(true,@"Local\NexCutStudio-02",out var first);
            if(!first){Shutdown(2);return;}
            Directory.CreateDirectory(Local.Root);
            ClearCache();
            try{Engine.PruneVisuals();}catch(UnauthorizedAccessException){}
            await Engine.Verify();
            ShutdownMode=ShutdownMode.OnMainWindowClose;
            Launch();
        }catch(Exception ex){
#if STUDIO_TESTS
            if(e.Args.Length==2)File.AppendAllText(Path.Combine(e.Args[1],"check.log"),ex.ToString());
            else
#endif
            MessageBox.Show(ex.Message,"Cutvia Studio");
            Shutdown(1);
        }
    }
    void Launch()=>new Studio().Show();
    internal static void ClearCache()
    {
        foreach(var file in new DirectoryInfo(Local.Root).EnumerateFiles()){
            if(file.Extension is not (".mp4" or ".wav" or ".mp3" or ".mov" or ".m4a" or ".jpg" or ".jpeg" or ".png" or ".flac"))continue;
            var stem=Path.GetFileNameWithoutExtension(file.Name);
            if((stem.StartsWith("proxy-")||stem.StartsWith(".nexcut-")) &&
               Guid.TryParseExact(stem[(stem.IndexOf('-')+1)..],"N",out _)){
                try{file.Delete();}catch(IOException){}
            }
        }
        foreach(var dir in new DirectoryInfo(Local.Root).EnumerateDirectories("job-*")){
            if(dir.Attributes.HasFlag(FileAttributes.ReparsePoint)||!Guid.TryParseExact(dir.Name[4..],"N",out _))continue;
            try{
                foreach(var file in dir.EnumerateFiles())
                    if(file.Name is "title.ttf" or "graph.txt" or "room.raw" or "comic1.png" or "comic2.png" || System.Text.RegularExpressions.Regex.IsMatch(file.Name,@"^(t\d{1,2}\.txt|look\d{1,2}\.cube)$"))
                        file.Delete();
                if(!dir.EnumerateFileSystemInfos().Any())dir.Delete();
            }catch(IOException){}
        }
    }
}
