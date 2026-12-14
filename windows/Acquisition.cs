using System.Diagnostics;
using System.Windows;

namespace NexCut;
static partial class Engine
{
    internal static async Task VerifyStream(string path,CancellationToken ct){
        await Run("ffmpeg",["-nostdin","-v","error","-xerror","-max_alloc","268435456",
            ..Input(path),"-threads","2","-i",path,"-map","0:V:0?","-map","0:a:0?","-f","null","-"],Local.Root,ct,300);
    }
}
public partial class Studio
{
    Process? reader;
    Hold? hold;
    void PauseTransfer(object sender,RoutedEventArgs e){
        hold?.Toggle();Suspend.Content=hold?.Paused==true?"Resume":"Pause";
    }
    async void Browse(object sender,RoutedEventArgs e){
        if(reader!=null||job!=null)return;
        Pause();
        try{
            using var child=Process.Start(new ProcessStartInfo(Environment.ProcessPath!){
                ArgumentList={"--discover-owned"},UseShellExecute=false,RedirectStandardOutput=true,RedirectStandardInput=true,
                WorkingDirectory=AppContext.BaseDirectory,CreateNoWindow=true
            })!;
            reader=child;
            var line=await child.StandardOutput.ReadLineAsync();
            await child.WaitForExitAsync();
            if(closing||line==null)return;
            Activate();
            if(job!=null){Note("Finish the current operation before importing from Media Hub.");return;}
            var url=new Uri(line,UriKind.Absolute);
            await ReviewMedia(new Transfer(),url);
        }catch(Exception ex){Error(ex);}
        finally{reader=null;}
    }
    internal async Task ReviewMedia(Transfer net,Uri url){
        net.Check(url,true);
        if(model.Bin.Length>=100)throw new InvalidDataException("Media bin full. Start a new project before downloading.");
        var review=new Review(this,new Credit("",url.IdnHost,"","",""),Transfer.Ext(url));
#if STUDIO_TESTS
        ConfigureReview?.Invoke(review);
#endif
        if(review.ShowDialog()!=true||review.Result is not {} credit)return;
        var authorized=review.Rights.IsChecked==true;
        var path=credit.Path;
        await Work("Downloading authorized media…",async ct=>{
            while(true){
                try{await Acquire(net,url,path,authorized,ct,credit);break;}
                catch(Exception ex)when(!ct.IsCancellationRequested&&!File.Exists(path)&&ex is IOException or System.Net.Http.HttpRequestException or TimeoutException){
                    if(MessageBox.Show(this,ex.Message+"\n\nRetry from the beginning?","Media Hub",MessageBoxButton.YesNo)==MessageBoxResult.No){Note("Transfer stopped.");break;}
                }
            }
        });
    }
#if STUDIO_TESTS
    internal Action<Review>? ConfigureReview;
#endif
    internal async Task Acquire(Transfer net,Uri url,string path,bool authorized,CancellationToken ct,Credit? credit=null){
        if(!authorized)throw new InvalidDataException("Confirm permission first.");
        net.Check(url,true);
        string dir=Local.DirectoryFor(path),ext=Transfer.Ext(url),target=Path.GetExtension(path).ToLowerInvariant();
        if(File.Exists(path)||target!=ext&&target is not (".wav" or ".mp3" or ".mp4"))throw new IOException("Choose a new media file.");
        string id=".nexcut-"+Guid.NewGuid().ToString("N");
        string tmp=Path.Combine(Local.Root,id+ext);
        string stage=Path.Combine(dir,id+"-import"+target);
        var meter=new Progress<double>(p=>{if(job?.Token==ct){Progress.IsIndeterminate=false;Progress.Value=p;}});
        hold=new Hold(enabled=>{Suspend.Content="Pause";Suspend.Visibility=enabled?Visibility.Visible:Visibility.Collapsed;});
        try{
            await using(var file=new FileStream(tmp,FileMode.CreateNew,FileAccess.Write,FileShare.None,65536,true))
                await net.Read(url,file,true,ct,meter,hold);
            Note("Verifying media…");Progress.IsIndeterminate=true;
            var asset=await Engine.Probe(tmp,ct);
            if(asset.Seconds>7200)throw new InvalidDataException("Choose media under two hours.");
            if(ext==target){
                await Engine.VerifyStream(tmp,ct);
                await using var input=File.OpenRead(tmp);
                await using var output=new FileStream(stage,FileMode.CreateNew,FileAccess.Write,FileShare.None,65536,true);
                await input.CopyToAsync(output,ct);
            }else{
                Note("Converting media…");
                await Engine.Render(new Project([asset],[NexCut.Clip.From(asset)]),stage,target==".mp4"?720:0,false,(int)Threads.Value,meter,ct);
            }
            var result=(await Engine.Probe(stage,ct)) with{Path=path};
            if(new DriveInfo(path[..3]).DriveFormat=="NTFS")
                await File.WriteAllTextAsync(stage+":Zone.Identifier","[ZoneTransfer]\r\nZoneId=3\r\n",ct);
            ct.ThrowIfCancellationRequested();
            File.Move(stage,path);
            AddSources([result],credit);
            Note(model.Bin.Contains(result)?"Imported   /   "+result.Name:"Saved locally. Import the file after recovering your draft.");
        }finally{
            hold=null;
            File.Delete(tmp);File.Delete(stage);
        }
    }
}
