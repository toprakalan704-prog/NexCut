using System.Windows;
using System.Windows.Controls;
using System.Windows.Controls.Primitives;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Threading;
using Microsoft.Win32;
using System.ComponentModel;
using System.Diagnostics;

namespace NexCut;
public partial class Studio:Window
{
    sealed record HomeCardItem(string Title,string MetaBadge,string StatusBadge,string Updated,string ActionKind,string? TargetPath);

    Project model=Project.Empty;
    readonly List<Project> history=[], future=[];
    readonly DispatcherTimer timer=new(){Interval=TimeSpan.FromMilliseconds(125)};
    CancellationTokenSource? job;
    bool refreshing,playing,updating,light,closing,dirty,loadingClip,snapEnabled=true;
    string themeMode="System";
    string homeFilter="All";
    int rotation;
    string? preview;
    double mediaWidth=280,inspectorWidth=315,timelineHeight=250;
    int Index=>Track.SelectedIndex;
    Clip? Current=>Index>=0&&Index<model.Clips.Length?model.Clips[Index]:null;
    static string Num(double d)=>d.ToString("0.###",CultureInfo.InvariantCulture);
    static string Time(double d)=>TimeSpan.FromSeconds(d).ToString(d>=3600?@"h\:mm\:ss\.ff":@"m\:ss\.ff");
    public Studio()
    {
        InitializeComponent();
        LookBox.ItemsSource=Grade.Looks.Select((name,i)=>i==0?"No look":name);LookBox.SelectedIndex=0;
        var prefs=Local.LoadPrefs();
        mediaWidth=prefs.MediaWidth;inspectorWidth=prefs.InspectorWidth;timelineHeight=prefs.TimelineHeight;
        snapEnabled=prefs.Snap;
        SnapToggle.IsChecked=SnapMenuToggle.IsChecked=snapEnabled;
        TimelineRow.Height=new GridLength(timelineHeight);
        MediaToggle.IsChecked=prefs.MediaOpen;
        InspectorToggle.IsChecked=prefs.InspectorOpen;
        if(!prefs.MediaOpen){MediaColumn.Width=new GridLength(0);MediaPanel.Visibility=MediaSplit.Visibility=Visibility.Collapsed;}
        else MediaColumn.Width=new GridLength(mediaWidth);
        if(!prefs.InspectorOpen){InspectorColumn.Width=new GridLength(0);InspectorPanel.Visibility=InspectorSplit.Visibility=Visibility.Collapsed;}
        else InspectorColumn.Width=new GridLength(inspectorWidth);
        SyncThemeUi(App.IsLightTheme,App.ActiveThemeMode);
        SystemEvents.UserPreferenceChanged+=OnSystemPreferenceChanged;

        timer.Tick+=(_,_)=>{
            if(!playing)return;
            Position(Player.Position.TotalSeconds);
        };
        Zoom.ValueChanged+=(_,_)=>ResizeTrack();
        Lanes.SizeChanged+=(_,_)=>UpdatePlayhead();
        Workspace.SizeChanged+=(_,e)=>{if(e.WidthChanged)FitPanels();};
        Mix.ValueChanged+=(_,_)=>{if(!refreshing&&model.Bed!=null&&job==null)Commit(model with{Mix=Mix.Value/100},Index);};
        Refresh(-1);
        ShowHomeIfEmpty();
        Note(File.Exists(Local.Recovery)?"A local autosave is available. Select Recover before starting another edit.":"Local workspace   /   Ctrl+I to import   /   F1 for shortcuts");
    }
    void ShowHomeIfEmpty()
    {
#if !STUDIO_TESTS
        if(model.Bin.Length==0&&model.Clips.Length==0)ShowHome(this,new RoutedEventArgs());
#endif
    }
    void OnSystemPreferenceChanged(object sender,UserPreferenceChangedEventArgs e)
    {
        if(themeMode!="System"||closing)return;
        Dispatcher.InvokeAsync(()=>{
            bool sysLight=Local.SystemPrefersLight();
            App.ApplyTheme(sysLight,"System");
            SyncThemeUi(sysLight,"System");
        });
    }
    void SyncThemeUi(bool isLight,string mode)
    {
        light=isLight;themeMode=mode;
        ThemeToggle.IsChecked=light;
        SystemThemeToggle.IsChecked=mode=="System";
        ThemeChip.Content=light?"☀  Light":"◐  Dark";
        HomeThemeButton.Content=light?"Switch to Dark theme":"Switch to Light theme";
    }
    void SaveUiPrefs()
    {
        var current=Local.LoadPrefs();
        Local.SavePrefs(current with{
            ThemeMode=themeMode,
            MediaWidth=mediaWidth,
            InspectorWidth=inspectorWidth,
            TimelineHeight=timelineHeight,
            MediaOpen=MediaToggle.IsChecked,
            InspectorOpen=InspectorToggle.IsChecked,
            Snap=snapEnabled
        });
    }
    internal void ShowHome(object s,RoutedEventArgs e)
    {
        if(job!=null){Note("Home is available after the current job finishes.");return;}
        HomeOverlay.Visibility=Visibility.Visible;
        RefreshHomeCards();
    }
    internal void HideHome(object s,RoutedEventArgs e)=>HomeOverlay.Visibility=Visibility.Collapsed;
    void NewProjectFromHome(object s,RoutedEventArgs e)
    {
        if(model.Bin.Length>0||model.Clips.Length>0)NewProject(s,e);
        HideHome(s,e);
    }
    void HomeImport(object s,RoutedEventArgs e){HideHome(s,e);Import(s,e);}
    async void HomeOpen(object s,RoutedEventArgs e)
    {
        if(job!=null)return;
        var dialog=new OpenFileDialog{Filter="Cutvia project|*.nexcut"};
        if(dialog.ShowDialog(this)==true){HideHome(s,e);await OpenFile(dialog.FileName);}
    }
    void HomeFilterAll(object s,RoutedEventArgs e){homeFilter="All";RefreshHomeCards();}
    void HomeFilterRecent(object s,RoutedEventArgs e){homeFilter="Recent";RefreshHomeCards();}
    void HomeFilterRecovered(object s,RoutedEventArgs e){homeFilter="Recovered";RefreshHomeCards();}
    void HomeSearchChanged(object s,TextChangedEventArgs e){
        HomeSearchHint.Visibility=string.IsNullOrEmpty(HomeSearch.Text)?Visibility.Visible:Visibility.Collapsed;
        RefreshHomeCards();
    }
    async void HomeCardClick(object s,RoutedEventArgs e)
    {
        if(s is not Button{Tag:HomeCardItem item})return;
        switch(item.ActionKind){
            case "Open" when item.TargetPath!=null:
                HideHome(s,e);
                await OpenFile(item.TargetPath);
                break;
            case "New":
                NewProjectFromHome(s,e);
                break;
            case "Import":
                HomeImport(s,e);
                break;
            case "BrowseFile":
                HomeOpen(s,e);
                break;
        }
    }
    void RefreshHomeCards()
    {
        var activeStyle=(Style)FindResource("Accent");
        var quietStyle=(Style)FindResource("Quiet");
        HomeTabAll.Style=homeFilter=="All"?activeStyle:quietStyle;
        HomeTabRecent.Style=homeFilter=="Recent"?activeStyle:quietStyle;
        HomeTabRecovered.Style=homeFilter=="Recovered"?activeStyle:quietStyle;
        var query=HomeSearch.Text.Trim();
        var cards=new List<HomeCardItem>();
        if(homeFilter is "All" or "Recovered"){
            if(File.Exists(Local.Recovery)){
                var dt=File.GetLastWriteTime(Local.Recovery);
                cards.Add(new HomeCardItem("Current Autosave Draft","Recovery · Local","Instant Recovery Available",dt.ToString("MMM d, HH:mm"),"Open",Local.Recovery));
            }
            int revNum=1;
            foreach(var rev in Local.Revisions().Take(3)){
                var dt=File.GetLastWriteTime(rev);
                cards.Add(new HomeCardItem($"Autosave Snapshot #{revNum++}","Revision · SHA-256 Verified","Auto-Recovered",dt.ToString("MMM d, HH:mm"),"Open",rev));
            }
        }
        if(homeFilter is "All" or "Recent"){
            foreach(var path in (Local.LoadPrefs().Recent??[]).Where(File.Exists)){
                var dt=File.GetLastWriteTime(path);
                cards.Add(new HomeCardItem(Path.GetFileNameWithoutExtension(path),".nexcut project","Saved Locally",dt.ToString("MMM d, HH:mm"),"Open",path));
            }
        }
        if(cards.Count==0&&string.IsNullOrEmpty(query)){
            cards.Add(new HomeCardItem("Blank Timeline Project","1080p / 2K / 4K","Ready · Local Workspace","Start fresh","New",null));
            cards.Add(new HomeCardItem("Import Local Media","MP4 · MOV · WAV · PNG","Zero Uploads","Drop or browse","Import",null));
            cards.Add(new HomeCardItem("Open Existing Project",".nexcut v1 / v2","Relink Supported","Browse PC","BrowseFile",null));
        }
        if(!string.IsNullOrEmpty(query))
            cards=cards.Where(c=>c.Title.Contains(query,StringComparison.OrdinalIgnoreCase)||c.MetaBadge.Contains(query,StringComparison.OrdinalIgnoreCase)).ToList();
        HomeCards.ItemsSource=cards;
        try{
            var root=Path.GetPathRoot(Local.Root)??"C:\\";
            double freeGb=new DriveInfo(root).AvailableFreeSpace/1073741824.0;
            HomeStorageText.Text=$"Local storage: {freeGb:0.#} GB available on {root.TrimEnd('\\')} · No cloud upload required";
        }catch{HomeStorageText.Text="Local storage ready";}
    }
    void Note(string text)=>Status.Text=text;
    void Error(Exception e){
        Note(e.Message);
        if(!closing)MessageBox.Show(this,e.Message,"Cutvia Studio",MessageBoxButton.OK,MessageBoxImage.Warning);
    }
    void Try(Action action){if(job==null)try{action();}catch(Exception ex){Error(ex);}}
    async Task Work(string label,Func<CancellationToken,Task> run){
        if(job!=null)return;
        using var cts=new CancellationTokenSource();
        job=cts;
        Cancel.IsEnabled=true;
        Progress.IsIndeterminate=true;
        Fields.IsEnabled=Mix.IsEnabled=Track.IsEnabled=false;
        Pause();
        Note(label);
        try{await run(cts.Token);}
        catch(OperationCanceledException){Note("Cancelled. No new output saved.");}
        catch(Exception ex){Error(ex);}
        finally{
            job=null;Cancel.IsEnabled=false;Progress.IsIndeterminate=false;Progress.Value=0;
            Fields.IsEnabled=Current!=null;Mix.IsEnabled=model.Bed!=null;Track.IsEnabled=true;
            if(closing)Close();
        }
    }
    void OpenAudio(object s,RoutedEventArgs e)=>Try(()=>{
        if(Current==null){Note("Add a clip to the timeline first.");return;}
        Pause();
        new AudioLab(this,model,Index,(int)Threads.Value,next=>Commit(next,Index)).ShowDialog();
    });
    void Abort(object s,RoutedEventArgs e)=>job?.Cancel();
    void Leaving(object? s,CancelEventArgs e){
        if(job!=null){closing=true;e.Cancel=true;job.Cancel();return;}
        closing=true;
        SystemEvents.UserPreferenceChanged-=OnSystemPreferenceChanged;
        if(reader is {HasExited:false})reader.CloseMainWindow();
        ResetPlayer();
    }
    void Position(double seconds){
        updating=true;Seek.Value=seconds;updating=false;
        UpdateHud();
        Clock.Text=Time(Seek.Value)+"  /  "+Time(Seek.Maximum);
        UpdatePlayhead();
    }
    /// Badges on the preview: rendered size, clip number and color look at the playhead.
    void UpdateHud(){
        Hud.Visibility=preview!=null&&Welcome.Visibility!=Visibility.Visible?Visibility.Visible:Visibility.Collapsed;
        if(Hud.Visibility!=Visibility.Visible||model.Clips.Length==0)return;
        int i=0;double left=Seek.Value;
        while(i<model.Clips.Length-1&&left>=model.Clips[i].Length)left-=model.Clips[i++].Length;
        var c=model.Clips[i];
        HudSize.Text=$"{Frame.Width:0}×{Frame.Height:0} preview";
        HudClip.Text=$"Clip {i+1}/{model.Clips.Length}";
        HudLook.Text=c.Look>0?Grade.Looks[c.Look]:"Adjusted";
        HudLookBadge.Visibility=Grade.Neutral(c)?Visibility.Collapsed:Visibility.Visible;
    }
    void Pause(){timer.Stop();playing=false;Player.Pause();Play.Content="▶  Play";}
    void ResetPlayer(){
        Pause();Player.Close();Player.Source=null;
        if(preview!=null){try{File.Delete(preview);}catch(IOException){}preview=null;}
        Welcome.Visibility=Visibility.Visible;
        Viewer.Text="Program monitor";
        Seek.Maximum=Current?.Length??Unset;
        Position(0);
        Hint.Text=Current?.Media.Name??"Start with a clip";
        More.Text=Current==null?"Import media or open a saved project":"Press Play to render a preview of the timeline";
        Play.IsEnabled=Current!=null;
    }
    void StartPlayer(){Player.Play();timer.Start();playing=true;Play.Content="Ⅱ  Pause";}
    /// Not 0: WPF draws the thumb of an empty range at the far end.
    const double Unset=.001;
    double startAfterRender;
    void Opened(object sender,RoutedEventArgs e){
        if(preview==null)return;
        Welcome.Visibility=Visibility.Collapsed;
        if(Player.NaturalVideoWidth>0&&Player.NaturalVideoHeight>0){Frame.Width=Player.NaturalVideoWidth;Frame.Height=Player.NaturalVideoHeight;DrawGuides();}
        Seek.Maximum=model.Duration;
        Player.Position=TimeSpan.FromSeconds(startAfterRender);
        StartPlayer();
    }
    void Failed(object sender,ExceptionRoutedEventArgs e){
        ResetPlayer();Note("Windows playback failed. Check Windows media features. "+e.ErrorException.Message);
    }
    void Ended(object sender,RoutedEventArgs e)=>Stop(sender,e);
    void Stop(object s,RoutedEventArgs e){Pause();Player.Position=TimeSpan.Zero;Position(0);}
    void Scrub(object s,RoutedPropertyChangedEventArgs<double> e){
        if(updating||!IsLoaded)return;
        if(preview!=null)Player.Position=TimeSpan.FromSeconds(Seek.Value);
        Position(Seek.Value);
    }
    void Toggle(object s,RoutedEventArgs e){
        if(job!=null)return;
        if(preview==null){PreviewEdit(s,e);return;}
        if(playing)Pause();else StartPlayer();
    }
    void StepBy(double delta){
        if(Current==null||job!=null)return;
        if(playing)Pause();
        Seek.Value=Math.Clamp(Seek.Value+delta,0,Seek.Maximum);
    }
    void StepBackward(object s,RoutedEventArgs e)=>StepBy(-1.0);
    void StepForward(object s,RoutedEventArgs e)=>StepBy(1.0);
    async void PreviewEdit(object s,RoutedEventArgs e){
        if(job!=null||Current==null)return;
        double pos=preview==null?model.Clips.Take(Index).Sum(c=>c.Length)+Seek.Value:Seek.Value;
        ResetPlayer();More.Text="Rendering the preview";
        await Work("Rendering timeline preview…",async ct=>{
            var path=Path.Combine(Local.Root,"proxy-"+Guid.NewGuid().ToString("N")+".mp4");
            if(model.Duration>1200)throw new IOException("Preview is limited to 20 minutes. Shorten the timeline or export directly.");
            await Render(path,360,false,ct);
            preview=path;startAfterRender=pos<model.Duration?pos:0;
            Viewer.Text="Timeline   /   360p preview";
            More.Text="Opening the preview";
            Player.Source=new Uri(path);Player.Play();
        });
        if(preview==null&&Current!=null)More.Text="Press Play to render a preview of the timeline";
    }
    async Task Render(string path,int height,bool hw,CancellationToken ct,ExportSettings? settings=null){
        var sw=Stopwatch.StartNew();
        var enc=await Engine.Render(model,path,height,hw,(int)Threads.Value,new Progress<double>(x=>{
            if(job?.Token!=ct)return;
            Progress.IsIndeterminate=false;Progress.Value=x;Note($"Rendering {height}p   /   {x*100:0}%");
        }),ct,settings);
        Note($"{(height==360?"Preview ready":"Saved "+path)}   /   {enc}   /   {sw.Elapsed.TotalSeconds:0.0}s");
    }
    async void Export(object s,RoutedEventArgs e){
        if(job!=null||Current==null){Note("Add a clip to the timeline before exporting.");return;}
        await Work("Reading source timestamps…",async ct=>{
            var info=await Engine.Analyze(model,ct);
            var options=new ExportDialog(info,model.Duration,Accel.IsChecked==true,ct){Owner=this};
            if(options.ShowDialog()!=true)return;
            var settings=options.Selection;
            var dialog=new SaveFileDialog{Filter="MP4 video|*.mp4",FileName="Cutvia.mp4",OverwritePrompt=false};
            if(dialog.ShowDialog(this)==true)
                await Render(dialog.FileName,settings.Size,Accel.IsChecked==true,ct,settings);
        });
    }
    void Refresh(int index){
        refreshing=true;
        if(model.Bin.Length>0||model.Clips.Length>0)HomeOverlay.Visibility=Visibility.Collapsed;
        int bin=Bin.SelectedIndex;
        Bin.ItemsSource=model.Bin;
        Bin.SelectedIndex=Math.Clamp(bin,0,Math.Max(0,model.Bin.Length-1));
        DropHint.Visibility=model.Bin.Length==0?Visibility.Visible:Visibility.Collapsed;
        BinCount.Text=model.Bin.Length==0?"":$"  {model.Bin.Length} item{(model.Bin.Length==1?"":"s")}";
        Track.Items.Clear();AudioLane.Children.Clear();clipThumbs.Clear();clipWaves.Clear();
        double time=0;
        foreach(var c in model.Clips){
            var thumb=new Border{Background=new SolidColorBrush(c.Media.Kind=="Audio"?Color.FromRgb(0x18,0x24,0x40):Color.FromRgb(0x1D,0x2B,0x4F))};
            var label=new StackPanel{Margin=new Thickness(8,5,8,0),VerticalAlignment=VerticalAlignment.Top};
            label.Children.Add(new TextBlock{Text=(c.Title!=""?"T  ":"")+c.Media.Name,TextTrimming=TextTrimming.CharacterEllipsis,FontWeight=FontWeights.SemiBold,Foreground=Brushes.White});
            label.Children.Add(new TextBlock{Text=$"{Num(c.Length)} s"+(c.Rate!=1?$"  ·  {Num(c.Rate)}×":"")+(c.Motion!=0?"  ·  Motion":""),FontSize=11,Foreground=new SolidColorBrush(Color.FromArgb(220,255,255,255))});
            var shade=new Border{Background=new LinearGradientBrush(Color.FromArgb(195,14,17,23),Color.FromArgb(0,14,17,23),90),Height=38,VerticalAlignment=VerticalAlignment.Top};
            var block=new Grid{ClipToBounds=true};block.Children.Add(thumb);block.Children.Add(shade);block.Children.Add(label);
            var item=new ListBoxItem{Content=block,ToolTip=$"{c.Media.Name}\nStarts {Time(time)}   ·   {Num(c.Length)} s"};
            System.Windows.Automation.AutomationProperties.SetName(item,$"Clip {Track.Items.Count+1}: {c.Media.Name}, {Num(c.Length)} seconds");
            Track.Items.Add(item);
            clipThumbs.Add(thumb);
            var wave=new System.Windows.Shapes.Path{Stretch=Stretch.Fill,Fill=(Brush)FindResource("Sky"),Opacity=.85,Margin=new Thickness(0,4,0,4)};
            AudioLane.Children.Add(new Border{Background=new SolidColorBrush(c.Media.Audio?Color.FromRgb(0x1A,0x24,0x3E):Color.FromRgb(0x14,0x19,0x24)),CornerRadius=new CornerRadius(6),
                BorderBrush=(Brush)FindResource("Lane"),BorderThickness=new Thickness(0,0,1,0),ClipToBounds=true,
                Child=c.Media.Audio?wave:new TextBlock{Text="no audio",FontSize=11,Foreground=Brushes.Gray,Margin=new Thickness(6,0,0,0),VerticalAlignment=VerticalAlignment.Center}});
            clipWaves.Add(wave);
            time+=c.Length;
        }
        ResizeTrack();
        Track.SelectedIndex=Math.Min(index,model.Clips.Length-1);
        EmptyTrack.Visibility=model.Clips.Length==0?Visibility.Visible:Visibility.Collapsed;
        Total.Text=Time(time);
        Bed.Text=model.Bed==null?"No soundtrack":$"♫  {model.Bed.Name}   ·   {model.Mix*100:0}%";
        if(model.Tracks.Length>0)Bed.Text+=$"    ·    Audio Lab: {model.Tracks.Length} layer{(model.Tracks.Length==1?"":"s")}";
        BedWave.Data=null;
        Mix.Value=model.Mix*100;
        Mix.IsEnabled=RemoveBed.IsEnabled=model.Bed!=null;
        UndoButton.IsEnabled=UndoItem.IsEnabled=history.Count>0;RedoButton.IsEnabled=RedoItem.IsEnabled=future.Count>0;
        _=LoadVisuals(++visualEpoch);
        Recovery.IsEnabled=File.Exists(Local.Recovery)||Local.Revisions().Any();Cancel.IsEnabled=job!=null;
        ResetPlayer();
        refreshing=false;LoadClip();
    }
    readonly List<Border> clipThumbs=[];
    readonly List<System.Windows.Shapes.Path> clipWaves=[];
    int visualEpoch;
    /// Widths are exactly proportional to clip length so the ruler, playhead and lanes line up.
    void ResizeTrack(){
        double px=Zoom.Value;
        for(int i=0;i<Track.Items.Count;i++){
            double w=Math.Max(1,model.Clips[i].Length*px);
            ((ListBoxItem)Track.Items[i]).Width=w;
            ((FrameworkElement)AudioLane.Children[i]).Width=w;
        }
        double total=model.Duration*px;
        BedLane.Width=model.Bed==null?0:Math.Max(1,total);
        BedLane.Visibility=model.Bed==null?Visibility.Hidden:Visibility.Visible;
        Lanes.Width=total+40;
        DrawRuler(total);
        UpdatePlayhead();
    }
    void DrawRuler(double total){
        Ruler.Children.Clear();
        Ruler.Width=total+40;
        if(model.Clips.Length==0)return;
        double px=Zoom.Value,step=new[]{.5,1,2,5,10,15,30,60,120,300,600,1200}.First(x=>x*px>=72||x==1200);
        var muted=(Brush)FindResource("Muted");
        for(double t=0;t<=model.Duration+1e-6;t+=step){
            double x=Math.Round(t*px);
            Ruler.Children.Add(new System.Windows.Shapes.Line{X1=x+.5,X2=x+.5,Y1=14,Y2=22,Stroke=muted,StrokeThickness=1});
            var label=new TextBlock{Text=t<3600?TimeSpan.FromSeconds(t).ToString(step<1?@"m\:ss\.f":@"m\:ss"):TimeSpan.FromSeconds(t).ToString(@"h\:mm\:ss"),FontSize=10,Foreground=muted};
            Canvas.SetLeft(label,x+3);Canvas.SetTop(label,1);Ruler.Children.Add(label);
            for(int k=1;k<4&&step*px>=40;k++){
                double m=Math.Round((t+step*k/4)*px);
                if(m>total)break;
                Ruler.Children.Add(new System.Windows.Shapes.Line{X1=m+.5,X2=m+.5,Y1=18,Y2=22,Stroke=muted,StrokeThickness=1,Opacity=.5});
            }
        }
    }
    static System.Windows.Media.Imaging.BitmapImage Picture(string path){
        var image=new System.Windows.Media.Imaging.BitmapImage();
        image.BeginInit();image.CacheOption=System.Windows.Media.Imaging.BitmapCacheOption.OnLoad;
        image.DecodePixelHeight=96;image.UriSource=new Uri(path);image.EndInit();image.Freeze();
        return image;
    }
    static Geometry WaveSlice(double[] peaks,double from,double to){
        int a=(int)Math.Clamp(from*peaks.Length,0,peaks.Length-1),b=(int)Math.Clamp(to*peaks.Length,a+1,peaks.Length);
        var g=new StreamGeometry();
        using(var ctx=g.Open()){
            double Level(double v)=>Math.Max(.02,Math.Sqrt(v));
            ctx.BeginFigure(new Point(0,0),true,true);
            for(int i=a;i<b;i++)ctx.LineTo(new Point(i-a,-Level(peaks[i])),false,false);
            for(int i=b-1;i>=a;i--)ctx.LineTo(new Point(i-a,Level(peaks[i])),false,false);
            // Invisible bounds so quiet audio stays small instead of being stretched to the lane height.
            ctx.BeginFigure(new Point(0,-1),false,false);ctx.LineTo(new Point(0,1),false,false);
        }
        g.Freeze();return g;
    }
    /// Thumbnails and waveforms load in the background; a newer Refresh abandons older work.
    async Task LoadVisuals(int epoch){
        if(!Engine.VisualsEnabled)return;
        var clips=model.Clips;var bed=model.Bed;
        try{
            for(int i=0;i<clips.Length&&epoch==visualEpoch;i++){
                var c=clips[i];
                if(await Engine.Thumbnail(c.Media,c.In+(c.Out-c.In)*.25,CancellationToken.None) is string png&&epoch==visualEpoch){
                    var pic=Picture(png);
                    double tile=64*pic.PixelWidth/Math.Max(1.0,pic.PixelHeight);
                    clipThumbs[i].Background=new ImageBrush(pic){TileMode=TileMode.Tile,ViewportUnits=BrushMappingMode.Absolute,Viewport=new Rect(0,0,tile,64),Stretch=Stretch.UniformToFill};
                }
                if(await Engine.Waveform(c.Media,CancellationToken.None) is double[] peaks&&epoch==visualEpoch)
                    clipWaves[i].Data=WaveSlice(peaks,c.In/c.Media.Seconds,c.Out/c.Media.Seconds);
            }
            if(bed!=null&&epoch==visualEpoch&&await Engine.Waveform(bed,CancellationToken.None) is double[] music&&epoch==visualEpoch)
                BedWave.Data=WaveSlice(music,0,Math.Min(1,model.Duration/bed.Seconds));
        }catch(Exception ex) when(ex is IOException or InvalidDataException or TimeoutException or UnauthorizedAccessException){
            if(epoch==visualEpoch)Note("Timeline thumbnails unavailable: "+ex.Message);
        }
    }
    async void BinThumbLoaded(object s,RoutedEventArgs e){
        if(!Engine.VisualsEnabled||s is not Image{Tag:Source src} img||img.Source!=null||src.Kind=="Audio")return;
        try{
            if(await Engine.Thumbnail(src,Math.Min(1,src.Seconds/4),CancellationToken.None) is string png&&ReferenceEquals(img.Tag,src))img.Source=Picture(png);
        }catch(Exception ex) when(ex is IOException or InvalidDataException or TimeoutException or UnauthorizedAccessException){}
    }
    internal bool HasUnappliedInspectorChanges(){
        if(Current is not Clip c)return false;
        return StartAt.Text!=Num(c.In)||EndAt.Text!=Num(c.Out)||Rate.Text!=Num(c.Rate)||
               Gain.Text!=Num(c.Gain*100)||Fade.Text!=Num(c.Fade)||Crop.Text!=c.Crop.ToString()||
               Caption.Text!=c.Title||(Mono.IsChecked==true)!=c.Mono||(Dip.IsChecked==true)!=c.Dip||
               Art.SelectedIndex!=c.Art||rotation!=c.Turns||LookBox.SelectedIndex!=c.Look||
               (int)Bright.Value!=c.Brightness||(int)Contrast.Value!=c.Contrast||(int)Satur.Value!=c.Saturation||
               (int)OpacitySlider.Value!=(int)Math.Round(c.Opacity*100)||MotionBox.SelectedIndex!=c.Motion||
               EasingBox.SelectedIndex!=c.Easing||MaskBox.SelectedIndex!=c.Mask||BlendBox.SelectedIndex!=c.Blend||
               TitleAnimBox.SelectedIndex!=c.TitleAnim;
    }
    internal void UpdateInspectorState(){
        if(loadingClip||!IsInitialized)return;
        bool modified=HasUnappliedInspectorChanges();
        ApplyButton.Content=modified?"Apply *":"Apply";
    }
    void InspectorEdited(object s,RoutedEventArgs e)=>UpdateInspectorState();
    void InspectorKeys(object s,KeyEventArgs e){
        if(e.Key==Key.Enter&&Keyboard.Modifiers==ModifierKeys.Control){Apply(s,e);e.Handled=true;}
    }
    void Selected(object sender,SelectionChangedEventArgs e){
        if(refreshing)return;
        bool lostDraft=(string)ApplyButton.Content=="Apply *";
        LoadClip();
        if(lostDraft)Note("Switched clip   /   Unapplied inspector edits were not committed (use Apply or Ctrl+Enter)");
    }
    void LoadClip(){
        loadingClip=true;
        try{
            Fields.IsEnabled=Current!=null;
            Fields.Visibility=ApplyButton.Visibility=Current!=null?Visibility.Visible:Visibility.Collapsed;
            InspectorEmpty.Visibility=Current!=null?Visibility.Collapsed:Visibility.Visible;
            ClipName.Text=Current is Clip shown?$"Clip {Index+1} of {model.Clips.Length}   ·   {shown.Media.Name}":"";
            if(preview==null){
                Seek.Maximum=Current?.Length??Unset;
                Position(0);
                Hint.Text=Current?.Media.Name??"Start with a clip";
                More.Text=Current==null?"Import media or open a saved project":"Press Play to render a preview of the timeline";
                Play.IsEnabled=Current!=null;
            }else if(!playing&&Current!=null){
                var clipOffset=model.Clips.Take(Index).Sum(x=>x.Length);
                Player.Position=TimeSpan.FromSeconds(clipOffset);
                Position(clipOffset);
            }
            if(Current is not Clip c){
                foreach(var box in new[]{StartAt,EndAt,Rate,Gain,Fade,Crop,Caption})box.Clear();
                Art.SelectedIndex=LookBox.SelectedIndex=MotionBox.SelectedIndex=EasingBox.SelectedIndex=MaskBox.SelectedIndex=BlendBox.SelectedIndex=TitleAnimBox.SelectedIndex=0;
                Bright.Value=Contrast.Value=Satur.Value=0;OpacitySlider.Value=100;Mono.IsChecked=Dip.IsChecked=false;return;
            }
            Track.ScrollIntoView(Track.SelectedItem);
            StartAt.Text=Num(c.In);EndAt.Text=Num(c.Out);Rate.Text=Num(c.Rate);
            Gain.Text=Num(c.Gain*100);Fade.Text=Num(c.Fade);Crop.Text=c.Crop.ToString();
            Caption.Text=c.Title;Mono.IsChecked=c.Mono;Dip.IsChecked=c.Dip;
            LookBox.SelectedIndex=c.Look;Bright.Value=c.Brightness;Contrast.Value=c.Contrast;Satur.Value=c.Saturation;
            OpacitySlider.Value=Math.Round(c.Opacity*100);MotionBox.SelectedIndex=c.Motion;EasingBox.SelectedIndex=c.Easing;
            MaskBox.SelectedIndex=c.Mask;BlendBox.SelectedIndex=c.Blend;TitleAnimBox.SelectedIndex=c.TitleAnim;
            Art.SelectedIndex=c.Art;rotation=c.Turns;Rotate.Content=$"↻ {rotation*90}°";
        }finally{
            loadingClip=false;
            UpdateInspectorState();
        }
    }
    bool CanReplace()=>!dirty||MessageBox.Show(this,"Replace the current edit? Save a project copy first if you want to keep it.","Cutvia Studio",MessageBoxButton.YesNo)==MessageBoxResult.Yes;
    void Commit(Project next,int index){
        next.Check();
        if(model==Project.Empty && File.Exists(Local.Recovery) && !dirty &&
           MessageBox.Show(this,"Replace the existing recovery draft with this edit? Choose No to recover it first.","Cutvia Studio",MessageBoxButton.YesNo)!=MessageBoxResult.Yes)return;
        Local.Save(next,Local.Recovery);
        history.Add(model);if(history.Count>60)history.RemoveAt(0);future.Clear();
        model=next;dirty=true;Refresh(index);Note("Autosaved   /   Apply inspector changes before preview or export");
        SaveNote($"Autosaved {DateTime.Now:HH:mm}   ·   not saved to a project file");
    }
    void Travel(List<Project> from,List<Project> to){
        if(from.Count==0)return;
        Local.Save(from[^1],Local.Recovery);
        to.Add(model);model=from[^1];from.RemoveAt(from.Count-1);
        dirty=true;Refresh(Math.Max(0,Index));Note("Autosaved");
        SaveNote($"Autosaved {DateTime.Now:HH:mm}   ·   not saved to a project file");
    }
    void Undo(object s,RoutedEventArgs e)=>Try(()=>Travel(history,future));
    void Redo(object s,RoutedEventArgs e)=>Try(()=>Travel(future,history));
    void Turn(object s,RoutedEventArgs e){rotation=(rotation+1)%4;Rotate.Content=$"↻ {rotation*90}°";UpdateInspectorState();}
    void Apply(object s,RoutedEventArgs e)=>Try(()=>{
        if(Current is not Clip c)return;
        double Read(TextBox box)=>double.TryParse(box.Text.Replace(',','.'),NumberStyles.Float,CultureInfo.InvariantCulture,out var d)&&double.IsFinite(d)?d:throw new InvalidDataException("Enter a number for "+System.Windows.Automation.AutomationProperties.GetName(box));
        var clips=model.Clips.ToArray();
        clips[Index]=c with{In=Read(StartAt),Out=Read(EndAt),Fade=Read(Fade),Gain=Read(Gain)/100,
            Crop=(int)Read(Crop),Turns=rotation,Rate=Read(Rate),Title=Caption.Text,Mono=Mono.IsChecked==true,Dip=Dip.IsChecked==true,Art=Art.SelectedIndex,
            Look=LookBox.SelectedIndex,Brightness=(int)Bright.Value,Contrast=(int)Contrast.Value,Saturation=(int)Satur.Value,
            Opacity=OpacitySlider.Value/100d,Motion=MotionBox.SelectedIndex,Easing=EasingBox.SelectedIndex,
            Mask=MaskBox.SelectedIndex,Blend=BlendBox.SelectedIndex,TitleAnim=TitleAnimBox.SelectedIndex};
        Commit(model with{Clips=clips},Index);
    });
    void MarkIn(object s,RoutedEventArgs e)=>Try(()=>{
        if(Current is not Clip c)return;
        double localOffset=preview!=null?Math.Clamp(Seek.Value-Offset(Index),0,c.Length):Seek.Value;
        double nextIn=Math.Min(c.Out-0.1,c.In+localOffset*c.Rate);
        StartAt.Text=Num(nextIn);
        Apply(s,e);
    });
    void MarkOut(object s,RoutedEventArgs e)=>Try(()=>{
        if(Current is not Clip c)return;
        double localOffset=preview!=null?Math.Clamp(Seek.Value-Offset(Index),0,c.Length):Seek.Value;
        double nextOut=Math.Max(c.In+0.1,c.In+localOffset*c.Rate);
        EndAt.Text=Num(nextOut);
        Apply(s,e);
    });
    void Split(object s,RoutedEventArgs e)=>Try(()=>{
        if(Current==null)return;
        int i=Index;double pos=Seek.Value;
        if(preview!=null){i=0;while(i<model.Clips.Length-1&&pos>=model.Clips[i].Length)pos-=model.Clips[i++].Length;}
        Commit(model.Split(i,pos),i+1);
    });
    void Move(int delta)=>Try(()=>{
        int i=Index,j=i+delta;
        if(i<0||j<0||j>=model.Clips.Length)return;
        var clips=model.Clips.ToArray();(clips[i],clips[j])=(clips[j],clips[i]);
        Commit(model with{Clips=clips},j);
    });
    void Duplicate(object s,RoutedEventArgs e)=>Try(()=>{
        if(Current is Clip c)Commit(model with{Clips=[..model.Clips.Take(Index+1),c,..model.Clips.Skip(Index+1)]},Index+1);
    });
    void Earlier(object s,RoutedEventArgs e)=>Move(-1);
    void Later(object s,RoutedEventArgs e)=>Move(1);
    void Remove(object s,RoutedEventArgs e)=>Try(()=>{if(Index>=0)Commit(model with{Clips=model.Clips.Where((_,i)=>i!=Index).ToArray()},Index);});
    void Add(object s,RoutedEventArgs e)=>Try(()=>{if(Bin.SelectedItem is Source item)Commit(model with{Clips=[..model.Clips,NexCut.Clip.From(item)]},model.Clips.Length);});
    void Soundtrack(object s,RoutedEventArgs e)=>Try(()=>{
        if(Bin.SelectedItem is Source {Audio:true} item)Commit(model with{Bed=item},Index);
        else Note("Select media that has an audio stream.");
    });
    void ClearBed(object s,RoutedEventArgs e)=>Try(()=>Commit(model with{Bed=null},Index));
    async Task LoadFiles(string[] paths)=>await Work("Checking local media…",async ct=>{
        if(paths.Length>100)throw new IOException("Import up to 100 items.");
        var entries=new List<Source>();
        foreach(var path in paths)entries.Add(await Engine.Probe(path,ct));
        AddSources(entries);
    });
    Credit[] WithCredit(Credit note)=>[..(model.Credits??[]).Where(c=>!string.Equals(c.Path,note.Path,StringComparison.OrdinalIgnoreCase)),note];
    void EditCredit(object s,RoutedEventArgs e)=>Try(()=>{
        if(Bin.SelectedItem is not Source src){Note("Select a media bin item first.");return;}
        Pause();
        var current=model.Credits?.FirstOrDefault(c=>c.Path==src.Path)??new Credit(src.Path,"","","","");
        var review=new Review(this,current);
#if STUDIO_TESTS
        ConfigureReview?.Invoke(review);
#endif
        if(review.ShowDialog()==true&&review.Result is {} note&&note!=current)
            Commit(model with{Credits=WithCredit(note)},Index);
    });
    void AddSources(List<Source> entries,Credit? credit=null){
        var bin=model.Bin.Concat(entries).Distinct().ToArray();
        var clips=model.Clips.Length==0&&entries.Count>0?new[]{NexCut.Clip.From(entries[0])}:model.Clips;
        Commit(model with{Bin=bin,Clips=clips,Credits=credit==null?model.Credits:WithCredit(credit)},Math.Max(0,Index));
    }
    async void Import(object s,RoutedEventArgs e){
        if(job!=null)return;
        var dialog=new OpenFileDialog{Multiselect=true,Filter="Media|*.mp4;*.mov;*.m4a;*.wav;*.flac;*.mp3;*.jpg;*.jpeg;*.png"};
        if(dialog.ShowDialog(this)==true)await LoadFiles(dialog.FileNames);
    }
    async void OnDrop(object s,DragEventArgs e){
        if(e.Data.GetData(DataFormats.FileDrop) is string[] files)await LoadFiles(files);
    }
    void Save(object s,RoutedEventArgs e)=>Try(()=>{
        var dialog=new SaveFileDialog{Filter="Cutvia project|*.nexcut",FileName=projectName+".nexcut"};
        if(dialog.ShowDialog(this)!=true)return;
        Local.Save(model,dialog.FileName);Local.RememberRecent(dialog.FileName);dirty=false;projectName=Path.GetFileNameWithoutExtension(dialog.FileName);Note("Saved   /   "+dialog.FileName);
        SaveNote($"Saved {DateTime.Now:HH:mm}   ·   {Path.GetFileName(dialog.FileName)}");
    });
    void NewProject(object s,RoutedEventArgs e)=>Try(()=>{
        if(!CanReplace())return;
        history.Clear();future.Clear();model=Project.Empty;dirty=false;projectName="Untitled";Refresh(-1);Note("New project");SaveNote("New project");
    });
    async Task OpenFile(string path){
        if(job!=null||!CanReplace())return;
        await Work("Verifying project sources…",async ct=>{
            var next=await Local.Open(path,ct,(missing,_)=>Dispatcher.InvokeAsync(()=>{
                if(closing||!IsActive)return (string?)null;
                if(MessageBox.Show(this,$"Missing source file: {missing.Name}\n\nLocate the moved media file to relink this project?","Relink Media · Cutvia Studio",MessageBoxButton.YesNo,MessageBoxImage.Question)!=MessageBoxResult.Yes)
                    return null;
                var ext=Path.GetExtension(missing.Path);
                var locate=new OpenFileDialog{Title=$"Locate {missing.Name}",FileName=missing.Name,Filter=$"Matching media (*{ext})|*{ext}|All supported media|*.mp4;*.mov;*.m4a;*.wav;*.flac;*.mp3;*.jpg;*.jpeg;*.png"};
                return locate.ShowDialog(this)==true?locate.FileName:null;
            }).Task);
            model=next;history.Clear();future.Clear();dirty=path==Local.Recovery||Local.Revisions().Contains(path);
            if(!dirty)Local.RememberRecent(path);
            projectName=dirty?"Untitled":Path.GetFileNameWithoutExtension(path);Refresh(0);Note("Opened   /   "+path);
            SaveNote(dirty?"Recovered draft   ·   not saved to a project file":$"Opened   ·   {Path.GetFileName(path)}");
        });
    }
    void Recover(object s,RoutedEventArgs e)=>Try(()=>{
        var menu=new ContextMenu{PlacementTarget=FileMenu,Placement=System.Windows.Controls.Primitives.PlacementMode.Bottom};
        foreach(var path in Local.Revisions().Prepend(Local.Recovery).Where(File.Exists)){
            var entry=new MenuItem{Header=(path==Local.Recovery?"Current autosave":"Revision")+"   ·   "+File.GetLastWriteTime(path).ToString("MMM d, HH:mm:ss.fff")};
            entry.Click+=async (_,_)=>await OpenFile(path);
            menu.Items.Add(entry);
        }
        menu.IsOpen=true;
    });
    async void Open(object s,RoutedEventArgs e){
        if(job!=null)return;
        var dialog=new OpenFileDialog{Filter="Cutvia project|*.nexcut"};
        if(dialog.ShowDialog(this)==true)await OpenFile(dialog.FileName);
    }
    void Theme(object s,RoutedEventArgs e){
        bool nextLight=!light;
        string nextMode=nextLight?"Light":"Dark";
        App.ApplyTheme(nextLight,nextMode);
        SyncThemeUi(nextLight,nextMode);
        SaveUiPrefs();
    }
    void FollowSystemTheme(object s,RoutedEventArgs e){
        bool sysLight=Local.SystemPrefersLight();
        App.ApplyTheme(sysLight,"System");
        SyncThemeUi(sysLight,"System");
        SaveUiPrefs();
    }
    void ExitApp(object s,RoutedEventArgs e)=>Close();
    void About(object s,RoutedEventArgs e){
        var version=typeof(Studio).Assembly.GetCustomAttributes(typeof(System.Reflection.AssemblyInformationalVersionAttribute),false)
            .OfType<System.Reflection.AssemblyInformationalVersionAttribute>().FirstOrDefault()?.InformationalVersion??"";
        MessageBox.Show(this,$"Cutvia Studio {version}\n\nFree, local-first video editing. No ads, no subscriptions, no watermarks and no required account. Your media stays on this PC.",
            "About Cutvia Studio",MessageBoxButton.OK,MessageBoxImage.Information);
    }
    /// Keeps the preview usable on small screens: side panels shrink before the monitor does.
    void FitPanels(){
        double room=Workspace.ActualWidth-16-16-360;
        double media=MediaToggle.IsChecked?mediaWidth:0,inspector=InspectorToggle.IsChecked?inspectorWidth:0;
        if(room<=0||media+inspector<=room){
            if(MediaToggle.IsChecked)MediaColumn.Width=new GridLength(mediaWidth);
            if(InspectorToggle.IsChecked)InspectorColumn.Width=new GridLength(inspectorWidth);
            return;
        }
        double scale=room/(media+inspector);
        if(MediaToggle.IsChecked)MediaColumn.Width=new GridLength(Math.Max(200,media*scale));
        if(InspectorToggle.IsChecked)InspectorColumn.Width=new GridLength(Math.Max(240,inspector*scale));
    }
    void PanelResized(object s,DragCompletedEventArgs e){
        if(MediaToggle.IsChecked&&MediaColumn.ActualWidth>0){
            mediaWidth=Math.Clamp(MediaColumn.ActualWidth,210,520);
            MediaColumn.Width=new GridLength(mediaWidth);
        }
        if(InspectorToggle.IsChecked&&InspectorColumn.ActualWidth>0){
            inspectorWidth=Math.Clamp(InspectorColumn.ActualWidth,250,540);
            InspectorColumn.Width=new GridLength(inspectorWidth);
        }
        if(TimelineRow.ActualHeight>0){
            timelineHeight=Math.Clamp(TimelineRow.ActualHeight,180,460);
            TimelineRow.Height=new GridLength(timelineHeight);
        }
        FitPanels();
        SaveUiPrefs();
    }
    void TogglePanels(object s,RoutedEventArgs e){
        if(MediaToggle.IsChecked!=(MediaColumn.ActualWidth>0)){
            if(MediaToggle.IsChecked)MediaColumn.Width=new GridLength(mediaWidth);
            else{mediaWidth=Math.Clamp(MediaColumn.ActualWidth,210,520);MediaColumn.Width=new GridLength(0);}
        }
        if(InspectorToggle.IsChecked!=(InspectorColumn.ActualWidth>0)){
            if(InspectorToggle.IsChecked)InspectorColumn.Width=new GridLength(inspectorWidth);
            else{inspectorWidth=Math.Clamp(InspectorColumn.ActualWidth,250,540);InspectorColumn.Width=new GridLength(0);}
        }
        MediaPanel.Visibility=MediaSplit.Visibility=MediaToggle.IsChecked?Visibility.Visible:Visibility.Collapsed;
        InspectorPanel.Visibility=InspectorSplit.Visibility=InspectorToggle.IsChecked?Visibility.Visible:Visibility.Collapsed;
        FitPanels();
        SaveUiPrefs();
    }
    void ToggleGuides(object s,RoutedEventArgs e){
        GuidesQuick.IsChecked=GuidesToggle.IsChecked;
        Guides.Visibility=GuidesToggle.IsChecked?Visibility.Visible:Visibility.Collapsed;
        DrawGuides();
    }
    void ToggleGuidesQuick(object s,RoutedEventArgs e){
        GuidesToggle.IsChecked=GuidesQuick.IsChecked==true;
        ToggleGuides(s,e);
    }
    void ToggleSnap(object s,RoutedEventArgs e){
        snapEnabled=SnapMenuToggle.IsChecked;
        SnapToggle.IsChecked=snapEnabled;
        Note(snapEnabled?"Timeline snapping enabled":"Timeline snapping disabled");
        SaveUiPrefs();
    }
    void ToggleSnapQuick(object s,RoutedEventArgs e){
        snapEnabled=SnapToggle.IsChecked==true;
        SnapMenuToggle.IsChecked=snapEnabled;
        Note(snapEnabled?"Timeline snapping enabled":"Timeline snapping disabled");
        SaveUiPrefs();
    }
    /// Action-safe (90%) and title-safe (80%) frames, rule-of-thirds lines and a centre mark, sized to the video frame.
    void DrawGuides(){
        Guides.Children.Clear();
        double w=Frame.Width,h=Frame.Height,t=Math.Max(1,h/360);
        var ink=new SolidColorBrush(Color.FromArgb(150,255,255,255));ink.Freeze();
        void Box(double inset,Brush brush,DoubleCollection? dash=null){
            var r=new System.Windows.Shapes.Rectangle{Width=w*(1-2*inset),Height=h*(1-2*inset),Stroke=brush,StrokeThickness=t,StrokeDashArray=dash};
            Canvas.SetLeft(r,w*inset);Canvas.SetTop(r,h*inset);Guides.Children.Add(r);
        }
        void Line(double x1,double y1,double x2,double y2)=>Guides.Children.Add(new System.Windows.Shapes.Line{X1=x1,Y1=y1,X2=x2,Y2=y2,Stroke=ink,StrokeThickness=t,StrokeDashArray=[4,4]});
        Box(.05,ink);Box(.10,(Brush)FindResource("Brand"),[6,4]);
        Line(w/3,0,w/3,h);Line(2*w/3,0,2*w/3,h);Line(0,h/3,w,h/3);Line(0,2*h/3,w,2*h/3);
        double c=h/30;
        Guides.Children.Add(new System.Windows.Shapes.Line{X1=w/2-c,Y1=h/2,X2=w/2+c,Y2=h/2,Stroke=ink,StrokeThickness=t});
        Guides.Children.Add(new System.Windows.Shapes.Line{X1=w/2,Y1=h/2-c,X2=w/2,Y2=h/2+c,Stroke=ink,StrokeThickness=t});
    }
    void PreviousClip(object s,RoutedEventArgs e){if(Current!=null&&Index>0)Track.SelectedIndex=Index-1;}
    void NextClip(object s,RoutedEventArgs e){if(Current!=null&&Index<model.Clips.Length-1)Track.SelectedIndex=Index+1;}
    double Offset(int i)=>model.Clips.Take(i).Sum(c=>c.Length);
    double TimelineTime=>preview!=null?Seek.Value:Index>=0?Offset(Index)+Seek.Value:0;
    double SnapTime(double t){
        if(!snapEnabled)return t;
        double tol=Math.Max(0.12,10.0/Zoom.Value);
        double best=t,bestDist=tol;
        double acc=0;
        for(int i=0;i<=model.Clips.Length;i++){
            double d=Math.Abs(acc-t);
            if(d<bestDist){bestDist=d;best=acc;}
            if(i<model.Clips.Length)acc+=model.Clips[i].Length;
        }
        if(bestDist==tol){
            double q=Math.Round(t*4)/4;
            if(Math.Abs(q-t)<Math.Min(0.06,tol*0.5))best=q;
        }
        return Math.Clamp(best,0,model.Duration);
    }
    void RulerClick(object s,MouseButtonEventArgs e){
        if(job!=null||model.Clips.Length==0)return;
        double t=SnapTime(Math.Clamp(e.GetPosition(Ruler).X/Zoom.Value,0,model.Duration));
        if(preview!=null){Seek.Value=t;return;}
        int i=0;
        while(i<model.Clips.Length-1&&t>=Offset(i+1))i++;
        if(i!=Index)Track.SelectedIndex=i;
        Seek.Value=Math.Clamp(t-Offset(i),0,Seek.Maximum);
    }
    void FitTimeline(object s,RoutedEventArgs e){
        if(model.Duration<=0)return;
        Zoom.Value=Math.Clamp((TimelineScroll.ViewportWidth-24)/model.Duration,Zoom.Minimum,Zoom.Maximum);
    }
    void UpdatePlayhead(){
        bool show=model.Clips.Length>0;
        Playhead.Visibility=PlayheadCap.Visibility=show?Visibility.Visible:Visibility.Collapsed;
        if(!show)return;
        double x=Math.Round(TimelineTime*Zoom.Value);
        Canvas.SetLeft(Playhead,x-1);Canvas.SetLeft(PlayheadCap,x);
        Playhead.Height=Lanes.ActualHeight;
    }
    string projectName="Untitled";
    void SaveNote(string text)=>SaveState.Text=text;
    void OpenAccount(object s,RoutedEventArgs e){
        if(job!=null){Status.Text="Account is available after the current job finishes.";return;}
        new AccountWindow(model,projectName){Owner=this}.ShowDialog();
    }
    IInputElement? previousFocus;
    void ShowShortcuts(object s,RoutedEventArgs e){
        if(job!=null){Status.Text="Shortcuts are available after the current job finishes.";return;}
        previousFocus=Keyboard.FocusedElement;
        ShortcutPanel.Visibility=Visibility.Visible;
        CloseShortcuts.Focus();
        Workspace.IsEnabled=false;
    }
    void HideShortcuts(object s,RoutedEventArgs e){
        Workspace.IsEnabled=true;
        ShortcutPanel.Visibility=Visibility.Collapsed;
        if(previousFocus?.Focus()!=true)ShortcutButton.Focus();
        previousFocus=null;
    }
    void Keys(object s,KeyEventArgs e){
        if(ShortcutPanel.Visibility==Visibility.Visible){
            if(e.Key is Key.Escape or Key.F1){HideShortcuts(s,e);e.Handled=true;}
            return;
        }
        if(e.Key==Key.F1){ShowShortcuts(s,e);e.Handled=true;return;}
        if(e.Key==Key.Escape){
            if(job!=null)job.Cancel();
            else if(HomeOverlay.Visibility==Visibility.Visible&&model.Bin.Length>0)HideHome(s,e);
            return;
        }
        if(Keyboard.FocusedElement is TextBox||job!=null||HomeOverlay.Visibility==Visibility.Visible)return;
        if(Keyboard.Modifiers==ModifierKeys.Control){
            switch(e.Key){
                case Key.L:OpenAudio(s,e);break;
                case Key.D:Browse(s,e);break;
                case Key.K:EditCredit(s,e);break;
                case Key.N:NewProject(s,e);break;
                case Key.I:Import(s,e);break; case Key.O:Open(s,e);break;case Key.S:Save(s,e);break;
                case Key.Z:Undo(s,e);break;case Key.Y:Redo(s,e);break;case Key.E:Export(s,e);break;
                case Key.T:Theme(s,e);break;
                default:return;
            }
        }else if(Keyboard.Modifiers==ModifierKeys.Alt){
            if(e.Key==Key.Left)Earlier(s,e);
            else if(e.Key==Key.Right)Later(s,e);
            else return;
        }else if(Keyboard.Modifiers==ModifierKeys.Shift){
            if(e.Key==Key.Z)FitTimeline(s,e);
            else if(e.Key==Key.Left)StepBy(-1.0);
            else if(e.Key==Key.Right)StepBy(1.0);
            else if(e.Key==Key.J)StepBy(-0.2);
            else if(e.Key==Key.L)StepBy(1.0);
            else return;
        }else if(Keyboard.Modifiers!=ModifierKeys.None)return;
        else if(e.Key==Key.Space)Toggle(s,e);
        else if(e.Key==Key.K)Pause();
        else if(e.Key==Key.J)StepBy(-1.0);
        else if(e.Key==Key.L){if(preview!=null&&!playing)StartPlayer();else StepBy(1.0);}
        else if(e.Key==Key.Left)StepBy(-0.1);
        else if(e.Key==Key.Right)StepBy(0.1);
        else if(e.Key==Key.Home)Seek.Value=0;
        else if(e.Key==Key.End)Seek.Value=Seek.Maximum;
        else if(e.Key==Key.I)MarkIn(s,e);
        else if(e.Key==Key.O)MarkOut(s,e);
        else if(e.Key==Key.N){SnapToggle.IsChecked=!snapEnabled;ToggleSnapQuick(s,e);}
        else if(e.Key==Key.OemOpenBrackets)Zoom.Value=Math.Clamp(Zoom.Value*0.8,Zoom.Minimum,Zoom.Maximum);
        else if(e.Key==Key.OemCloseBrackets)Zoom.Value=Math.Clamp(Zoom.Value*1.25,Zoom.Minimum,Zoom.Maximum);
        else if(e.Key==Key.S)Split(s,e);else if(e.Key==Key.Delete)Remove(s,e);
        else if(e.Key==Key.D)Duplicate(s,e);
        else if(e.Key==Key.P)PreviewEdit(s,e);
        else if(e.Key==Key.G){GuidesToggle.IsChecked=!GuidesToggle.IsChecked;ToggleGuides(s,e);}
        else if(e.Key==Key.PageUp)PreviousClip(s,e);else if(e.Key==Key.PageDown)NextClip(s,e);
        else return;
        e.Handled=true;
    }
}