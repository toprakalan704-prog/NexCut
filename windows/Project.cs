global using System.IO;
global using System.Globalization;
using System.Text.Json;

namespace NexCut;

public record Source(string Path, string Kind, double Seconds, int Width, int Height, bool Audio, string Codec)
{
    public string Name => System.IO.Path.GetFileName(Path);
    public string Info => Kind switch {
        "Still"=>$"Still   {Width}×{Height}   {Codec}",
        "Audio"=>$"Audio   {Seconds:0.00}s   {Codec}",
        _=>$"{Width}×{Height}   {Seconds:0.00}s   {Codec}"};
}

public record Clip(Source Media, double In, double Out, double Rate=1, double Gain=1,
    double Fade=0, int Crop=0, int Turns=0, string Title="", bool Mono=false, bool Dip=false,
    Tone? Sound=null, int Art=0, int Look=0, int Brightness=0, int Contrast=0, int Saturation=0,
    double Opacity=1, int Motion=0, int Easing=0, int Mask=0, int Blend=0, int TitleAnim=0)
{
    public double Length => (Out-In)/Rate;
    public static Clip From(Source source) => new(source,0,source.Kind=="Still"?5:source.Seconds);
    public void Check()
    {
        Sound?.Check();
        if(Art is <0 or >2)throw new InvalidDataException("Unknown overlay.");
        if(Look<0||Look>=Grade.Looks.Length||new[]{Brightness,Contrast,Saturation}.Any(v=>v is <-100 or >100))throw new InvalidDataException("Color values must be between −100 and +100.");
        if(!double.IsFinite(Opacity)||Opacity is <0 or >1)throw new InvalidDataException("Opacity must be between 0% and 100%.");
        if(Motion is <0 or >4||Easing is <0 or >3||Mask is <0 or >2||Blend is <0 or >3||TitleAnim is <0 or >3)
            throw new InvalidDataException("Invalid motion, mask, blend or title animation preset.");
        if (!(In>=0 && Out<=Media.Seconds+.001 && Out-In>=.10 && Rate>=.5 && Rate<=2 &&
              Gain>=0 && Gain<=2 && Fade>=0 && Fade<=Length/2 && Crop is >=0 and <=40 &&
              Turns is >=0 and <4 && Title is {Length: <=120} && !Title.Any(char.IsControl)))
            throw new InvalidDataException("Check trim points, gain, speed, crop and fades. Minimum trim is 0.1 s.");
    }
}

public record Tone(double Pitch=0,double Bass=0,double Mid=0,double Treble=0)
{
    public void Check(){
        if(!new[]{Pitch,Bass,Mid,Treble}.All(value=>value is >=-12 and <=12))
            throw new InvalidDataException("Pitch and equalizer values must be between −12 and +12.");
    }
}

public record Layer(Clip Audio,double Offset)
{
    public string Label => $"+{Offset:0.##} s   {Audio.Media.Name}";
}

public record Project(Source[] Bin, Clip[] Clips, Source? Bed=null, double Mix=.25, int Version=2,
    Layer[]? Layers=null,double Room=0,Credit[]? Credits=null)
{
    [System.Text.Json.Serialization.JsonIgnore]
    public Layer[] Tracks => Layers??[];
    public static Project Empty => new([],[]);
    public double Duration => Clips.Sum(c=>c.Length);
    public void Check()
    {
        if(Version!=2 || Bin.Length>100 || Clips.Length>48 || Duration>7200 || !(Mix>=0 && Mix<=1))
            throw new InvalidDataException("Expected version 2, up to 100 assets, 48 clips and two hours.");
        if(Tracks.Length>8 || !(Room>=0 && Room<=1))throw new InvalidDataException("Use up to eight layers and 0–100% room.");
        if(Credits!=null){
            var paths=new HashSet<string>(StringComparer.OrdinalIgnoreCase);
            foreach(var note in Credits){
                if(note==null||!paths.Add(note.Path)||!Bin.Any(item=>item.Path==note.Path))
                    throw new InvalidDataException("Each credit must refer to a unique project asset.");
                note.Validate();
            }
        }
        foreach(var layer in Tracks){
            if(!Bin.Contains(layer.Audio.Media)||!layer.Audio.Media.Audio||!(layer.Offset>=0 && layer.Offset<7200))
                throw new InvalidDataException("Choose a sound source and a valid timeline offset.");
            layer.Audio.Check();
        }
        foreach(var item in Bin) Local.Media(item.Path);
        if(Bed!=null && (!Bin.Contains(Bed)||!Bed.Audio)) throw new InvalidDataException("Invalid soundtrack.");
        foreach(var c in Clips) {
            if(!Bin.Contains(c.Media)) throw new InvalidDataException("Unknown media reference.");
            c.Check();
        }
    }
    public Project Split(int i,double position)
    {
        var c=Clips[i];
        double point=c.In+position*c.Rate;
        var a=c with {Out=point,Fade=Math.Min(c.Fade,position/2)};
        var b=c with {In=point,Fade=Math.Min(c.Fade,(c.Length-position)/2)};
        a.Check(); b.Check();
        return this with {Clips=[..Clips.Take(i),a,b,..Clips.Skip(i+1)]};
    }
}

static class Local
{
    public static string Root=Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),"NexCut","Studio");
    public static string Recovery => Path.Combine(Root,"recovery.nexcut");
    public static string DirectoryFor(string path)
    {
        if(!Path.IsPathFullyQualified(path)||path.Length<4||!char.IsAsciiLetter(path[0])||path[1]!=':'||
           path[2]!='\\'||path[2..].Contains(':')||path.Any(char.IsControl)||
           new DriveInfo(path[..3]).DriveType is not (DriveType.Fixed or DriveType.Removable))
            throw new InvalidDataException("Choose an absolute path on a local disk.");
        var dir=new DirectoryInfo(Path.GetDirectoryName(Path.GetFullPath(path))!);
        for(var d=dir;d!=null;d=d.Parent)
            if(!d.Exists || d.Attributes.HasFlag(FileAttributes.ReparsePoint)) throw new IOException("Use a local folder without links.");
        if(File.Exists(path) && File.GetAttributes(path).HasFlag(FileAttributes.ReparsePoint)) throw new IOException("Linked file blocked.");
        return dir.FullName;
    }
    public static string Media(string path)
    {
        DirectoryFor(path);
        var f=new FileInfo(path);
        if(!f.Exists) throw new FileNotFoundException($"Missing {f.Name}. Restore the source to its original folder.");
        if(f.Length is <=0 or > 107374182400) throw new InvalidDataException("Empty file or over 100 GiB.");
        return f.Extension.ToLowerInvariant() switch {
            ".mp4" or ".mov" or ".m4a" => "mov",
            ".mp3"=>"mp3", ".wav"=>"wav", ".flac"=>"flac",
            ".jpg" or ".jpeg"=>"jpeg_pipe", ".png"=>"png_pipe",
            _=>throw new InvalidDataException("Choose MP4, MOV, MP3, M4A, WAV, FLAC, PNG or JPEG.")
        };
    }
    public static void Save(Project p,string path)
    {
        p.Check();
        if(!path.EndsWith(".nexcut",StringComparison.OrdinalIgnoreCase)) throw new IOException("Use .nexcut for projects.");
        var tmp=Path.Combine(DirectoryFor(path),$".{Guid.NewGuid():N}.tmp");
        try {
            using(var stream=new FileStream(tmp,FileMode.CreateNew,FileAccess.Write)){
                JsonSerializer.Serialize(stream,p);
                if(stream.Length>2_000_000)throw new InvalidDataException("This project exceeds 2 MB. Shorten notes or reduce the number of assets.");
                stream.Flush(true);
            }
            if(path==Recovery){
                var digest=Convert.ToHexString(System.Security.Cryptography.SHA256.HashData(File.ReadAllBytes(tmp)));
                var copy=Path.Combine(Root,$"revision-{DateTime.UtcNow.Ticks}-{digest}.nexcut");
                File.Copy(tmp,copy);
                foreach(var old in Revisions().Skip(8)){
                    try{File.Delete(old);}catch(IOException){}
                }
            }
            File.Move(tmp,path,true);
        } finally { File.Delete(tmp); }
    }
    /// Writes a project that came back from the home cloud. Media may be missing, so only its shape is checked here.
    public static async Task SaveText(string json,string path,CancellationToken token)
    {
        if(!path.EndsWith(".nexcut",StringComparison.OrdinalIgnoreCase))throw new IOException("Use .nexcut for projects.");
        try{if(JsonSerializer.Deserialize<Project>(json) is not {Bin:not null,Clips:not null})throw new JsonException();}
        catch(JsonException){throw new InvalidDataException("This backup could not be read.");}
        var tmp=Path.Combine(DirectoryFor(path),$".{Guid.NewGuid():N}.tmp");
        try{await File.WriteAllTextAsync(tmp,json,token);File.Move(tmp,path,true);}
        finally{File.Delete(tmp);}
    }
    internal static IEnumerable<string> Revisions()=>Directory.EnumerateFiles(Root,"revision-*.nexcut")
        .Where(f=>System.Text.RegularExpressions.Regex.IsMatch(Path.GetFileName(f),@"^revision-[0-9]{18}-[A-F0-9]{64}\.nexcut$"))
        .OrderDescending();
    public static async Task<Project> Open(string path,CancellationToken token,Func<Source,CancellationToken,Task<string?>>? relink=null)
    {
        DirectoryFor(path);
        if(!path.EndsWith(".nexcut",StringComparison.OrdinalIgnoreCase)||new FileInfo(path).Length>2_000_000)
            throw new InvalidDataException("Select a valid Cutvia project under 2 MB.");
        var bytes=await File.ReadAllBytesAsync(path,token);
        if(Path.GetDirectoryName(path)==Root && Revisions().Contains(path) &&
            !Path.GetFileNameWithoutExtension(path).EndsWith(Convert.ToHexString(System.Security.Cryptography.SHA256.HashData(bytes)),StringComparison.Ordinal))
            throw new InvalidDataException("Damaged recovery revision. Choose another save.");
        using var doc=JsonDocument.Parse(bytes);
        if(!doc.RootElement.TryGetProperty("Version",out var version)||version.GetInt32() is not (1 or 2))
            throw new InvalidDataException("Unknown project version. Open with the matching Cutvia version.");
        var p=JsonSerializer.Deserialize<Project>(bytes) ?? throw new InvalidDataException();
        if(p.Version==1)p=p with{Version=2,Layers=null,Room=0,Clips=p.Clips.Select(c=>c with{Sound=null,Art=0}).ToArray()};
        if(relink!=null){
            var remapped=new Dictionary<Source,Source>();
            var pathMap=new Dictionary<string,string>(StringComparer.OrdinalIgnoreCase);
            foreach(var s in p.Bin){
                if(File.Exists(s.Path))continue;
                var replacement=await relink(s,token);
                if(string.IsNullOrWhiteSpace(replacement))continue;
                Media(replacement);
                var probed=await Engine.Probe(replacement,token);
                if(probed.Kind!=s.Kind||probed.Audio!=s.Audio||Math.Abs(probed.Seconds-s.Seconds)>.25)
                    throw new IOException($"Replacement for {s.Name} does not match original media type, audio tracks, or duration.");
                remapped[s]=probed;
                pathMap[s.Path]=probed.Path;
            }
            if(remapped.Count>0){
                Source Map(Source item)=>remapped.TryGetValue(item,out var updated)?updated:item;
                p=p with{
                    Bin=p.Bin.Select(Map).Distinct().ToArray(),
                    Clips=p.Clips.Select(c=>c with{Media=Map(c.Media)}).ToArray(),
                    Bed=p.Bed is {} bed?Map(bed):null,
                    Layers=p.Layers?.Select(l=>l with{Audio=l.Audio with{Media=Map(l.Audio.Media)}}).ToArray(),
                    Credits=p.Credits?.Select(cr=>pathMap.TryGetValue(cr.Path,out var np)?cr with{Path=np}:cr).ToArray()
                };
            }
        }
        p.Check();
        foreach(var s in p.Bin) {
            var real=await Engine.Probe(s.Path,token);
            if(real!=s) throw new IOException($"Source changed: {s.Name}. Restore the original media.");
        }
        return p;
    }
    internal static string PrefsPath => Path.Combine(Root,"studio-ui.json");
    internal static bool SystemPrefersLight()
    {
        try{
            using var key=Microsoft.Win32.Registry.CurrentUser.OpenSubKey(@"Software\Microsoft\Windows\CurrentVersion\Themes\Personalize");
            return key?.GetValue("AppsUseLightTheme") is int v && v==1;
        }catch{return false;}
    }
    internal static UiPrefs LoadPrefs()
    {
        try{
            if(!File.Exists(PrefsPath)||new FileInfo(PrefsPath).Length>65536)return new UiPrefs();
            DirectoryFor(PrefsPath);
            var loaded=JsonSerializer.Deserialize<UiPrefs>(File.ReadAllBytes(PrefsPath));
            return loaded?.Sanitized()??new UiPrefs();
        }catch{return new UiPrefs();}
    }
    internal static void SavePrefs(UiPrefs prefs)
    {
        var tmp=PrefsPath+"."+Guid.NewGuid().ToString("N")+".tmp";
        try{
            Directory.CreateDirectory(Root);
            DirectoryFor(PrefsPath);
            using(var stream=new FileStream(tmp,FileMode.CreateNew,FileAccess.Write)){
                JsonSerializer.Serialize(stream,prefs.Sanitized());
                stream.Flush(true);
            }
            File.Move(tmp,PrefsPath,true);
        }catch{}finally{try{File.Delete(tmp);}catch(IOException){}}
    }
    internal static void RememberRecent(string path)
    {
        if(!path.EndsWith(".nexcut",StringComparison.OrdinalIgnoreCase))return;
        var prefs=LoadPrefs();
        var next=(prefs.Recent??[]).Prepend(path).Distinct(StringComparer.OrdinalIgnoreCase).Take(8).ToArray();
        SavePrefs(prefs with{Recent=next});
    }
}

record UiPrefs(string ThemeMode="System",double MediaWidth=280,double InspectorWidth=315,double TimelineHeight=250,
    bool MediaOpen=true,bool InspectorOpen=true,bool Snap=true,string[]? Recent=null)
{
    public UiPrefs Sanitized()=>this with{
        ThemeMode=ThemeMode is "Light" or "Dark" or "System"?ThemeMode:"System",
        MediaWidth=double.IsFinite(MediaWidth)?Math.Clamp(MediaWidth,210,520):280,
        InspectorWidth=double.IsFinite(InspectorWidth)?Math.Clamp(InspectorWidth,250,540):315,
        TimelineHeight=double.IsFinite(TimelineHeight)?Math.Clamp(TimelineHeight,180,460):250,
        Recent=(Recent??[]).Where(p=>!string.IsNullOrWhiteSpace(p)&&p.Length<=400).Distinct(StringComparer.OrdinalIgnoreCase).Take(8).ToArray()
    };
}
