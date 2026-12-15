using System.Text.Json;
using System.Diagnostics;
namespace NexCut;

readonly record struct Cadence(int Num,int Den)
{
    public double Value => (double)Num/Den;
    public override string ToString() => $"{Num}/{Den}";
    public static Cadence Parse(string? raw){
        if(raw?.Split('/') is [var n,var d] && int.TryParse(n,out var a) && int.TryParse(d,out var b)
           && a>0 && b>0 && (double)a/b is >=1 and <=1000)return new(a,b);
        throw new InvalidDataException("Choose a valid frame rate.");
    }
}

record TimelineMediaInfo(Cadence ProjectRate,double Peak,bool Variable,int Width,int Height);
record ExportSettings(int Size,Cadence Rate,int Width,int Height,bool Hevc,int Mbps)
{
    public const int Version=1;
    public string Codec=>Hevc?"hevc":"h264";
    public double MB(double seconds)=>(Mbps+.192)*seconds/8;
    public static int Cap(int size)=>size is 1080 or 1440?120:60;
    public static ExportSettings Create(int size,Cadence fps,int x,int y,bool hevc,int quality){
        var (low,high)=size switch {
            360=>(1,2),480=>(2,4),720=>(5,8),1080=>(10,35),1440=>(20,75),2160=>(40,100),
            _=>throw new InvalidDataException("Select a supported preset.")
        };
        if(x<=0||y<=0||quality is <0 or >2||fps.Num<=0||fps.Den<=0||fps.Value<1||fps.Value>Cap(size))
            throw new InvalidDataException($"Choose up to {Cap(size)} fps for {size}p.");
        double scale=(double)size/Math.Min(x,y);
        int Even(double n)=>checked((int)Math.Round(n/2)*2);
        if(scale*Math.Max(x,y)>4096)throw new InvalidDataException("Canvas exceeds 4096 pixels. Choose a smaller preset.");
        return new(size,fps,Even(x*scale),Even(y*scale),hevc,low+(high-low)*quality/2);
    }
}
record EncoderCandidate(string Name,bool Software);
record CapabilityResult(string Encoder,bool Supported,string? Failure);
record BenchmarkResult(string Encoder,DateTimeOffset Tested,double Seconds,int Frames,double Speed);

static partial class Engine
{
    public static async Task<TimelineMediaInfo> Analyze(Project p,CancellationToken token){
        var first=p.Clips.FirstOrDefault(c=>c.Media.Kind!="Audio");
        int w=first?.Media.Width??16,h=first?.Media.Height??9;
        if(first?.Turns%2==1)(w,h)=(h,w);
        Cadence? project=null;
        double peak=0;
        bool variable=false;
        foreach(var group in p.Clips.Where(c=>c.Media.Kind=="Video").GroupBy(c=>c.Media.Path)){
            var json=await Run("ffprobe",["-v","error",..Input(group.Key),"-select_streams","V:0",
                "-read_intervals","%+#120","-show_entries","stream=avg_frame_rate,r_frame_rate,color_transfer:packet=pts_time","-of","json",group.Key],Local.Root,token,15);
            using var doc=JsonDocument.Parse(json);
            var stream=doc.RootElement.GetProperty("streams")[0];
            if(stream.TryGetProperty("color_transfer",out var transfer)&&transfer.GetString() is "smpte2084" or "arib-std-b67")
                throw new InvalidDataException("HDR export is unavailable. Use a tone-mapped SDR source.");
            Cadence avg;
            try{avg=Cadence.Parse(stream.GetProperty("avg_frame_rate").GetString());}
            catch(InvalidDataException){avg=Cadence.Parse(stream.GetProperty("r_frame_rate").GetString());}
            var pts=doc.RootElement.GetProperty("packets").EnumerateArray().Where(t=>t.TryGetProperty("pts_time",out _))
                .Select(t=>double.Parse(t.GetProperty("pts_time").GetString()!,CultureInfo.InvariantCulture)).Order().ToArray();
            var steps=pts.Skip(1).Zip(pts,(b,a)=>b-a).Where(v=>v>0).Order().ToArray();
            if(steps.Length>=10 && steps[steps.Length*9/10]>steps[steps.Length/10]*1.08)variable=true;
            project??=avg;
            peak=Math.Max(peak,avg.Value*group.Max(c=>c.Rate));
        }
        return new(project??new(30,1),peak==0?30:peak,variable,w,h);
    }

    static string[] Options(string encoder,ExportSettings s){
        string rate=s.Mbps+"M";
        string[] tuning=encoder switch{
            "libx264"=>["-preset","veryfast"],
            "libx265"=>["-preset","veryfast","-x265-params","pools=2:frame-threads=2"],
            _=>[]
        };
        return [..tuning,"-b:v",rate,"-maxrate",rate,"-bufsize",s.Mbps*2+"M"];
    }

    static IEnumerable<EncoderCandidate> Discover(ExportSettings s,bool hardware){
        if(hardware)foreach(var suffix in new[]{"qsv","nvenc","amf","mf"})yield return new(s.Codec+"_"+suffix,false);
        yield return new(s.Hevc?"libx265":"libx264",true);
    }
    static async Task<CapabilityResult> Trial(ExportSettings s,EncoderCandidate encoder,CancellationToken ct){
        try{
            await Run("ffmpeg",["-nostdin","-v","error","-f","lavfi","-i",$"testsrc2=s={s.Width}x{s.Height}:r={s.Rate}",
                "-frames:v","4","-pix_fmt","yuv420p","-c:v",encoder.Name,..Options(encoder.Name,s),"-f","null","-"],Local.Root,ct,12);
            return new(encoder.Name,true,null);
        }catch(Exception e) when(e is IOException or TimeoutException){return new(encoder.Name,false,e.Message);}
    }
    static async Task<string> SelectEncoder(ExportSettings s,bool hardware,CancellationToken ct){
#if STUDIO_TESTS
        if(hardware&&SimulateUnavailableEncoder)return "h264_qsv";
#endif
        foreach(var candidate in Discover(s,hardware)){
            ct.ThrowIfCancellationRequested();
            var result=await Trial(s,candidate,ct);
            if(result.Supported)return result.Encoder;
        }
        throw new IOException("No tested encoder accepted this mode. Try H.264 or a smaller preset.");
    }
    static async Task VerifyVideo(string path,ExportSettings s,double seconds,int clips,CancellationToken ct){
        var json=await Run("ffprobe",["-v","error",..Input(path),"-show_entries",
            "stream=codec_name,width,height,profile,level,start_time,duration,avg_frame_rate,color_transfer","-of","json",path],Local.Root,ct,15);
        using var doc=JsonDocument.Parse(json);
        var streams=doc.RootElement.GetProperty("streams");
        var v=streams[0];var a=streams[1];
        double Number(JsonElement e,string key)=>double.Parse(e.GetProperty(key).GetString()!,CultureInfo.InvariantCulture);
        var tolerance=.08+clips/s.Rate.Value;
        if(v.GetProperty("codec_name").GetString()!=s.Codec||a.GetProperty("codec_name").GetString()!="aac"
            ||v.GetProperty("width").GetInt32()!=s.Width||v.GetProperty("height").GetInt32()!=s.Height
            ||v.GetProperty("level").GetInt32()<=0||!v.TryGetProperty("profile",out _)
            ||Math.Abs(Number(v,"start_time")-Number(a,"start_time"))>.08
            ||Math.Abs(Number(v,"duration")-seconds)>tolerance||Math.Abs(Number(a,"duration")-seconds)>.12
            ||Math.Abs(Cadence.Parse(v.GetProperty("avg_frame_rate").GetString()).Value-s.Rate.Value)>.01)
            throw new IOException("Output verification failed. Check frame rate, duration, size and codecs.");
        await Run("ffmpeg",["-v","error","-xerror",..Input(path),"-i",path,"-t","0.25","-f","null","-"],Local.Root,ct,15);
    }
    static readonly SemaphoreSlim BenchGate=new(1,1);
    public static async Task<BenchmarkResult> Benchmark(ExportSettings s,bool hardware,CancellationToken ct){
        if(!await BenchGate.WaitAsync(0,ct))throw new IOException("Another test is running.");
        var path=Path.Combine(Local.Root,$".nexcut-{Guid.NewGuid():N}.mp4");
        bool owns=false;
        try{
            Space(new DriveInfo(path[..3]).AvailableFreeSpace,50000000);
            var encoder=await SelectEncoder(s,hardware,ct);
            var timer=Stopwatch.StartNew();
            await Run("ffmpeg",["-nostdin","-v","error","-f","lavfi","-i",$"testsrc2=s={s.Width}x{s.Height}:r={s.Rate}:d=2",
                "-f","lavfi","-i","sine=d=2:r=48000","-vf","hue=s=0.8,format=yuv420p","-c:v",encoder,..Options(encoder,s),
                "-c:a","aac","-n",path],Local.Root,ct,60,null,()=>owns=true);
            timer.Stop();
            await VerifyVideo(path,s,2,1,ct);
            return new(encoder,DateTimeOffset.Now,timer.Elapsed.TotalSeconds,(int)Math.Ceiling(2*s.Rate.Value),2/timer.Elapsed.TotalSeconds);
        }finally{BenchGate.Release();if(owns)File.Delete(path);}
    }
}
