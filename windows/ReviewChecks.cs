#if STUDIO_TESTS
using System.Windows;
using System.Windows.Controls;
using System.Windows.Interop;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using System.Runtime.InteropServices;
using System.Text;
namespace NexCut;

public partial class Studio
{
    [DllImport("user32.dll",CharSet=CharSet.Unicode)] static extern IntPtr FindWindow(string name,string title);
    [DllImport("user32.dll")] static extern uint GetWindowThreadProcessId(IntPtr h,out uint pid);
    [DllImport("user32.dll",CharSet=CharSet.Unicode)] static extern int GetWindowText(IntPtr h,StringBuilder text,int length);
    [DllImport("user32.dll")] static extern bool PostMessage(IntPtr h,uint msg,IntPtr w,IntPtr l);
    [DllImport("user32.dll")] static extern IntPtr GetWindow(IntPtr h,uint cmd);
    async Task ExerciseReview(Transfer net,Uri picked,string dest,Action<string> log,Func<int> count){
        var root=Path.GetDirectoryName(dest)!;
        int before=count();
        var existing=Path.Combine(root,"bed.wav");
        var protectedFile=Path.Combine(root,"existing.mp3");
        File.Copy(existing,protectedFile);
        foreach(string mode in new[]{"decline","cancel","existing","save"}){
            Exception? failure=null;
            bool pickerSeen=false,finished=false;
            ConfigureReview=review=>{
                review.ShowActivated=false;
                var owner=new WindowInteropHelper(review).EnsureHandle();
                int ticks=0;
                var watch=new System.Threading.Timer(_=>{
                    var popup=FindWindow("#32770","Save Media Hub file");
                    if(popup!=owner&&GetWindow(popup,4)==owner&&GetWindowThreadProcessId(popup,out uint pid)!=0&&pid==Environment.ProcessId){
                        var title=new StringBuilder(150);GetWindowText(popup,title,title.Capacity);
                        if(title.ToString()=="Save Media Hub file"&&ticks++>=3){
                            if(!pickerSeen)pickerSeen=PostMessage(popup,0x111,mode=="cancel"?2:1,0);
                        }
                    }
                },null,Timeout.Infinite,Timeout.Infinite);
                review.ConfigurePicker=picker=>{
                    if(picker.DefaultExt!=".mp3"&&picker.DefaultExt!="mp3")throw new Exception("Wrong picker format");
                    picker.InitialDirectory=root;
                    picker.FileName=mode=="existing"?protectedFile:dest;
                    picker.ClientGuid=Guid.NewGuid();
                    watch.Change(100,100);
                };
                review.ContentRendered+=(_,_)=>{
                    try{
                        if(review.Accept.IsEnabled||review.Rights.IsChecked==true)throw new Exception("Permission default");
                        if(mode=="decline"){
                            review.Accept.RaiseEvent(new RoutedEventArgs(Button.ClickEvent));
                            if(review.Result!=null||pickerSeen)throw new Exception("Unchecked import");
                            review.DialogResult=false;finished=true;return;
                        }
                        review.Format.SelectedIndex=1;
                        review.Creator.Text="Cutvia Studio";
                        review.License.Text="Original recording";
                        review.Uses.Text="Owned test tone · Local editing and export";
                        review.Rights.IsChecked=true;
                        if(!review.Accept.IsEnabled)throw new Exception("Consent did not enable destination");
                        review.UpdateLayout();
                        if(mode=="save"){
                            var frame=new RenderTargetBitmap((int)review.ActualWidth,(int)review.ActualHeight,96,96,PixelFormats.Pbgra32);
                            frame.Render(review);
                            var png=new PngBitmapEncoder();png.Frames.Add(BitmapFrame.Create(frame));
                            using var output=File.Create(Path.Combine(root,"review.png"));png.Save(output);
                        }
                        review.Accept.RaiseEvent(new RoutedEventArgs(Button.ClickEvent));
                        if(!pickerSeen)throw new Exception("No native file dialog");
                        if(mode is "cancel" or "existing"){
                            if(!review.IsVisible||review.Result!=null)throw new Exception("Cancelled picker accepted");
                            if(mode=="existing"&&(!review.Warning.Text.Contains("protected")||!File.ReadAllBytes(existing).SequenceEqual(File.ReadAllBytes(protectedFile))))
                                throw new Exception("Existing file was not protected");
                            review.DialogResult=false;
                        }else if(review.Result?.Path!=dest)throw new Exception("Wrong destination");
                        finished=true;
                    }catch(Exception ex){failure=ex;if(review.IsVisible)review.DialogResult=false;}
                    finally{watch.Dispose();}
                };
            };
            try{await ReviewMedia(net,picked);}
            finally{ConfigureReview=null;}
            if(failure!=null)throw failure;
            if(!finished)throw new Exception("Missing review action");
            if(mode!="save"&&(count()!=before||model.Bin.Length!=0||File.Exists(dest)||File.Exists(Local.Recovery)))throw new Exception("Cancelled review had side effects");
            if(mode=="save"&&(!File.Exists(dest)||count()<=before))throw new Exception("Missing reviewed download");
            log("PASS review "+mode+(mode=="decline"?" without consent":" through native Save dialog"));
        }
    }
    async Task CheckCredits(string root,Action<string> log){
        var previous=model.Credits!.Single();
        ConfigureReview=review=>{
            review.ShowActivated=false;
            review.ContentRendered+=(_,_)=>{
                review.Creator.Text="Edited credit";
                review.Accept.RaiseEvent(new RoutedEventArgs(Button.ClickEvent));
            };
        };
        try{Bin.SelectedIndex=0;EditCredit(this,new());}
        finally{ConfigureReview=null;}
        if(model.Credits?.Single().Creator!="Edited credit")throw new Exception("Credit editing failed");
        Undo(this,new());
        if(model.Credits?.Single()!=previous)throw new Exception("Credit undo failed");
        Redo(this,new());
        var project=Path.Combine(root,"credited.nexcut");
        Local.Save(model,project);
        if((await Local.Open(project,default)).Credits?.Single().Creator!="Edited credit")throw new Exception("Credit redo or reopen failed");
        log("PASS credit editor, undo, redo and project reopen");
        foreach(var bad in new[]{previous with{Path=project},previous with{Domain="https://invalid.test/?secret"},previous with{License=new string('x',181)}}){
            try{(model with{Credits=[bad]}).Check();throw new Exception("Invalid credit accepted");}
            catch(InvalidDataException){}
        }
        log("PASS invalid credit relationship, origin and length rejected");
    }
}
#endif
