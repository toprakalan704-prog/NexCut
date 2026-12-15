using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Threading;
using Microsoft.Win32;
using System.ComponentModel;
using System.Diagnostics;

namespace NexCut;
public partial class Studio:Window
{
    Project model=Project.Empty;
    readonly List<Project> history=[], future=[];
    readonly DispatcherTimer timer=new(){Interval=TimeSpan.FromMilliseconds(125)};
    CancellationTokenSource? job;
    bool refreshing,playing,updating,light,closing,dirty,loadingClip;
    int rotation;
    string? preview;
    int Index=>Track.SelectedIndex;
    Clip? Current=>Index>=0&&Index<model.Clips.Length?model.Clips[Index]:null;
    static string Num(double d)=>d.ToString("0.###",CultureInfo.InvariantCulture);
    static string Time(double d)=>TimeSpan.FromSeconds(d).ToString(@"hh\:mm\:ss\.ff");
    public Studio()
    {
        InitializeComponent();
        timer.Tick+=(_,_)=>{
            if(!playing)return;
            Position(Player.Position.TotalSeconds);
        };
        Zoom.ValueChanged+=(_,_)=>ResizeTrack();
        Mix.ValueChanged+=(_,_)=>{if(!refreshing&&model.Bed!=null&&job==null)Commit(model with{Mix=Mix.Value/100},Index);};
        Refresh(-1);
        Note(File.Exists(Local.Recovery)?"A local autosave is available. Select Recover before starting another edit.":"Local workspace   /   Ctrl+I to import");
    }
    void Note(string text)=>Status.Text=text;
    void Error(Exception e){
        Note(e.Message);
        if(!closing)MessageBox.Show(this,e.Message,"NexCut Studio",MessageBoxButton.OK,MessageBoxImage.Warning);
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
        if(reader is {HasExited:false})reader.CloseMainWindow();
        ResetPlayer();
    }
    void Position(double seconds){
        updating=true;Seek.Value=seconds;updating=false;
        Clock.Text=Time(Seek.Value)+"  /  "+Time(Seek.Maximum);
    }
    void Pause(){timer.Stop();playing=false;Player.Pause();Play.Content="▶  Play";}
    void ResetPlayer(){
        Pause();Player.Close();Player.Source=null;
        if(preview!=null){try{File.Delete(preview);}catch(IOException){}preview=null;}
        Welcome.Visibility=Visibility.Visible;
        Viewer.Text="Monitor";
        Seek.Maximum=Current?.Length??0;
        Position(0);
        Hint.Text=Current?.Media.Name??"Start with a clip";
        More.Text=Current==null?"Import media or open a saved project":"Press Play to render a preview of the timeline";
        Play.IsEnabled=Current!=null;
    }
    void StartPlayer(){Player.Play();timer.Start();playing=true;Play.Content="Ⅱ  Pause";}
    double startAfterRender;
    void Opened(object sender,RoutedEventArgs e){
        if(preview==null)return;
        Welcome.Visibility=Visibility.Collapsed;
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
    async void PreviewEdit(object s,RoutedEventArgs e){
        if(job!=null||Current==null)return;
        double pos=preview==null?model.Clips.Take(Index).Sum(c=>c.Length)+Seek.Value:Seek.Value;
        ResetPlayer();
        await Work("Rendering timeline preview…",async ct=>{
            var path=Path.Combine(Local.Root,"proxy-"+Guid.NewGuid().ToString("N")+".mp4");
            if(model.Duration>1200)throw new IOException("Preview is limited to 20 minutes. Shorten the timeline or export directly.");
            await Render(path,360,false,ct);
            preview=path;startAfterRender=pos<model.Duration?pos:0;
            Viewer.Text="Timeline   /   360p preview";
            Player.Source=new Uri(path);Player.Play();
        });
    }
    async Task Render(string path,int height,bool hw,CancellationToken ct,ExportSettings? settings=null){
        var sw=Stopwatch.StartNew();
        var enc=await Engine.Render(model,path,height,hw,(int)Threads.Value,new Progress<double>(x=>{
            if(job?.Token!=ct)return;
            Progress.IsIndeterminate=false;Progress.Value=x;Note($"Rendering {height}p   /   {x:P0}");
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
            var dialog=new SaveFileDialog{Filter="MP4 video|*.mp4",FileName="NexCut.mp4",OverwritePrompt=false};
            if(dialog.ShowDialog(this)==true)
                await Render(dialog.FileName,settings.Size,Accel.IsChecked==true,ct,settings);
        });
    }
    void Refresh(int index){
        refreshing=true;
        int bin=Bin.SelectedIndex;
        Bin.ItemsSource=model.Bin;
        Bin.SelectedIndex=Math.Clamp(bin,0,Math.Max(0,model.Bin.Length-1));
        DropHint.Visibility=model.Bin.Length==0?Visibility.Visible:Visibility.Collapsed;
        Track.Items.Clear();
        double time=0;
        foreach(var c in model.Clips){
            var block=new StackPanel();
            block.Children.Add(new TextBlock{Text=c.Media.Name,TextTrimming=TextTrimming.CharacterEllipsis,FontWeight=FontWeights.SemiBold});
            block.Children.Add(new TextBlock{Text=$"{Time(time)[3..]}  ·  {Num(c.Length)}s",FontSize=12,Margin=new Thickness(0,4,0,0)});
            block.Children.Add(new Border{Background=c.Media.Kind switch{"Audio"=>Brushes.CornflowerBlue,"Still"=>Brushes.Orchid,_=>Brushes.MediumAquamarine},Height=4,Margin=new Thickness(0,5,0,0)});
            Track.Items.Add(new ListBoxItem{Content=block,ToolTip=c.Media.Name+"   "+Time(time)});
            time+=c.Length;
        }
        ResizeTrack();
        Track.SelectedIndex=Math.Min(index,model.Clips.Length-1);
        EmptyTrack.Visibility=model.Clips.Length==0?Visibility.Visible:Visibility.Collapsed;
        Total.Text="Timeline   "+Time(time);
        Bed.Text=model.Bed==null?"No soundtrack":$"♫  {model.Bed.Name}   /   {model.Mix:P0}";
        if(model.Tracks.Length>0)Bed.Text+=$"    ·    Audio Lab: {model.Tracks.Length} layers";
        Mix.Value=model.Mix*100;
        Mix.IsEnabled=RemoveBed.IsEnabled=model.Bed!=null;
        UndoButton.IsEnabled=history.Count>0;RedoButton.IsEnabled=future.Count>0;
        Recovery.IsEnabled=File.Exists(Local.Recovery)||Local.Revisions().Any();Cancel.IsEnabled=job!=null;
        ResetPlayer();
        refreshing=false;LoadClip();
    }
    void ResizeTrack(){
        for(int i=0;i<Track.Items.Count;i++)
            ((ListBoxItem)Track.Items[i]).Width=Math.Clamp(80+model.Clips[i].Length*Zoom.Value,148,4000);
    }
    internal bool HasUnappliedInspectorChanges(){
        if(Current is not Clip c)return false;
        return StartAt.Text!=Num(c.In)||EndAt.Text!=Num(c.Out)||Rate.Text!=Num(c.Rate)||
               Gain.Text!=Num(c.Gain*100)||Fade.Text!=Num(c.Fade)||Crop.Text!=c.Crop.ToString()||
               Caption.Text!=c.Title||(Mono.IsChecked==true)!=c.Mono||(Dip.IsChecked==true)!=c.Dip||
               Art.SelectedIndex!=c.Art||rotation!=c.Turns;
    }
    internal void UpdateInspectorState(){
        if(loadingClip||ApplyButton==null)return;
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
            if(preview==null){
                Seek.Maximum=Current?.Length??0;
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
                Art.SelectedIndex=0;Mono.IsChecked=Dip.IsChecked=false;return;
            }
            Track.ScrollIntoView(Track.SelectedItem);
            StartAt.Text=Num(c.In);EndAt.Text=Num(c.Out);Rate.Text=Num(c.Rate);
            Gain.Text=Num(c.Gain*100);Fade.Text=Num(c.Fade);Crop.Text=c.Crop.ToString();
            Caption.Text=c.Title;Mono.IsChecked=c.Mono;Dip.IsChecked=c.Dip;
            Art.SelectedIndex=c.Art;rotation=c.Turns;Rotate.Content=$"↻ {rotation*90}°";
        }finally{
            loadingClip=false;
            UpdateInspectorState();
        }
    }
    bool CanReplace()=>!dirty||MessageBox.Show(this,"Replace the current edit? Save a project copy first if you want to keep it.","NexCut Studio",MessageBoxButton.YesNo)==MessageBoxResult.Yes;
    void Commit(Project next,int index){
        next.Check();
        if(model==Project.Empty && File.Exists(Local.Recovery) && !dirty &&
           MessageBox.Show(this,"Replace the existing recovery draft with this edit? Choose No to recover it first.","NexCut Studio",MessageBoxButton.YesNo)!=MessageBoxResult.Yes)return;
        Local.Save(next,Local.Recovery);
        history.Add(model);if(history.Count>60)history.RemoveAt(0);future.Clear();
        model=next;dirty=true;Refresh(index);Note("Autosaved   /   Apply inspector changes before preview or export");
    }
    void Travel(List<Project> from,List<Project> to){
        if(from.Count==0)return;
        Local.Save(from[^1],Local.Recovery);
        to.Add(model);model=from[^1];from.RemoveAt(from.Count-1);
        dirty=true;Refresh(Math.Max(0,Index));Note("Autosaved");
    }
    void Undo(object s,RoutedEventArgs e)=>Try(()=>Travel(history,future));
    void Redo(object s,RoutedEventArgs e)=>Try(()=>Travel(future,history));
    void Turn(object s,RoutedEventArgs e){rotation=(rotation+1)%4;Rotate.Content=$"↻ {rotation*90}°";UpdateInspectorState();}
    void Apply(object s,RoutedEventArgs e)=>Try(()=>{
        if(Current is not Clip c)return;
        double Read(TextBox box)=>double.TryParse(box.Text.Replace(',','.'),NumberStyles.Float,CultureInfo.InvariantCulture,out var d)&&double.IsFinite(d)?d:throw new InvalidDataException("Enter a number for "+System.Windows.Automation.AutomationProperties.GetName(box));
        var clips=model.Clips.ToArray();
        clips[Index]=c with{In=Read(StartAt),Out=Read(EndAt),Fade=Read(Fade),Gain=Read(Gain)/100,
            Crop=int.Parse(Crop.Text),Turns=rotation,Rate=Read(Rate),Title=Caption.Text,Mono=Mono.IsChecked==true,Dip=Dip.IsChecked==true,Art=Art.SelectedIndex};
        Commit(model with{Clips=clips},Index);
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
        var dialog=new SaveFileDialog{Filter="NexCut project|*.nexcut",FileName="Untitled.nexcut"};
        if(dialog.ShowDialog(this)!=true)return;
        Local.Save(model,dialog.FileName);dirty=false;Note("Saved   /   "+dialog.FileName);
    });
    void NewProject(object s,RoutedEventArgs e)=>Try(()=>{
        if(!CanReplace())return;
        history.Clear();future.Clear();model=Project.Empty;dirty=false;Refresh(-1);Note("New project");
    });
    async Task OpenFile(string path){
        if(job!=null||!CanReplace())return;
        await Work("Verifying project sources…",async ct=>{
            var next=await Local.Open(path,ct,(missing,_)=>Dispatcher.InvokeAsync(()=>{
                if(closing||!IsActive)return (string?)null;
                if(MessageBox.Show(this,$"Missing source file: {missing.Name}\n\nLocate the moved media file to relink this project?","Relink Media · NexCut Studio",MessageBoxButton.YesNo,MessageBoxImage.Question)!=MessageBoxResult.Yes)
                    return null;
                var ext=Path.GetExtension(missing.Path);
                var locate=new OpenFileDialog{Title=$"Locate {missing.Name}",FileName=missing.Name,Filter=$"Matching media (*{ext})|*{ext}|All supported media|*.mp4;*.mov;*.m4a;*.wav;*.flac;*.mp3;*.jpg;*.jpeg;*.png"};
                return locate.ShowDialog(this)==true?locate.FileName:null;
            }).Task);
            model=next;history.Clear();future.Clear();dirty=path==Local.Recovery||Local.Revisions().Contains(path);Refresh(0);Note("Opened   /   "+path);
        });
    }
    void Recover(object s,RoutedEventArgs e)=>Try(()=>{
        var menu=new ContextMenu{PlacementTarget=Recovery};
        foreach(var path in Local.Revisions().Prepend(Local.Recovery).Where(File.Exists)){
            var entry=new MenuItem{Header=(path==Local.Recovery?"Current autosave":"Revision")+"   ·   "+File.GetLastWriteTime(path).ToString("MMM d, HH:mm:ss.fff")};
            entry.Click+=async (_,_)=>await OpenFile(path);
            menu.Items.Add(entry);
        }
        menu.IsOpen=true;
    });
    async void Open(object s,RoutedEventArgs e){
        if(job!=null)return;
        var dialog=new OpenFileDialog{Filter="NexCut project|*.nexcut"};
        if(dialog.ShowDialog(this)==true)await OpenFile(dialog.FileName);
    }
    void Theme(object s,RoutedEventArgs e){
        light=!light;
        foreach(var (key,a,b) in new[]{("Ground","#0D1015","#E3E9ED"),("Panel","#171C24","#FFFFFF"),("Field","#242C38","#EAF1F5"),("Ink","#F1F5FA","#16202A"),("Muted","#A4B3C6","#435567")})
            Resources[key]=new SolidColorBrush((Color)ColorConverter.ConvertFromString(light?b:a));
    }
    void OpenAccount(object s,RoutedEventArgs e){
        if(job!=null){Status.Text="Account is available after the current job finishes.";return;}
        new AccountWindow{Owner=this}.ShowDialog();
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
        if(e.Key==Key.Escape){job?.Cancel();return;}
        if(Keyboard.FocusedElement is TextBox||job!=null)return;
        if(Keyboard.Modifiers==ModifierKeys.Control){
            switch(e.Key){
                case Key.L:OpenAudio(s,e);break;
                case Key.D:Browse(s,e);break;
                case Key.K:EditCredit(s,e);break;
                case Key.I:Import(s,e);break; case Key.O:Open(s,e);break;case Key.S:Save(s,e);break;
                case Key.Z:Undo(s,e);break;case Key.Y:Redo(s,e);break;case Key.E:Export(s,e);break;default:return;
            }
        }else if(Keyboard.Modifiers==ModifierKeys.Alt){
            if(e.Key==Key.Left)Earlier(s,e);
            else if(e.Key==Key.Right)Later(s,e);
            else return;
        }else if(e.Key==Key.Space)Toggle(s,e);
        else if(e.Key==Key.S)Split(s,e);else if(e.Key==Key.Delete)Remove(s,e);else return;
        e.Handled=true;
    }
}
