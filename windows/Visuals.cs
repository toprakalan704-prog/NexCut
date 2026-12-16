using System.Security.Cryptography;
using System.Text;

namespace NexCut;

/// Timeline thumbnails and waveforms. Same restricted worker and private staging files as export;
/// results are cached under Local.Root\visuals and never leave the PC.
static partial class Engine
{
#if STUDIO_TESTS
    // Window checks count live ffmpeg workers, so background visuals stay off there; --check tests them directly.
    internal static bool VisualsEnabled;
#else
    internal static bool VisualsEnabled=true;
#endif
    static readonly SemaphoreSlim visualGate=new(1,1);
    static readonly Dictionary<string,double[]> peakCache=[];

    static string VisualKey(Source s,string extra)
    {
        var info=new FileInfo(s.Path);
        var raw=$"{s.Path}|{info.Length}|{info.LastWriteTimeUtc.Ticks}|{extra}";
        return Convert.ToHexString(SHA256.HashData(Encoding.UTF8.GetBytes(raw)))[..32];
    }
    internal static string VisualDir=>Path.Combine(Local.Root,"visuals");

    /// PNG frame, 96 px high, from a video or still. Null for audio-only media.
    public static async Task<string?> Thumbnail(Source s,double at,CancellationToken ct)
    {
        if(s.Kind=="Audio")return null;
        Directory.CreateDirectory(VisualDir);
        if(s.Kind!="Still")at=Math.Clamp(at,0,Math.Max(0,s.Seconds-.05));
        var final=Path.Combine(VisualDir,VisualKey(s,s.Kind=="Still"?"still":N(at))+".png");
        if(File.Exists(final))return final;
        await visualGate.WaitAsync(ct);
        try{
            if(File.Exists(final))return final;
            var temp=Path.Combine(Local.Root,".nexcut-"+Guid.NewGuid().ToString("N")+".png");
            List<string> args=["-nostdin","-v","error","-max_alloc","268435456",..Input(s.Path)];
            if(s.Kind!="Still")args.AddRange(["-ss",N(at)]);
            args.AddRange(["-threads","1","-i",s.Path,"-map","0:V:0","-frames:v","1","-vf","scale=-2:96:flags=bilinear","-update","1","-n",temp]);
            try{
                await Run("ffmpeg",args,Local.Root,ct,30);
                File.Move(temp,final);
            }finally{try{File.Delete(temp);}catch(IOException){}}
            return final;
        }finally{visualGate.Release();}
    }

    /// Absolute peak per bucket (0–1) across the whole source, about 25 buckets per second.
    public static async Task<double[]?> Waveform(Source s,CancellationToken ct)
    {
        if(!s.Audio)return null;
        var key=VisualKey(s,"wave");
        lock(peakCache)if(peakCache.TryGetValue(key,out var hit))return hit;
        await visualGate.WaitAsync(ct);
        try{
            lock(peakCache)if(peakCache.TryGetValue(key,out var again))return again;
            var temp=Path.Combine(Local.Root,".nexcut-"+Guid.NewGuid().ToString("N")+".wav");
            try{
                await Run("ffmpeg",["-nostdin","-v","error","-max_alloc","268435456",..Input(s.Path),"-t","7200","-threads","1","-i",s.Path,
                    "-map","0:a:0","-ac","1","-ar","4000","-c:a","pcm_s16le","-n",temp],Local.Root,ct,180);
                int buckets=(int)Math.Clamp(s.Seconds*25,100,40000);
                var peaks=await Task.Run(()=>Peaks(temp,buckets,ct),ct);
                lock(peakCache)peakCache[key]=peaks;
                return peaks;
            }finally{try{File.Delete(temp);}catch(IOException){}}
        }finally{visualGate.Release();}
    }

    /// Keeps the visual cache bounded: drops entries unused for 30 days, then the oldest beyond 3000.
    internal static void PruneVisuals()
    {
        var dir=new DirectoryInfo(VisualDir);
        if(!dir.Exists||dir.Attributes.HasFlag(FileAttributes.ReparsePoint))return;
        var files=dir.EnumerateFiles("*.png").OrderByDescending(f=>f.LastWriteTimeUtc).ToList();
        for(int i=0;i<files.Count;i++)
            if(i>=3000||files[i].LastWriteTimeUtc<DateTime.UtcNow.AddDays(-30))
                try{files[i].Delete();}catch(IOException){}
    }
}
