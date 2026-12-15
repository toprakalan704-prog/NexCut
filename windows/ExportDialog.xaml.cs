using System.Windows;
using System.Windows.Controls;

namespace NexCut;
partial class ExportDialog:Window
{
    readonly TimelineMediaInfo info;
    readonly double duration;
    readonly bool hardware;
    readonly CancellationToken parent;
    readonly int[] sizes=[1080,1440,2160,720,480];
    readonly Cadence[] rates;
    CancellationTokenSource? testing;
    internal ExportSettings Selection {get;private set;}=null!;
    internal ExportDialog(TimelineMediaInfo source,double seconds,bool hw,CancellationToken ct){
        InitializeComponent();
        info=source;duration=seconds;hardware=hw;parent=ct;
        SourceLabel.Text=$"Timeline   {seconds:0.##} s     ·     {source.ProjectRate.Value:0.###} fps{(source.Variable?" (variable)":"")}     ·     Peak source   {source.Peak:0.###} fps";
        rates=[source.ProjectRate,new(24000,1001),new(24,1),new(25,1),new(30000,1001),new(30,1),new(50,1),new(60000,1001),new(60,1),new(120,1)];
        Preset.ItemsSource=new[]{"1080p   ·   Full HD","1440p   ·   QHD","2160p   ·   4K UHD","720p   ·   Smaller file","480p   ·   Smaller file"};
        Rate.ItemsSource=rates.Select((r,i)=>i==0?"Match timeline":$"{r.Value:0.###} fps").ToArray();
        Aspect.ItemsSource=new[]{"Match first visual","16 : 9","9 : 16","1 : 1"};
        Codec.ItemsSource=new[]{"H.264 / AVC","H.265 / HEVC"};
        Quality.ItemsSource=new[]{"Compact","Balanced","High"};
        ComboBox[] controls=[Preset,Rate,Aspect,Codec,Quality];
        foreach(var c in controls)c.SelectedIndex=c==Quality?1:0;
        foreach(var c in controls)c.SelectionChanged+=(_,_)=>Update();
        Closed+=(_,_)=>testing?.Cancel();
        Update();
    }
    void Update(){
        try{
            var (x,y)=Aspect.SelectedIndex switch{1=>(16,9),2=>(9,16),3=>(1,1),_=>(info.Width,info.Height)};
            var fps=rates[Rate.SelectedIndex];
            var s=Selection=ExportSettings.Create(sizes[Preset.SelectedIndex],fps,x,y,Codec.SelectedIndex==1,Quality.SelectedIndex);
            Dimensions.Text=$"{s.Width} × {s.Height}";
            Estimate.Text=$"{fps.Value:0.###} fps   ·   {s.Mbps} Mbps\n≈ {s.MB(duration):0.0} MB   ·   {s.MB(60):0} MB/min";
            Warning.Text=fps.Value>Math.Min(info.Peak,info.ProjectRate.Value)+.001?"Above source or timeline cadence. Repeated frames add no new motion.":info.Variable?"Variable input timing will be converted to a constant frame rate.":"";
            Result.Text=hardware?"Automatic encoder · CPU fallback at the same settings.":"Software encoder · local only";
            if(BenchmarkCache.Read(s,hardware) is {} last)ShowTest(last);
            Save.IsEnabled=Test.IsEnabled=true;
        }catch(InvalidDataException e){
            Warning.Text=e.Message;Save.IsEnabled=Test.IsEnabled=false;
            Estimate.Text=Dimensions.Text=Result.Text="";
        }
    }
    void ShowTest(BenchmarkResult b){
        Result.Text=$"{b.Encoder}   ·   {b.Tested:MMM d HH:mm}\n{b.Speed:0.00}× realtime   ·   {(b.Speed<.5?"Slow":"Supported")}\nEstimated time ≈ {duration/b.Speed:0} s";
    }
    void Reset(object sender,RoutedEventArgs args){
        try{BenchmarkCache.Reset();Update();}
        catch(Exception){Result.Text="Could not clear the local test.";}
    }
    async void Optimize(object sender,RoutedEventArgs args){
        if(testing!=null){testing.Cancel();return;}
        if(BenchmarkCache.Constrained()){Result.Text="Low battery or memory. Retry when resources are available.";return;}
        try{BenchmarkCache.Reset();}catch(IOException){}
        ResetTest.IsEnabled=false;
        using var cancel=CancellationTokenSource.CreateLinkedTokenSource(parent);
        testing=cancel;
        Choices.IsEnabled=Save.IsEnabled=false;
        Test.Content="Stop test";
        Result.Text="Testing two seconds of synthetic video…";
        try{
            var b=await Engine.Benchmark(Selection,hardware,cancel.Token);
            ShowTest(b);
            BenchmarkCache.Store(Selection,hardware,b);
            Save.IsEnabled=true;
        }catch(OperationCanceledException){Update();}
        catch(Exception){Result.Text="Test failed. Try another preset or codec and retest.";}
        finally{ResetTest.IsEnabled=Choices.IsEnabled=true;Test.Content="Test device";testing=null;}
    }
    void Accept(object sender,RoutedEventArgs args)=>DialogResult=true;
}
