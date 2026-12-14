namespace NexCut;

static partial class Engine
{
    static string AudioChain(Clip c,int input)
    {
        var fx=c.Sound??new Tone();
        var s=c.Media.Audio?$"[{input}:a:0]asetpts=PTS-STARTPTS,aresample=48000":"anullsrc=r=48000:cl=stereo";
        if(c.Media.Audio) {
            s+=fx.Pitch==0?$",atempo={N(c.Rate)}":$",rubberband=tempo={N(c.Rate)}:pitch={N(Math.Pow(2,fx.Pitch/12))}";
            if(fx.Bass!=0)s+=$",bass=f=120:g={N(fx.Bass)}";
            if(fx.Mid!=0)s+=$",equalizer=f=1200:t=q:w=1:g={N(fx.Mid)}";
            if(fx.Treble!=0)s+=$",treble=f=7500:g={N(fx.Treble)}";
        }
        s+=$",aformat=sample_fmts=fltp:channel_layouts=stereo,volume={N(c.Gain)},apad,atrim=duration={N(c.Length)},asetpts=N/SR/TB";
        if(c.Fade>0)s+=$",afade=in:d={N(c.Fade)},afade=out:st={N(c.Length-c.Fade)}:d={N(c.Fade)}";
        return s;
    }

    static void MixAudio(Project p,string work,List<string> args,List<string> filters,int index)
    {
        filters.Add(string.Concat(Enumerable.Range(0,p.Clips.Length).Select(i=>$"[a{i}]"))+$"concat=n={p.Clips.Length}:v=0:a=1[base]");
        var inputs=new List<string>{"[base]"};
        if(p.Bed is Source bed){
            args.AddRange([..Input(bed.Path),"-threads","2","-i",bed.Path]);
            filters.Add($"[{index++}:a:0]asetpts=PTS-STARTPTS,aresample=48000,volume={N(p.Mix)}[music]");
            inputs.Add("[music]");
        }
        foreach(var track in p.Tracks.Where(t=>t.Offset<p.Duration)){
            var c=track.Audio;
            args.AddRange([..Input(c.Media.Path),"-ss",N(c.In),"-t",N(c.Out-c.In),"-threads","2","-i",c.Media.Path]);
            string name=$"[layer{index}]";
            filters.Add(AudioChain(c,index++)+$",adelay={Math.Round(track.Offset*48000)}S:all=1"+name);
            inputs.Add(name);
        }
        var chain=string.Concat(inputs);
        if(inputs.Count>1)chain+=$"amix=inputs={inputs.Count}:duration=first:normalize=0,";
        if(p.Room>0){
            // Synthetic mono impulse: dry sample, early reflections and a diffuse exponential tail.
            using(var writer=new BinaryWriter(File.Create(Path.Combine(work,"room.raw")))){
                var random=new Random(203);
                for(int n=0;n<38400;n++){
                    double tap=n switch{0=>1,743=>.17*p.Room,1291=>-.13*p.Room,2129=>.1*p.Room,
                        <1056=>0,_=>(random.NextDouble()*2-1)*.018*p.Room*Math.Exp(-n/6400d)};
                    writer.Write((float)tap);
                }
            }
            args.AddRange(["-protocol_whitelist","file","-f","f32le","-ar","48000","-ac","1","-i","room.raw"]);
            filters.Add(chain+"anull[dry]");
            chain=$"[dry][{index}:a]afir=irfmt=mono:irnorm=-1:minp=256:maxp=2048,";
        }
        filters.Add(chain+$"alimiter=limit=0.94:level=false:latency=1,apad,atrim=duration={N(p.Duration)}[outa]");
    }

    // Read peaks from our own verified 48 kHz stereo PCM output. No source-sized allocation.
    public static double[] Peaks(string wav,int buckets,CancellationToken token)
    {
        using var r=new BinaryReader(File.OpenRead(wav));
        var stream=r.BaseStream;
        stream.Position=12;
        while(stream.Position+8<=stream.Length){
            var type=r.ReadUInt32();long size=r.ReadUInt32();
            if(size>stream.Length-stream.Position)throw new InvalidDataException("Truncated waveform.");
            if(type!=0x61746164){stream.Position+=size+(size&1);continue;}
            var result=new double[buckets];
            var buffer=new byte[65536];
            for(long i=0;i<size;i+=buffer.Length){
                token.ThrowIfCancellationRequested();
                int len=(int)Math.Min(buffer.Length,size-i);
                stream.ReadExactly(buffer,0,len);
                for(int j=0;j+1<len;j+=2){
                    int x=(int)((i+j)*buckets/size);
                    result[x]=Math.Max(result[x],Math.Abs((int)BitConverter.ToInt16(buffer,j))/32768d);
                }
            }
            return result;
        }
        throw new InvalidDataException("No PCM data for waveform.");
    }
}
