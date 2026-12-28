using System.Windows;
using System.Windows.Controls;
using System.Windows.Media;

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
    bool syncingQuick;
    internal ExportSettings Selection {get;private set;}=null!;
    internal ExportDialog(TimelineMediaInfo source,double seconds,bool hw,CancellationToken ct,int canvasAspect=0){
        InitializeComponent();
        info=source;duration=seconds;hardware=hw;parent=ct;
        SourceLabel.Text=$"Timeline {TimeSpan.FromSeconds(seconds):m\\:ss\\.ff} · Project {source.ProjectRate.Value:0.###} fps{(source.Variable?" (VFR)":"")} · Peak source {source.Peak:0.###} fps";
        rates=[source.ProjectRate,new(24000,1001),new(24,1),new(25,1),new(30000,1001),new(30,1),new(50,1),new(60000,1001),new(60,1),new(120,1)];
        Preset.ItemsSource=new[]{"1080p · Full HD","1440p · QHD (2K)","2160p · 4K UHD","720p · Smaller file","480p · Smaller file"};
        Rate.ItemsSource=rates.Select((r,i)=>i==0?"Match timeline":$"{r.Value:0.###} fps").ToArray();
        Aspect.ItemsSource=new[]{"Match first visual","16 : 9","9 : 16","1 : 1","4 : 5"};
        Codec.ItemsSource=new[]{"H.264 / AVC","H.265 / HEVC"};
        Quality.ItemsSource=new[]{"Compact","Balanced","High"};
        ComboBox[] controls=[Preset,Rate,Aspect,Codec,Quality];
        foreach(var c in controls)c.SelectedIndex=c==Quality?1:0;
        if(canvasAspect is >=1 and <=3)Aspect.SelectedIndex=canvasAspect+1;
        foreach(var c in controls)c.SelectionChanged+=(_,_)=>{if(!syncingQuick)Update();};
        Closed+=(_,_)=>testing?.Cancel();
        Update();
    }
    static string FreeSpaceText()
    {
        try{
            var videos=Environment.GetFolderPath(Environment.SpecialFolder.MyVideos);
            var root=Path.GetPathRoot(string.IsNullOrEmpty(videos)?Local.Root:videos)??"C:\\";
            double gb=new DriveInfo(root).AvailableFreeSpace/1073741824.0;
            return $"{gb:0.#} GB ({root.TrimEnd('\\')})";
        }catch{return "Local disk";}
    }
    void ApplyQuickPreset(int presetIndex,int targetFps,bool preferHevc)
    {
        syncingQuick=true;
        try{
            Preset.SelectedIndex=presetIndex;
            int rateIdx=Array.FindIndex(rates,1,r=>Math.Abs(r.Value-targetFps)<0.1);
            if(rateIdx>=0)Rate.SelectedIndex=rateIdx;
            if(preferHevc)Codec.SelectedIndex=1;
        }finally{syncingQuick=false;}
        Update();
    }
    void PickQuick1080(object sender,RoutedEventArgs e)=>ApplyQuickPreset(0,60,false);
    void PickQuick2K120(object sender,RoutedEventArgs e)=>ApplyQuickPreset(1,120,false);
    void PickQuick4K60(object sender,RoutedEventArgs e)=>ApplyQuickPreset(2,60,true);
    void HighlightPresetCards(ExportSettings s)
    {
        var activeBorder=(Brush)FindResource("Brand");
        var normalBorder=(Brush)FindResource("Line");
        var activeBg=(Brush)FindResource("BrandSoft");
        var normalBg=(Brush)FindResource("Field");
        void StyleCard(Button card,bool active){
            card.BorderBrush=active?activeBorder:normalBorder;
            card.BorderThickness=new Thickness(active?2:1);
            card.Background=active?activeBg:normalBg;
        }
        StyleCard(Quick1080,s.Size==1080&&Math.Abs(s.Rate.Value-60)<0.5);
        StyleCard(Quick2K120,s.Size==1440&&Math.Abs(s.Rate.Value-120)<0.5);
        StyleCard(Quick4K60,s.Size==2160&&Math.Abs(s.Rate.Value-60)<0.5);
    }
    void Update(){
        try{
            var (x,y)=Aspect.SelectedIndex switch{1=>(16,9),2=>(9,16),3=>(1,1),4=>(4,5),_=>(info.Width,info.Height)};
            var fps=rates[Rate.SelectedIndex];
            var s=Selection=ExportSettings.Create(sizes[Preset.SelectedIndex],fps,x,y,Codec.SelectedIndex==1,Quality.SelectedIndex);
            HighlightPresetCards(s);
            Dimensions.Text=$"{s.Width} × {s.Height}";
            CodecBadge.Text=$"MP4 · {(s.Hevc?"H.265 / HEVC":"H.264 / AVC")} · AAC";
            SummaryDuration.Text=TimeSpan.FromSeconds(duration).ToString(duration>=3600?@"h\:mm\:ss":@"m\:ss\.ff");
            SummaryFps.Text=$"{fps.Value:0.###} fps";
            SummarySize.Text=$"≈ {s.MB(duration):0.0} MB";
            var free=FreeSpaceText();
            FreeSpaceLabel.Text=free;
            Estimate.Text=$"{s.Mbps} Mbps target · ≈ {s.MB(60):0} MB/min";
            FooterSummary.Text=$"Estimated {s.MB(duration):0.0} MB · Free space {free}";
            EncoderNote.Text=s.Size switch{
                1440 when fps.Value>60=>hardware
                    ?"2K@120 uses Intel QSV, NVIDIA NVENC, AMD AMF, or Windows MF when available, falling back to multi-threaded CPU encoding if unsupported. Expect higher render load than 1080p60."
                    :"Software CPU mode selected for 2K@120. Encoding at 120 fps runs locally without GPU acceleration and will take longer.",
                2160=>hardware
                    ?"4K UHD is capped at 60 fps (4K@120 is blocked to protect encoder compatibility and disk throughput). Probes GPU hardware first, with automatic CPU fallback."
                    :"4K@60 in software CPU mode encodes locally at full UHD clarity (4K@120 is disabled). Use Test device to check realtime speed.",
                _=>hardware
                    ?"Hardware-aware mode probes QSV, NVENC, AMF, and Windows MF on a 4-frame trial before export, falling back to libx264/libx265 CPU encoding if unavailable."
                    :"Software CPU encoder (libx264/libx265) active. Deterministic local output with zero GPU driver dependency."
            };
            Warning.Text=fps.Value>Math.Min(info.Peak,info.ProjectRate.Value)+.001
                ?"Selected frame rate exceeds source or timeline cadence; repeated frames add no new motion."
                :info.Variable?"Variable input timing will be normalized to a constant frame rate.":"";
            Result.Text=hardware?"Ready · Hardware probe with automatic CPU fallback.":"Ready · Software CPU encoder (local only).";
            if(BenchmarkCache.Read(s,hardware) is {} last)ShowTest(last);
            Save.IsEnabled=Test.IsEnabled=true;
        }catch(InvalidDataException e){
            Warning.Text=e.Message;Save.IsEnabled=Test.IsEnabled=false;
            Estimate.Text=Dimensions.Text=Result.Text=SummarySize.Text="";
        }
    }
    void ShowTest(BenchmarkResult b){
        Result.Text=$"{b.Encoder} · {b.Tested:MMM d HH:mm} · {b.Speed:0.00}× realtime ({(b.Speed<.5?"Slow":"Supported")}) · Est. ≈ {duration/b.Speed:0} s";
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