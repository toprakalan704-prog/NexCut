#if STUDIO_TESTS
using System.Text.Json;
using System.Text.Json.Nodes;
namespace NexCut;

static class MixChecks
{
    public static async Task Check(Project model,string root,Action<bool,string> require)
    {
        string At(string f)=>Path.Combine(root,f);
        var graph=JsonSerializer.SerializeToNode(model)!.AsObject();
        graph["Version"]=1;
        graph.Remove("Layers");
        graph.Remove("Room");
        foreach(var node in graph["Clips"]!.AsArray()){
            node!.AsObject().Remove("Sound");
            node.AsObject().Remove("Art");
        }
        var old=graph.ToJsonString();
        File.WriteAllText(At("v1.nexcut"),old);
        var v2=await Local.Open(At("v1.nexcut"),default);
        require(v2.Version==2 && v2.Clips.SequenceEqual(model.Clips)&&v2.Bed==model.Bed&&
                File.ReadAllText(At("v1.nexcut"))==old,"version 1 migration without rewriting input");
        foreach(string ext in new[]{"wav","mp3","mp4"}){
            var pcm=At(".nexcut-"+Guid.NewGuid().ToString("N")+".pcm");
            await MediaWorker.Run(Path.Combine(Engine.Tools,"ffmpeg.exe"),
                ["-v","error","-nostdin","-protocol_whitelist","file","-i",At("mix."+ext),"-map","0:a:0","-ac","1","-ar","48000","-f","f32le","-n",pcm],
                root,default,10,null,pcm);
            var bytes=await File.ReadAllBytesAsync(pcm);
            File.Delete(pcm);
            require(bytes.Length==4*48000*4,ext+" decodes to 192000 mono samples");
            var data=new float[bytes.Length/4];
            Buffer.BlockCopy(bytes,0,data,0,bytes.Length);
            double Rms(double from,double to){
                var samples=data[(int)(from*48000)..(int)(to*48000)];
                return Math.Sqrt(samples.Average(x=>x*x));
            }
            double Frequency(double from,double to){
                int count=0;
                for(int n=(int)(from*48000)+1;n<(int)(to*48000);n++)
                    if(data[n-1]<0 && data[n]>=0)count++;
                return count/(to-from);
            }
            require(data.All(v=>float.IsFinite(v)&&Math.Abs(v)<1)&&Rms(0,.4)<.0001 &&
                Math.Abs(Frequency(.7,1.3)-440)<3&&Math.Abs(Frequency(2.7,3.3)-220)<3&&
                Rms(1.55,1.7)>.001&&Rms(2,2.4)<.001,ext+" 440/220 Hz layers, delay, decay and headroom");
        }
    }
}
#endif
