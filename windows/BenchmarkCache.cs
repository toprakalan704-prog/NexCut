using Microsoft.Win32;
using System.Text.Json;
using System.Runtime.InteropServices;

namespace NexCut;

static class BenchmarkCache
{
    record Entry(string Build,ExportSettings Settings,bool Hardware,BenchmarkResult Result);
    static string PathName=>Path.Combine(Local.Root,"last-benchmark.json");
    static string? Build(){
        using var display=Registry.LocalMachine.OpenSubKey(@"SYSTEM\CurrentControlSet\Control\Class\{4d36e968-e325-11ce-bfc1-08002be10318}");
        if(display==null)return null;
        var versions=new List<string>();
        foreach(var id in display.GetSubKeyNames().Where(x=>x.Length==4&&x.All(char.IsAsciiDigit))){
            using var gpu=display.OpenSubKey(id);
            if(gpu?.GetValue("DriverVersion") is string version)versions.Add(version);
        }
        if(versions.Count==0)return null;
        return $"v1/{ExportSettings.Version}/{typeof(Engine).Assembly.ManifestModule.ModuleVersionId}/{Environment.OSVersion.Version}/ffmpeg-9.1-ED8F66CB/{string.Join(',',versions)}";
    }
    public static BenchmarkResult? Read(ExportSettings s,bool hw){
        try{
            if(!File.Exists(PathName)||new FileInfo(PathName).Length>4096)return null;
            Local.DirectoryFor(PathName);
            var data=JsonSerializer.Deserialize<Entry>(File.ReadAllBytes(PathName));
            if(data!=null&&data.Settings==s&&data.Hardware==hw&&data.Build==Build()&&data.Result.Speed>0)return data.Result;
        }catch(Exception){ /* A corrupt cache must not prevent local export. */ }
        return null;
    }
    public static void Store(ExportSettings s,bool hw,BenchmarkResult result){
        var tmp=PathName+"."+Guid.NewGuid().ToString("N");
        try{
            if(Build() is not string build)return;
            Local.DirectoryFor(PathName);
            using(var file=new FileStream(tmp,FileMode.CreateNew,FileAccess.Write)){
                JsonSerializer.Serialize(file,new Entry(build,s,hw,result));
                file.Flush(true);
            }
            File.Move(tmp,PathName,true);
        }catch(Exception){ /* The measured result still applies to the open dialog. */ }
        finally{try{File.Delete(tmp);}catch(IOException){}}
    }
    public static void Reset(){Local.DirectoryFor(PathName);File.Delete(PathName);}

    [StructLayout(LayoutKind.Sequential)]
    struct PowerStatus { public byte Line,Flags,Percent,Saver; public int Remaining,Full; }
    [DllImport("kernel32.dll")]
    static extern bool GetSystemPowerStatus(out PowerStatus status);
    public static bool Constrained(){
        var mem=GC.GetGCMemoryInfo();
        return (GetSystemPowerStatus(out var p) && p.Line==0 && (p.Percent<20||p.Saver==1))
            || mem.MemoryLoadBytes>mem.HighMemoryLoadThresholdBytes*.9;
    }
}
