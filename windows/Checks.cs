using System.Diagnostics;
using System.Security.Cryptography;
using System.Text.Json;

namespace NexCut;
static class Checks
{
    public static async Task Run(string root)
    {
        Local.Root=Path.Combine(root,"state");
        Directory.CreateDirectory(Local.Root);
        Engine.Tools=Path.Combine(AppContext.BaseDirectory,"tools");
        await Engine.Verify();
        string FileAt(string name)=>Path.Combine(root,name);
        void Log(string s)=>File.AppendAllText(FileAt("check.log"),s+Environment.NewLine);
        void Require(bool ok,string name){if(!ok)throw new Exception(name);Log("PASS "+name);}
        var token=CancellationToken.None;
        async Task Expect<T>(Func<Task> f,string name) where T:Exception {
            try{await f();}catch(T){Log("PASS "+name);return;}
            throw new Exception(name+" unexpectedly succeeded");
        }
        var sentinel=FileAt("ordinary.wav");
        File.WriteAllText(sentinel,"preserve");
        var ffmpeg=Path.Combine(Engine.Tools,"ffmpeg.exe");
        async Task AttemptWrite(string path){
            try{
                await MediaWorker.Run(ffmpeg,["-v","error","-nostdin","-protocol_whitelist","file","-i",FileAt("bed.wav"),"-t","0.1","-y",path],root,token,10,null,null);
            }catch(IOException e) when(e.Message.Contains("Permission denied")){return;}
            throw new Exception("Expected low-integrity write denial");
        }
        await AttemptWrite(sentinel);
        Require(File.ReadAllText(sentinel)=="preserve","worker denied ordinary file overwrite");
        await AttemptWrite(FileAt("unexpected.wav"));
        Require(!File.Exists(FileAt("unexpected.wav")),"worker denied ordinary file creation");
        var occupied=FileAt(".nexcut-existing.wav");
        File.WriteAllText(occupied,"keep");
        await Expect<IOException>(()=>MediaWorker.Run(ffmpeg,["-n",occupied],root,token,10,null,occupied),"exclusive staging");
        Require(File.ReadAllText(occupied)=="keep","existing stage preserved");
        File.Delete(occupied);
        using(var flood=new MemoryStream(new byte[150000]))
            Require(MediaWorker.Drain(flood,null).Length==65536&&flood.Position==flood.Length,"bounded diagnostic drain");
        var video=await Engine.Probe(FileAt("test.mp4"),token);
        var music=await Engine.Probe(FileAt("bed.wav"),token);
        var image=await Engine.Probe(FileAt("card.png"),token);
        var portrait=ExportSettings.Create(480,new(30000,1001),9,16,false,1);
        Require(portrait.Width==480&&portrait.Height==854&&portrait.MB(60)>23,"portrait and AAC estimate");
        Require(ExportSettings.Create(1440,new(120,1),16,9,false,2).Width==2560,"1440p120");
        await Expect<InvalidDataException>(()=>Task.FromResult(ExportSettings.Create(2160,new(120,1),16,9,false,1)),"4K120 blocked");
        var sample=new Project([video],[new Clip(video,0,1)]);
        Require((await Engine.Analyze(sample,token)).ProjectRate.Value==30,"source cadence");
        foreach(var spec in new[]{portrait,ExportSettings.Create(480,new(24000,1001),1,1,true,0),ExportSettings.Create(720,new(60000,1001),16,9,false,0)}){
            await Engine.Render(sample,FileAt("çalışma-"+spec.Rate.Num+".mp4"),spec.Size,false,4,new Progress<double>(),token,spec);
            Log($"PASS {spec.Width}x{spec.Height} {spec.Rate} {spec.Codec} decode");
        }
        var bench=await Engine.Benchmark(ExportSettings.Create(1080,new(30,1),16,9,false,1),true,token);
        Require(bench.Speed>0&&bench.Frames==60,"synthetic 1080p30 "+bench);
        var baseline=ExportSettings.Create(1080,new(30,1),16,9,false,1);
        BenchmarkCache.Store(baseline,true,bench);
        Require(BenchmarkCache.Read(portrait,true)==null,"cache rejects changed settings");
        Log("Device cache round trip: "+(BenchmarkCache.Read(baseline,true)==bench));
        BenchmarkCache.Reset();
        Require(BenchmarkCache.Read(baseline,true)==null,"reset");
        var variable=await Engine.Probe(FileAt("variable.mp4"),token);
        var mixed=new Project([video,variable],[new Clip(video,0,1),new Clip(variable,0,1)]);
        var analysis=await Engine.Analyze(mixed,token);
        Require(analysis.Variable&&analysis.ProjectRate.Value==30&&analysis.Peak>40,"mixed VFR analysis");
        foreach(var (size,rate) in new[]{(1440,120),(2160,60)}){
            var spec=ExportSettings.Create(size,new(rate,1),16,9,false,1);
            var actual=await Engine.Render(mixed,FileAt($"mixed-{size}.mp4"),size,true,4,new Progress<double>(),token,spec);
            Log($"PASS mixed {size}p{rate} {actual}");
        }
        var hash=SHA256.HashData(File.ReadAllBytes(video.Path));
        Log(video.Info+" "+music.Info+" "+image.Info);
        var p=new Project([video,music,image],[new Clip(video,1,11,Fade:.2)],music);
        p=p.Split(0,5);
        p.Clips[0]=p.Clips[0] with {Title="Cutvia • 50% 'test' : [local]"};
        p.Clips[1]=p.Clips[1] with {Turns=1,Crop=10,Mono=true,Dip=true};
        for(int rev=0;rev<10;rev++)Local.Save(p,Local.Recovery);
        Require(Local.Revisions().Count()==8,"bounded revisions");
        File.AppendAllText(Local.Revisions().Last()," ");
        await Expect<InvalidDataException>(()=>Local.Open(Local.Revisions().Last(),token),"reject corrupt revision");
        Local.Save(p,FileAt("saved.nexcut"));
        var reopened=await Local.Open(FileAt("saved.nexcut"),token);
        Require(reopened.Clips.SequenceEqual(p.Clips)&&reopened.Bed==music,"save, reopen, split and trim");
        Require((await Local.Open(Local.Recovery,token)).Duration==10,"recovery");
        var relinkDir=Directory.CreateDirectory(FileAt("relocated")).FullName;
        var movedBed=Path.Combine(relinkDir,"bed-moved.wav");
        File.Copy(music.Path,movedBed,true);
        var missingBed=music with{Path=Path.Combine(relinkDir,"absent-bed.wav")};
        var staleProj=p with{
            Bin=[video,missingBed,image],
            Bed=missingBed,
            Credits=[new Credit(missingBed.Path,"example.org","Artist","CC BY 4.0","Attribution kept")]
        };
        var staleJson=JsonSerializer.Serialize(staleProj);
        var relinkFile=FileAt("relink.nexcut");
        await File.WriteAllTextAsync(relinkFile,staleJson,token);
        await Expect<FileNotFoundException>(()=>Local.Open(relinkFile,token),"missing project source rejected without relink");
        var relinked=await Local.Open(relinkFile,token,(src,_)=>Task.FromResult<string?>(src.Path==missingBed.Path?movedBed:null));
        Require(relinked.Bed?.Path==movedBed&&relinked.Credits?.Single().Path==movedBed,"relink moved media and update credit path");
        foreach(var pubAddr in new[]{"93.184.216.34","2001:4860:4860::8888","2001:470::1","2606:4700:4700::1111"})
            Require(Transfer.Public(System.Net.IPAddress.Parse(pubAddr)),"allow public IP "+pubAddr);
        foreach(var privAddr in new[]{"127.0.0.1","10.0.0.1","192.168.1.1","169.254.169.254","::1","::ffff:127.0.0.1","fe80::1","fc00::1","fd12::1","64:ff9b::7f00:1","2002:7f00:1::1","2001:0::1","2001:2::1","2001:10::1","2001:20::1","2001:db8::1"})
            Require(!Transfer.Public(System.Net.IPAddress.Parse(privAddr)),"block special/private IP "+privAddr);
        Require(File.Exists(Engine.ResolveTitleFont()),"resolve lower-third system font");
        await Expect<IOException>(()=>Engine.Render(p,video.Path,720,false,4,new Progress<double>(),token),"protect input");
        await Expect<IOException>(()=>Task.Run(()=>Engine.Space(100,1000)),"low disk guard");
        await Expect<FileNotFoundException>(()=>Engine.Probe(FileAt("missing.mp4"),token),"missing");
        await File.WriteAllTextAsync(FileAt("bad.mp4"),"invalid");
        await Expect<IOException>(()=>Engine.Probe(FileAt("bad.mp4"),token),"corrupt");
        await Expect<InvalidDataException>(()=>Engine.Probe(FileAt("unsupported.mov"),token),"unsupported raw codec");
        await Expect<InvalidDataException>(()=>Task.Run(()=>Local.DirectoryFor("https://invalid.example/a")),"network path");
        using var cancel=new CancellationTokenSource(250);
        await Expect<OperationCanceledException>(()=>Engine.Render(reopened,FileAt("cancel.mp4"),1080,false,4,new Progress<double>(),cancel.Token),"cancel");
        Require(!File.Exists(FileAt("cancel.mp4"))&&!Directory.EnumerateFiles(root,".nexcut-*",SearchOption.AllDirectories).Any(),"cancel cleanup");
        Engine.SimulateUnavailableEncoder=true;
        try {
            var result=await Engine.Render(reopened,FileAt("fallback.mp4"),720,true,4,new Progress<double>(),token);
            Require(result=="libx264 (fallback)","failed hardware request retried with libx264");
        } finally {Engine.SimulateUnavailableEncoder=false;}
        foreach(var (name,height,hw,project) in new[]{
            ("cpu",720,false,reopened),("intel",720,true,reopened),("full",1080,true,reopened),
            ("proxy",360,false,p with {Clips=[new Clip(image,0,2),new Clip(music,0,2,Rate:2),new Clip(video,0,2,Rate:.5)]})}){
            var sw=Stopwatch.StartNew();
            var enc=await Engine.Render(project,FileAt(name+".mp4"),height,hw,4,new Progress<double>(),token);
            Log($"PASS {name} {enc} {sw.ElapsedMilliseconds}ms {new FileInfo(FileAt(name+".mp4")).Length} bytes");
        }
        var audioProject=new Project([music,video],[new Clip(music,0,6,Rate:1.5,Gain:0)],Layers:[
            new Layer(new Clip(music,0,2,Rate:2,Gain:1.5,Fade:.08,Sound:new Tone(12,3,-2,2)),.5),
            new Layer(new Clip(music,0,1,Gain:.5),2.5)],Room:.4);
        Local.Save(audioProject,FileAt("mix.nexcut"));
        var mix=await Local.Open(FileAt("mix.nexcut"),token);
        Require(mix.Tracks.SequenceEqual(audioProject.Tracks)&&mix.Room==.4,"layer settings round trip");
        foreach(var ext in new[]{"wav","mp3","mp4"}){
            var file=FileAt("mix."+ext);
            var codec=await Engine.Render(mix,file,ext=="mp4"?720:0,false,4,new Progress<double>(),token);
            Log("PASS mix export "+codec);
        }
        var finished=FileAt("mix.wav");
        var prior=SHA256.HashData(File.ReadAllBytes(finished));
        await AttemptWrite(finished);
        Require(prior.SequenceEqual(SHA256.HashData(File.ReadAllBytes(finished))),"finished export protected from worker writes");
        var peaks=Engine.Peaks(FileAt("mix.wav"),400,token);
        Require(peaks.Take(40).Max()<.002 && peaks.Skip(70).Take(50).Max()>.02 && peaks.Skip(260).Take(50).Max()>.02 && peaks.Max()<1,"waveform, offsets and level");
        await Engine.Render(reopened with{Bed=null},FileAt("extract.wav"),0,false,4,new Progress<double>(),token);
        Require(Engine.Peaks(FileAt("extract.wav"),1000,token).Max()>.01,"extract audio from trimmed video");
        var hot=new Clip(music,0,1,Gain:2);
        var loud=new Project([music],[hot],Layers:Enumerable.Repeat(new Layer(hot,0),8).ToArray());
        await Engine.Render(loud,FileAt("limited.wav"),0,false,4,new Progress<double>(),token);
        var limited=Engine.Peaks(FileAt("limited.wav"),100,token).Max();
        Require(limited is >.85 and <.95,"nine aligned hot channels limited to "+limited.ToString("0.000"));
        await Expect<IOException>(()=>Engine.Render(loud,music.Path,0,false,4,new Progress<double>(),token),"audio source overwrite rejected");
        await Expect<InvalidDataException>(()=>Engine.Render(new Project([image],[new Clip(image,0,1)]),FileAt("silent.wav"),0,false,4,new Progress<double>(),token),"image-only mix rejected");
        await Expect<InvalidDataException>(()=>Task.Run(()=>(mix with{Room=double.NaN}).Check()),"invalid audio control rejected");
        await MixChecks.Check(reopened,root,Require);
        var comic=mix with{Bin=[..mix.Bin,image],Clips=[new Clip(image,0,2,Art:1), new Clip(image,0,2,Art:2)]};
        await Engine.Render(comic,FileAt("comic.mp4"),720,false,4,new Progress<double>(),token);
        Log("PASS comic overlay render with layered audio");
        // Cutvia v2 Studio feature checks: looks, speed curve, chroma key, video fx, custom bezier motion, fade-out & beats
        var v2Clip=new Clip(video,0,2.5,Fade:0.25,FadeOut:0.35,Look:6,Motion:1,Easing:4,BezierX1:0.2,BezierY1:1.15,BezierX2:0.35,BezierY2:1.0,
            SpeedCurve:1,ChromaEnabled:true,ChromaColor:"#008080",ChromaSimilarity:0.25,ChromaBlend:0.1,VideoFx:1,TitleStyle:3,Title:"V2 FX");
        var v2Proj=new Project([video],[v2Clip],BeatMarkers:[0.5,1.0,1.5,2.0]);
        Local.Save(v2Proj,FileAt("v2.nexcut"));
        var v2Loaded=await Local.Open(FileAt("v2.nexcut"),token);
        Require(v2Loaded.Clips[0].SpeedCurve==1&&v2Loaded.Clips[0].ChromaEnabled&&v2Loaded.Clips[0].VideoFx==1&&
            v2Loaded.Clips[0].EffectiveFadeOut==0.35&&(v2Loaded.BeatMarkers?.Length??0)==4,"v2 project round trip");
        await Engine.Render(v2Loaded,FileAt("v2-fx.mp4"),360,false,4,new Progress<double>(),token);
        Require(new FileInfo(FileAt("v2-fx.mp4")).Length>4096,"v2 speed curve, chroma key, video fx, bezier & fade-out render");
        var beats=Engine.DetectBeats(Engine.Peaks(FileAt("extract.wav"),400,token),10.0);
        Require(beats.Length>=5,"v2 audio beat detector finds beats ("+beats.Length+")");
        Require(hash.SequenceEqual(SHA256.HashData(File.ReadAllBytes(video.Path))),"source hash");
    }
}
