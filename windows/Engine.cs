using System.Diagnostics;
using System.Text.Json;
using System.Text;
using System.Security.Cryptography;

namespace NexCut;

static partial class Engine
{
#if STUDIO_TESTS
    internal static bool SimulateUnavailableEncoder;
#endif
    public static string Tools=Path.Combine(AppContext.BaseDirectory,"tools");
    public static async Task Verify()
    {
        foreach(var (name,hash) in new[]{
            ("ffmpeg","ED8F66CB877087A96F5BBB40A2944F0E764F2AD8870D5CB647360D912E62BC07"),
            ("ffprobe","DF0199F606FAA88E9AD192732A7C3987ACFB647663534C297772E17730611A08")}) {
            using var file=File.OpenRead(Path.Combine(Tools,name+".exe"));
            if(Convert.ToHexString(await SHA256.HashDataAsync(file))!=hash)
                throw new IOException("Media tool integrity check failed. Rebuild NexCut.");
        }
    }
    static string N(double n)=>n.ToString("0.######",CultureInfo.InvariantCulture);
    static async Task<string> Run(string name,List<string> args,string cwd,CancellationToken ct,int seconds,
        Action<string>? progress=null,Action? onCreated=null)
    {
        var output=args.Count>1&&args[^2]=="-n"?args[^1]:null;
        return await MediaWorker.Run(Path.Combine(Tools,name+".exe"),args,cwd,ct,seconds,progress,output,onCreated);
    }
    static string[] Input(string path)=>["-protocol_whitelist","file","-f",Local.Media(path)];
    public static async Task<Source> Probe(string path,CancellationToken ct)
    {
        var json=await Run("ffprobe",["-v","error","-max_alloc","268435456",..Input(path),
            "-show_entries","stream=codec_type,codec_name,width,height:stream_disposition=attached_pic:format=duration","-of","json",path],Local.Root,ct,15);
        using var doc=JsonDocument.Parse(json);
        int w=0,h=0;
        string video="",sound="";
        foreach(var stream in doc.RootElement.GetProperty("streams").EnumerateArray()){
            var type=stream.GetProperty("codec_type").GetString();
            if(!stream.TryGetProperty("codec_name",out var codec)) continue;
            if(type=="video" && video=="" && stream.GetProperty("disposition").GetProperty("attached_pic").GetInt32()==0){
                video=codec.GetString()!;
                w=stream.GetProperty("width").GetInt32();
                h=stream.GetProperty("height").GetInt32();
            }
            if(type=="audio" && sound=="")sound=codec.GetString()!;
        }
        var still=Local.Media(path).EndsWith("_pipe");
        if(video is not ("" or "h264" or "hevc" or "av1" or "vp9" or "mpeg4" or "png" or "mjpeg")
           || (video!="" && (w<16||h<16||w>8192||h>8192||(long)w*h>34000000))
           || (sound!="" && sound is not ("aac" or "mp3" or "flac" or "alac" or "opus") && !sound.StartsWith("pcm_"))
           || video=="" && (still||sound==""))
            throw new InvalidDataException("Unsupported codec or dimensions. Try H.264/AAC MP4, PNG or PCM WAV.");
        double duration=3600;
        if(!still && (!doc.RootElement.GetProperty("format").TryGetProperty("duration",out var d) ||
            !double.TryParse(d.GetString(),CultureInfo.InvariantCulture,out duration) || !(duration>=.1 && duration<=86400)))
            throw new InvalidDataException("Invalid duration. Use a local file between 0.1 seconds and 24 hours.");
        return new Source(path,still?"Still":video==""?"Audio":"Video",duration,w,h,sound!="",string.Join(" / ",new[]{video,sound}.Where(x=>x!="")));
    }

    static string? cachedHwEncoder;
    static bool hwProbed;
    static readonly SemaphoreSlim hwGate=new(1,1);
    internal static string ResolveTitleFont()
    {
        var dirs=new[]{
            Environment.GetFolderPath(Environment.SpecialFolder.Fonts),
            Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),"Microsoft","Windows","Fonts")
        };
        foreach(var file in new[]{"segoeuib.ttf","segoeui.ttf","arialbd.ttf","arial.ttf","calibri.ttf"})
            foreach(var dir in dirs.Where(d=>!string.IsNullOrEmpty(d))){
                var candidate=Path.Combine(dir,file);
                if(File.Exists(candidate))return candidate;
            }
        throw new IOException("No supported Windows UI font (Segoe UI or Arial) found for lower-third titles.");
    }
    static string[] EncoderOptions(string codec,int height)
    {
        var q=height==1080?"21":"23";
        return codec switch{
            "libx264"=>["-preset","veryfast","-crf",height==360?"26":"19"],
            "h264_qsv"=>["-global_quality",q],
            "h264_nvenc"=>["-preset","p4","-cq",q],
            "h264_amf"=>["-rc","cqp","-qp_i",q,"-qp_p",q],
            _=>["-b:v",height==1080?"8M":"5M"]
        };
    }
    static async Task<string?> SelectHardwareEncoder(CancellationToken ct)
    {
#if STUDIO_TESTS
        if(SimulateUnavailableEncoder)return "h264_qsv";
#endif
        if(hwProbed)return cachedHwEncoder;
        await hwGate.WaitAsync(ct);
        try{
            if(hwProbed)return cachedHwEncoder;
            Directory.CreateDirectory(Local.Root);
            foreach(var candidate in new[]{"h264_qsv","h264_nvenc","h264_amf"}){
                try{
                    await Run("ffmpeg",["-nostdin","-v","error","-f","lavfi","-i","color=black:s=256x256:r=30:d=0.05",
                        "-frames:v","1","-pix_fmt","yuv420p","-c:v",candidate,..EncoderOptions(candidate,720),"-f","null","-"],Local.Root,ct,10);
                    cachedHwEncoder=candidate;
                    break;
                }catch(Exception) when(!ct.IsCancellationRequested){}
            }
            hwProbed=true;
            return cachedHwEncoder;
        }finally{hwGate.Release();}
    }
    public static void Space(long free,long estimate)
    {
        if(free<estimate+64L*1024*1024) throw new IOException("Insufficient disk space. Choose another drive or shorten the edit.");
    }
    public static async Task<string> Render(Project p,string target,int height,bool hardware,int threads,
        IProgress<double> progress,CancellationToken token)
    {
        p.Check();
        bool audioOnly=height==0;
        if(p.Clips.Length==0||height is not (0 or 360 or 720 or 1080)||threads is <1 or >8) throw new InvalidDataException("Invalid render settings.");
        var folder=Local.DirectoryFor(target);
        var ext=Path.GetExtension(target).ToLowerInvariant();
        if((audioOnly?ext is not (".wav" or ".mp3"):ext!=".mp4")||File.Exists(target))
            throw new IOException("Choose a new filename of the selected type. Existing files are protected.");
        if(audioOnly && !p.Clips.Any(c=>c.Media.Audio) && p.Bed==null && !p.Tracks.Any(t=>t.Offset<p.Duration))
            throw new InvalidDataException("Add audio before exporting a mix.");
        Space(new DriveInfo(target[..3]).AvailableFreeSpace,(long)(p.Duration*(audioOnly?(ext==".mp3"?42000:192000):height==360?300000:1800000)));
        var id=Guid.NewGuid().ToString("N");
        // Keep incomplete renders inside our own recovery boundary whenever a rename is possible.
        bool sameDrive=string.Equals(Path.GetPathRoot(folder),Path.GetPathRoot(Local.Root),StringComparison.OrdinalIgnoreCase);
        string temp=Path.Combine(sameDrive?Local.Root:folder,".nexcut-"+id+ext);
        var work=Path.Combine(Local.Root,"job-"+id);
        bool ownsStage=false;
        void DiscardStage(){
            if(!ownsStage)return;
            File.Delete(temp);
            ownsStage=false;
        }
        Directory.CreateDirectory(work);
        try {
            List<string> args=["-nostdin","-v","error","-xerror","-max_alloc","268435456","-progress","pipe:1","-filter_complex_threads",threads.ToString()];
            var filters=new List<string>();
            int width=height*16/9;
            for(int i=0;i<p.Clips.Length;i++) {
                var c=p.Clips[i];
                var s=c.Media;
                args.AddRange(Input(s.Path));
                if(s.Kind=="Still")args.AddRange(["-loop","1","-framerate","30"]);
                else args.AddRange(["-ss",N(c.In)]);
                args.AddRange(["-t",N(c.Out-c.In),"-threads","2","-i",s.Path]);
                string len=N(c.Length);
                filters.Add(AudioChain(c,i)+$"[a{i}]");
                if(audioOnly)continue;
                var v=s.Kind=="Audio"?$"color=c=0x182735:s={width}x{height}:r=30:d={len}":$"[{i}:V:0]setpts=(PTS-STARTPTS)/{N(c.Rate)}";
                if(c.Crop>0) v+=$",crop=trunc(iw*{N(1-c.Crop/100d)}/2)*2:trunc(ih*{N(1-c.Crop/100d)}/2)*2";
                for(int t=0;t<c.Turns;t++)v+=",transpose=clock";
                v+=$",scale={width}:{height}:force_original_aspect_ratio=decrease:force_divisible_by=2,pad={width}:{height}:(ow-iw)/2:(oh-ih)/2,setsar=1,fps=30,format=yuv420p,tpad=stop_mode=clone:stop_duration=1,trim=duration={len},setpts=PTS-STARTPTS";
                if(c.Mono)v+=",hue=s=0";
                if(c.Art!=0){
                    filters.Add(v+$"[canvas{i}]");
                    string timing=c.Art==2?":enable='lt(t,0.3)'":"";
                    v=$"[canvas{i}][ink{i}]overlay=eof_action=repeat{timing}";
                }
                if(c.Title.Length>0){
                    var font=Path.Combine(work,"title.ttf");
                    if(!File.Exists(font))File.Copy(ResolveTitleFont(),font);
                    await File.WriteAllTextAsync(Path.Combine(work,$"t{i}.txt"),c.Title,token);
                    v+=$",drawtext=fontfile=title.ttf:textfile=t{i}.txt:expansion=none:fontcolor=white:fontsize={height/18}:box=1:boxcolor=black@0.68:boxborderw={height/65}:x=(w-tw)/2:y=h*0.8-th/2";
                }
                if(c.Dip){
                    var fade=Math.Min(.35,c.Length/2);
                    v+=$",fade=in:d={N(fade)},fade=out:st={N(c.Length-fade)}:d={N(fade)}";
                }
                filters.Add(v+$"[v{i}]");
            }
            int count=p.Clips.Length;
            if(!audioOnly)filters.Add(string.Concat(Enumerable.Range(0,count).Select(i=>$"[v{i}]"))+$"concat=n={count}:v=1:a=0[outv]");
            int next=count;
            if(!audioOnly){
                foreach(int art in p.Clips.Select(c=>c.Art).Where(a=>a!=0).Distinct()){
                    var image=Comic.Build(art,width,height,work);
                    args.AddRange(["-protocol_whitelist","file","-f","png_pipe","-threads","1","-i",image]);
                    var ids=Enumerable.Range(0,count).Where(i=>p.Clips[i].Art==art).ToArray();
                    filters.Insert(0,$"[{next++}:v]split={ids.Length}"+string.Concat(ids.Select(i=>$"[ink{i}]")));
                }
            }
            MixAudio(p,work,args,filters,next);
            await File.WriteAllTextAsync(Path.Combine(work,"graph.txt"),string.Join(";",filters),token);
            args.AddRange(["-/filter_complex","graph.txt","-map_metadata","-1"]);
            if(audioOnly){
                string codec=ext==".wav"?"pcm_s16le":"libmp3lame";
                args.AddRange(["-map","[outa]","-ar","48000","-ac","2","-c:a",codec]);
                if(ext==".mp3")args.AddRange(["-b:a","256k"]);
                await Run("ffmpeg",[..args,"-n",temp],work,token,(int)(120+p.Duration*8),line=>{
                    if(line.StartsWith("out_time_us=")&&long.TryParse(line[12..],out var us))
                        progress.Report(Math.Clamp(us/1e6/p.Duration,0,.999));
                },()=>ownsStage=true);
                var result=await Probe(temp,token);
                if(result.Kind!="Audio"||result.Codec!=(ext==".mp3"?"mp3":codec)||Math.Abs(result.Seconds-p.Duration)>.1)
                    throw new IOException("Audio codec or duration verification failed.");
                token.ThrowIfCancellationRequested();
                File.Move(temp,target);
                ownsStage=false;
                progress.Report(1);
                return codec;
            }
            args.AddRange(["-map","[outv]","-map","[outa]","-r","30","-pix_fmt","yuv420p"]);
            async Task Encode(string codec){
#if STUDIO_TESTS
                if(codec!="libx264" && SimulateUnavailableEncoder) codec="unavailable_encoder_for_test";
#endif
                string[] opts=EncoderOptions(codec,height);
                await Run("ffmpeg",[..args,"-c:v",codec,..opts,"-threads",threads.ToString(),"-c:a","aac","-b:a","192k","-movflags","+faststart","-n",temp],
                    work,token,(int)(120+p.Duration*8),line=>{
                        if(line.StartsWith("out_time_us=")&&long.TryParse(line[12..],out var us))
                            progress.Report(Math.Clamp(us/1e6/p.Duration,0,.999));
                    },()=>ownsStage=true);
            }
            async Task EncodeAndVerify(string codec){
                await Encode(codec);
                var output=await Probe(temp,token);
                if(output.Width!=width||output.Height!=height||output.Codec!="h264 / aac"||Math.Abs(output.Seconds-p.Duration)>.15+count/30d)
                    throw new IOException("Output failed duration, size or codec verification.");
            }
            string? probedHw=hardware?await SelectHardwareEncoder(token):null;
            var encoder=hardware?(probedHw??"libx264 (fallback)"):"libx264";
            try {await EncodeAndVerify(probedHw??"libx264");}
            catch(Exception failure) when(hardware && probedHw!=null && failure is IOException or InvalidDataException or TimeoutException){
                token.ThrowIfCancellationRequested();
                DiscardStage();
                Space(new DriveInfo(target[..3]).AvailableFreeSpace,(long)(p.Duration*(height==360?300000:1800000)));
                progress.Report(0);
                await EncodeAndVerify("libx264");
                encoder="libx264 (fallback)";
            }
            token.ThrowIfCancellationRequested();
            File.Move(temp,target);
            ownsStage=false;
            progress.Report(1);
            return encoder;
        } finally {
            DiscardStage();
            foreach(var file in Directory.EnumerateFiles(work))File.Delete(file);
            Directory.Delete(work);
        }
    }
}
