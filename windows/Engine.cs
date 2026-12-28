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
                throw new IOException("Media tool integrity check failed. Reinstall Cutvia Studio.");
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
    public static void Space(long free,long estimate)
    {
        if(free<estimate+64L*1024*1024) throw new IOException("Insufficient disk space. Choose another drive or shorten the edit.");
    }
    public static async Task<string> Render(Project p,string target,int height,bool hardware,int threads,
        IProgress<double> progress,CancellationToken token,ExportSettings? requested=null)
    {
        p.Check();
        var settings=requested??ExportSettings.Create(height==0?360:height,new(30,1),16,9,false,1);
        var fps=settings.Rate.ToString();
        bool audioOnly=height==0;
        if(p.Clips.Length==0||height is not (0 or 360 or 480 or 720 or 1080 or 1440 or 2160)||threads is <1 or >8) throw new InvalidDataException("Invalid render settings.");
        var folder=Local.DirectoryFor(target);
        var ext=Path.GetExtension(target).ToLowerInvariant();
        if((audioOnly?ext is not (".wav" or ".mp3"):ext!=".mp4")||File.Exists(target))
            throw new IOException("Choose a new filename of the selected type. Existing files are protected.");
        if(audioOnly && !p.Clips.Any(c=>c.Media.Audio) && p.Bed==null && !p.Tracks.Any(t=>t.Offset<p.Duration))
            throw new InvalidDataException("Add audio before exporting a mix.");
        Space(new DriveInfo(target[..3]).AvailableFreeSpace,(long)(p.Duration*(audioOnly?(ext==".mp3"?42000:192000):settings.MB(1)*1200000)));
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
            int width=settings.Width; height=settings.Height;
            for(int i=0;i<p.Clips.Length;i++) {
                var c=p.Clips[i];
                var s=c.Media;
                args.AddRange(Input(s.Path));
                // A still is decoded once and held by tpad below. Looping the file never ends for phone photos
                // with a second image or a video inside (HDR gain map, motion photo).
                if(s.Kind=="Still")args.AddRange(["-framerate",fps,"-t","0.001"]);
                else args.AddRange(["-ss",N(c.In),"-t",N(c.Out-c.In)]);
                args.AddRange(["-threads","2","-i",s.Path]);
                string len=N(c.Length);
                if(c.SpeedCurve>0&&s.Kind!="Audio"){
                    var segs=SpeedRamp.Segments(c.SpeedCurve);
                    double srcSlice=(c.Out-c.In)/segs.Length;
                    var aSegs=new List<string>();
                    var vSegs=new List<string>();
                    for(int k=0;k<segs.Length;k++){
                        double t0=k*srcSlice,t1=(k+1)*srcSlice,spd=segs[k];
                        string at=spd<0.5?$"atempo=0.5,atempo={N(spd/0.5)}":spd>2.0?$"atempo=2.0,atempo={N(spd/2.0)}":$"atempo={N(spd)}";
                        if(s.Audio)filters.Add($"[{i}:a:0]atrim=start={N(t0)}:end={N(t1)},asetpts=PTS-STARTPTS,aresample=48000,{at}[ra{i}_{k}]");
                        else filters.Add($"anullsrc=r=48000:cl=stereo,atrim=duration={N(srcSlice/spd)}[ra{i}_{k}]");
                        aSegs.Add($"[ra{i}_{k}]");
                        if(!audioOnly){
                            filters.Add($"[{i}:V:0]trim=start={N(t0)}:end={N(t1)},setpts=(PTS-STARTPTS)/{N(spd)}[rv{i}_{k}]");
                            vSegs.Add($"[rv{i}_{k}]");
                        }
                    }
                    string aOut=$"{string.Concat(aSegs)}concat=n={segs.Length}:v=0:a=1,aformat=sample_fmts=fltp:channel_layouts=stereo,volume={N(c.Gain)},apad,atrim=duration={len},asetpts=N/SR/TB";
                    if(c.Fade>0)aOut+=$",afade=in:d={N(c.Fade)}";
                    if(c.EffectiveFadeOut>0)aOut+=$",afade=out:st={N(Math.Max(0,c.Length-c.EffectiveFadeOut))}:d={N(c.EffectiveFadeOut)}";
                    filters.Add(aOut+$"[a{i}]");
                    if(audioOnly)continue;
                    filters.Add($"{string.Concat(vSegs)}concat=n={segs.Length}:v=1:a=0[vsrc{i}]");
                }else{
                    filters.Add(AudioChain(c,i)+$"[a{i}]");
                    if(audioOnly)continue;
                }
                var v=s.Kind=="Audio"?$"color=c=0x182735:s={width}x{height}:r={fps}:d={len}"
                    :c.SpeedCurve>0?$"[vsrc{i}]null":$"[{i}:V:0]setpts=(PTS-STARTPTS)/{N(c.Rate)}";
                if(c.Crop>0) v+=$",crop=trunc(iw*{N(1-c.Crop/100d)}/2)*2:trunc(ih*{N(1-c.Crop/100d)}/2)*2";
                for(int t=0;t<c.Turns;t++)v+=",transpose=clock";
                string color="";
                if(!Grade.Neutral(c)&&s.Kind!="Audio"){
                    // Before the padding, so black bars stay black.
                    await File.WriteAllTextAsync(Path.Combine(work,$"look{i}.cube"),Grade.Cube(c),token);
                    color=$",format=gbrp,lut3d=file=look{i}.cube:interp=tetrahedral";
                }
                v+=$",scale={width}:{height}:force_original_aspect_ratio=decrease:force_divisible_by=2{color},pad={width}:{height}:(ow-iw)/2:(oh-ih)/2,setsar=1,fps={fps},format=yuv420p,tpad=stop_mode=clone:{(s.Kind=="Still"?"stop=-1":"stop_duration=1")},trim=duration={len},setpts=PTS-STARTPTS";
                if(c.Motion!=0&&s.Kind!="Audio"){
                    double frames=Math.Max(1,c.Length*settings.Rate.Value);
                    string pNorm=$"min(1\\,max(0\\,(in-1)/{N(frames)}))";
                    string ease=c.Easing switch{
                        1=>$"pow({pNorm}\\,2)",
                        2=>$"(1-pow(1-{pNorm}\\,2))",
                        3=>$"(3*pow({pNorm}\\,2)-2*pow({pNorm}\\,3))",
                        4=>$"clip(3*pow(1-{pNorm}\\,2)*{pNorm}*{N(c.BezierY1)}+3*(1-{pNorm})*pow({pNorm}\\,2)*{N(c.BezierY2)}+pow({pNorm}\\,3)\\,-0.4\\,1.4)",
                        _=>pNorm
                    };
                    string zp=c.Motion switch{
                        1=>$"z='1+0.18*{ease}':x='iw/2-(iw/zoom/2)':y='ih/2-(ih/zoom/2)'",
                        2=>$"z='1.18-0.18*{ease}':x='iw/2-(iw/zoom/2)':y='ih/2-(ih/zoom/2)'",
                        3=>$"z='1.15':x='(iw-iw/zoom)*(1-{ease})':y='ih/2-(ih/zoom/2)'",
                        _=>$"z='1.15':x='(iw-iw/zoom)*{ease}':y='ih/2-(ih/zoom/2)'"
                    };
                    v+=$",zoompan={zp}:d=1:s={width}x{height}:fps={fps},setsar=1,format=yuv420p";
                }
                if(c.ChromaEnabled&&s.Kind!="Audio"){
                    string rawHex=c.ChromaColor.StartsWith("#")?"0x"+c.ChromaColor[1..]:c.ChromaColor;
                    string keyHex=System.Text.RegularExpressions.Regex.IsMatch(rawHex,"^0x[0-9A-Fa-f]{6}$")?rawHex:"0x00B140";
                    string despillType=keyHex.Equals("0x0047BB",StringComparison.OrdinalIgnoreCase)?"blue":"green";
                    v+=$",format=rgba,colorkey={keyHex}:{N(c.ChromaSimilarity)}:{N(Math.Max(0.01,c.ChromaBlend))},despill=type={despillType},format=yuv420p";
                }
                if(c.VideoFx!=0&&s.Kind!="Audio"){
                    v+=c.VideoFx switch{
                        1=>",rgbashift=rh=6:bh=-6",
                        2=>",gblur=sigma=1.4,eq=brightness=0.05:saturation=1.12",
                        3=>",vignette=angle=PI/3.2",
                        4=>",noise=alls=14:allf=t+u",
                        _=>",drawgrid=w=0:h=4:t=1:c=black@0.28"
                    };
                }
                if(c.Blend!=0&&s.Kind!="Audio"){
                    v+=c.Blend switch{
                        1=>",curves=all='0/0 0.5/0.62 1/1'",
                        2=>",curves=all='0/0 0.5/0.38 1/1'",
                        3=>",curves=all='0/0 0.25/0.18 0.75/0.82 1/1'",
                        4=>",curves=all='0/0.06 0.5/0.68 1/1'",
                        _=>",curves=all='0/0 0.5/0.30 1/0.92'"
                    };
                }
                if(c.Mask==1&&s.Kind!="Audio")
                    v+=",drawbox=x=0:y=0:w=iw:h=ih*0.08:color=black@1:t=fill,drawbox=x=0:y=ih*0.92:w=iw:h=ih*0.08:color=black@1:t=fill";
                else if(c.Mask==2&&s.Kind!="Audio")
                    v+=",vignette=angle=PI/3.5";
                else if(c.Mask==3&&s.Kind!="Audio")
                    v+=",format=rgba,geq=r='r(X,Y)':g='g(X,Y)':b='b(X,Y)':a='if(lte(hypot((X-W/2)/(W*0.36),(Y-H/2)/(H*0.36)),1),255,0)',format=yuv420p";
                else if(c.Mask==4&&s.Kind!="Audio")
                    v+=",drawbox=x=0:y=0:w=iw:h=ih*0.24:color=black@1:t=fill,drawbox=x=0:y=ih*0.76:w=iw:h=ih*0.24:color=black@1:t=fill";
                if(c.Opacity<0.999&&s.Kind!="Audio"){
                    string op=N(c.Opacity);
                    v+=$",lutrgb=r='val*{op}':g='val*{op}':b='val*{op}',format=yuv420p";
                }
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
                    string yExpr=c.TitleAnim==2?"h*0.8-th/2+if(lt(t\\,0.6)\\,(1-t/0.6)*(h*0.06)\\,0)":"h*0.8-th/2";
                    string alphaExpr=c.TitleAnim switch{
                        1 or 2=>":alpha='if(lt(t\\,0.6)\\,t/0.6\\,1)'",
                        3=>":alpha='if(lt(t\\,0.45)\\,t/0.45\\,1)'",
                        _=>""
                    };
                    string titleCol=c.TitleColor is "white" or "#FF5E4D" or "#2DD4BF" or "#FBBF24" or "#38BDF8"?c.TitleColor:"white";
                    string styleArgs=c.TitleStyle switch{
                        1=>$":fontcolor={titleCol}:fontsize={height/14}:borderw=4:bordercolor=black@0.9",
                        2=>$":fontcolor=black:fontsize={height/18}:box=1:boxcolor={titleCol}@0.95:boxborderw={height/55}",
                        3=>$":fontcolor={titleCol}:fontsize={height/22}:shadowcolor=black@0.75:shadowx=2:shadowy=2",
                        4=>$":fontcolor=white:fontsize={height/17}:box=1:boxcolor=0x090A0E@0.82:boxborderw={height/55}",
                        _=>$":fontcolor={titleCol}:fontsize={height/18}:box=1:boxcolor=black@0.68:boxborderw={height/65}"
                    };
                    v+=$",drawtext=fontfile=title.ttf:textfile=t{i}.txt:expansion=none{styleArgs}:x=(w-tw)/2:y='{yExpr}'{alphaExpr}";
                }
                if(c.TransitionIn>0&&i>0){
                    var trFade=Math.Min(0.45,c.Length/2);
                    v+=c.TransitionIn switch{
                        1=>$",fade=in:d={N(trFade*0.75)}",
                        2=>$",fade=in:d={N(trFade)}:color=black",
                        3=>$",fade=in:d={N(Math.Min(0.28,c.Length/2))}:color=white",
                        _=>$",fade=in:d={N(Math.Min(0.65,c.Length/2))}"
                    };
                }
                // If the next clip requests Dip to Black, dip out the tail of this clip too so the cut is seamless.
                if(i+1<p.Clips.Length&&p.Clips[i+1].TransitionIn==2){
                    var tail=Math.Min(0.35,c.Length/2);
                    v+=$",fade=out:st={N(Math.Max(0,c.Length-tail))}:d={N(tail)}:color=black";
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
            args.AddRange(["-map","[outv]","-map","[outa]","-r",fps,"-pix_fmt","yuv420p"]);
            async Task Encode(string codec){
#if STUDIO_TESTS
                if(codec!="libx264" && SimulateUnavailableEncoder) codec="unavailable_encoder_for_test";
#endif
                string[] opts=Options(codec,settings);
                await Run("ffmpeg",[..args,"-c:v",codec,..opts,"-threads",threads.ToString(),"-c:a","aac","-b:a","192k","-movflags","+faststart","-n",temp],
                    work,token,(int)(120+p.Duration*8),line=>{
                        if(line.StartsWith("out_time_us=")&&long.TryParse(line[12..],out var us))
                            progress.Report(Math.Clamp(us/1e6/p.Duration,0,.999));
                    },()=>ownsStage=true);
            }
            async Task EncodeAndVerify(string codec){
                await Encode(codec);
                await VerifyVideo(temp,settings,p.Duration,count,token);
            }
            var software=settings.Hevc?"libx265":"libx264";
            var encoder=await SelectEncoder(settings,hardware,token);
            try {await EncodeAndVerify(encoder);}
            catch(Exception failure) when(encoder!=software && failure is IOException or InvalidDataException or TimeoutException){
                token.ThrowIfCancellationRequested();
                DiscardStage();
                try{BenchmarkCache.Reset();}catch(IOException){}
                Space(new DriveInfo(target[..3]).AvailableFreeSpace,(long)(p.Duration*settings.MB(1)*1200000));
                progress.Report(0);
                encoder=await SelectEncoder(settings,false,token);
                await EncodeAndVerify(encoder);
            }
            if(hardware&&encoder==software)encoder+=" (fallback)";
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
