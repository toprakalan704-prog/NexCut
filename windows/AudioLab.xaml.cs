using System.ComponentModel;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Threading;
using Microsoft.Win32;

namespace NexCut;

public partial class AudioLab:Window
{
    Project model;
    readonly Action<Project> apply;
    readonly int threads;
    readonly DispatcherTimer timer=new(){Interval=TimeSpan.FromMilliseconds(70)};
    CancellationTokenSource? job;
    string? preview;
    bool playing,closing,updating;
    int LayerIndex=>Channels.SelectedIndex-model.Clips.Length;
    Clip Selected=>LayerIndex>=0?model.Tracks[LayerIndex].Audio:model.Clips[Channels.SelectedIndex];
    public AudioLab(Studio owner,Project project,int index,int threadCount,Action<Project> changed){
        model=project;apply=changed;threads=threadCount;
        Resources.MergedDictionaries.Add(owner.Resources);
        InitializeComponent();
        Owner=owner;
        Sources.ItemsSource=model.Bin.Where(s=>s.Audio).ToArray();
        Sources.SelectedIndex=0;
        timer.Tick+=(_,_)=>ShowPosition();
        Scope.SizeChanged+=(_,_)=>ShowPosition();
        Populate(index);
        Status.Text="Use a layer for independently timed audio. Changes are autosaved on Apply.";
    }
    void Populate(int index){
        updating=true;
        Channels.Items.Clear();
        int number=1;
        foreach(var c in model.Clips)Channels.Items.Add(new TextBlock{Text=$"Clip {number++}   /   {c.Media.Name}",TextTrimming=TextTrimming.CharacterEllipsis});
        number=1;
        foreach(var l in model.Tracks)Channels.Items.Add(new TextBlock{Text=$"Layer {number++}   /   {l.Label}",TextTrimming=TextTrimming.CharacterEllipsis});
        Channels.SelectedIndex=Math.Clamp(index,0,Channels.Items.Count-1);
        Summary.Text=$"{model.Duration:0.00} s    /    {model.Tracks.Length} of 8 layers    /    Stereo · 48 kHz";
        updating=false;
        ReadSelection();
        Busy(false);
    }
    void SelectTrack(object sender,SelectionChangedEventArgs e){if(!updating&&Channels.SelectedIndex>=0)ReadSelection();}
    void ReadSelection(){
        var clip=Selected;
        var tone=clip.Sound??new Tone();
        string N(double n)=>n.ToString("0.######",CultureInfo.InvariantCulture);
        Nameplate.Text=clip.Media.Name+(clip.Media.Audio?"":"   ·   No audio stream");
        Start.Text=N(clip.In);Finish.Text=N(clip.Out);
        Offset.Text=N(LayerIndex<0?model.Clips.Take(Channels.SelectedIndex).Sum(c=>c.Length):model.Tracks[LayerIndex].Offset);
        Offset.IsEnabled=DeleteLayer.IsEnabled=LayerIndex>=0;
        Tempo.Text=N(clip.Rate);Volume.Text=N(clip.Gain*100);Fades.Text=N(clip.Fade);
        Pitch.Text=N(tone.Pitch);Bass.Text=N(tone.Bass);Middle.Text=N(tone.Mid);High.Text=N(tone.Treble);
        Room.Value=model.Room*100;
        foreach(var field in new[]{Start,Finish,Tempo,Volume,Fades,Pitch,Bass,Middle,High})field.IsEnabled=clip.Media.Audio;
        Solo.IsEnabled=clip.Media.Audio&&job==null;
    }
    void Update(Project next,int index){
        next.Check();
        apply(next);
        model=next;
        Forget();
        Populate(index);
        Status.Text=model.Tracks.Any(t=>t.Offset>=model.Duration)?"One or more layers start after the end and will be silent.":"Applied and autosaved. Use Undo in Studio to reverse this change.";
    }
    void Edit(Action change){
        if(job!=null)return;
        try{change();}catch(Exception ex){Status.Text=ex.Message;}
    }
    internal void AddLayer(object sender,RoutedEventArgs e)=>Edit(()=>{
        if(Sources.SelectedItem is not Source s)throw new InvalidDataException("Import a file with audio in Studio first.");
        var c=NexCut.Clip.From(s) with{Gain=.5,Out=Math.Min(s.Seconds,model.Duration)};
        Update(model with{Layers=[..model.Tracks,new Layer(c,0)]},Channels.Items.Count);
    });
    void RemoveLayer(object sender,RoutedEventArgs e)=>Edit(()=>{
        if(LayerIndex<0)return;
        Update(model with{Layers=model.Tracks.Where((_,i)=>i!=LayerIndex).ToArray()},Channels.SelectedIndex-1);
    });
    internal void Apply(object sender,RoutedEventArgs e)=>Edit(()=>{
        double Value(TextBox box)=>double.TryParse(box.Text.Replace(',','.'),NumberStyles.Float,CultureInfo.InvariantCulture,out var n)&&double.IsFinite(n)?n:
            throw new InvalidDataException($"Enter a number for {System.Windows.Automation.AutomationProperties.GetName(box)}.");
        var c=Selected;
        if(c.Media.Audio)c=c with{In=Value(Start),Out=Value(Finish),Rate=Value(Tempo),Gain=Value(Volume)/100,Fade=Value(Fades),
            Sound=new Tone(Value(Pitch),Value(Bass),Value(Middle),Value(High))};
        var changed=model with{Room=Room.Value/100,Clips=model.Clips.ToArray(),Layers=model.Tracks.ToArray()};
        if(LayerIndex<0)changed.Clips[Channels.SelectedIndex]=c;
        else changed.Tracks[LayerIndex]=new Layer(c,Value(Offset));
        Update(changed,Channels.SelectedIndex);
    });
    void Pause(){
        timer.Stop();playing=false;Monitor.Pause();Play.Content="▶ Play";
    }
    void Forget(){
        Pause();Monitor.Close();Monitor.Source=null;
        if(preview!=null)try{File.Delete(preview);}catch(IOException){}
        preview=null;Wave.Data=null;WaveHint.Visibility=Visibility.Visible;Play.IsEnabled=false;ShowPosition();
    }
    void ShowPosition(){
        double s=preview==null?0:Monitor.Position.TotalSeconds;
        Position.Text=$"{s:0.0} / {model.Duration:0.0} s";
        CursorLine.Margin=new Thickness(Math.Max(0,Math.Min(Scope.ActualWidth-2,s/model.Duration*Scope.ActualWidth)),0,0,0);
    }
    internal void Toggle(object sender,RoutedEventArgs e){
        if(preview==null||job!=null)return;
        if(playing)Pause();
        else {Monitor.Play();timer.Start();playing=true;Play.Content="Ⅱ Pause";}
    }
    void SeekWave(object sender,MouseButtonEventArgs e){
        if(preview==null||job!=null||Scope.ActualWidth<=0)return;
        Monitor.Position=TimeSpan.FromSeconds(model.Duration*Math.Clamp(e.GetPosition(Scope).X/Scope.ActualWidth,0,1));
        ShowPosition();
    }
    void Failed(object sender,ExceptionRoutedEventArgs e){Forget();Status.Text="Windows could not play the mix. Check media features.";}
    void Ended(object sender,RoutedEventArgs e){Pause();Monitor.Position=TimeSpan.Zero;ShowPosition();}
    void Draw(double[] peaks){
        var geometry=new StreamGeometry();
        using(var g=geometry.Open()){
            double Level(double v)=>Math.Max(.001,Math.Sqrt(v));
            g.BeginFigure(new Point(0,0),true,true);
            for(int i=0;i<peaks.Length;i++)g.LineTo(new Point(i,-Level(peaks[i])),false,false);
            for(int i=peaks.Length-1;i>=0;i--)g.LineTo(new Point(i,Level(peaks[i])),false,false);
        }
        geometry.Freeze();Wave.Data=geometry;WaveHint.Visibility=Visibility.Collapsed;
    }
    void Busy(bool busy){
        Controls.IsEnabled=Listen.IsEnabled=MixFile.IsEnabled=!busy;
        Solo.IsEnabled=!busy&&Selected.Media.Audio;
        Cancel.IsEnabled=busy;Play.IsEnabled=!busy&&preview!=null;
        Progress.Value=0;Progress.IsIndeterminate=busy;
    }
    internal async Task WriteAudio(Project p,string path,bool listen){
        if(job!=null)return;
        using var source=new CancellationTokenSource();
        job=source;Pause();Busy(true);
        Status.Text="Rendering local audio…";
        try{
            var codec=await Engine.Render(p,path,0,false,threads,new Progress<double>(x=>{
                if(job==source){Progress.IsIndeterminate=false;Progress.Value=x;}
            }),source.Token);
            if(listen){
                preview=path;
                var values=await Task.Run(()=>Engine.Peaks(path,1800,source.Token));
                source.Token.ThrowIfCancellationRequested();
                Draw(values);Monitor.Source=new Uri(path);Monitor.Pause();
                Status.Text="Mix ready. Press Play or click the waveform to seek.";
            }else Status.Text=$"Saved {codec}   /   {path}";
        }catch(OperationCanceledException){if(listen)Forget();Status.Text="Cancelled.";}
        catch(Exception ex){if(listen)Forget();Status.Text=ex.Message;}
        finally{job=null;Busy(false);if(closing)Close();}
    }
    async void Audition(object sender,RoutedEventArgs e){
        if(model.Duration>1200){Status.Text="Mix preview is limited to 20 minutes. Export the full mix instead.";return;}
        Forget();
        await WriteAudio(model,Path.Combine(Local.Root,$"proxy-{Guid.NewGuid():N}.wav"),true);
    }
    async Task Save(Project p,string name){
        var picker=new SaveFileDialog{FileName=name,Filter="WAV · 48 kHz PCM|*.wav|MP3 · 256 kbps|*.mp3",AddExtension=true,OverwritePrompt=false};
        if(picker.ShowDialog(this)!=true)return;
        var extension=picker.FilterIndex==1?".wav":".mp3";
        if(!picker.FileName.EndsWith(extension,StringComparison.OrdinalIgnoreCase)){
            Status.Text=$"Choose a filename ending in {extension} for the selected format.";
            return;
        }
        await WriteAudio(p,picker.FileName,false);
    }
    async void ExportMix(object s,RoutedEventArgs e)=>await Save(model,"NexCut Mix");
    async void Extract(object s,RoutedEventArgs e)=>await Save(new Project([Selected.Media],[Selected]),"NexCut Solo");
    void StopJob(object s,RoutedEventArgs e)=>job?.Cancel();
    void Done(object s,RoutedEventArgs e)=>Close();
    void OnKey(object s,KeyEventArgs e){
        if(e.Key==Key.Escape)job?.Cancel();
        if(e.Key==Key.Space && Keyboard.FocusedElement is not (TextBox or Button or ComboBox)){Toggle(s,e);e.Handled=true;}
    }
    void Leaving(object? s,CancelEventArgs e){
        if(job!=null){closing=true;e.Cancel=true;job.Cancel();return;}
        Forget();
    }
}
