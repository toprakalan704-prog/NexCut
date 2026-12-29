using System.Windows;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using System.Diagnostics;

namespace NexCut;
public partial class Studio
{
    public static async Task TestWindow(string mode,string root){
        string At(string f)=>Path.Combine(root,f);
        void Log(string msg)=>File.AppendAllText(At("window.log"),msg+"\n");
        Local.Root=At(mode switch {"--window-hub"=>"hub-state","--window-frames"=>"frame-state","--window-audio"=>"audio-state","--window-screenshots"=>"shot-state",_=>"ui-state"});
        Directory.CreateDirectory(Local.Root);
        App.ClearCache();
        await Engine.Verify();
        var win=new Studio(){ShowActivated=false};
        win.Show();
        await Task.Delay(350);
        if(mode=="--window-owner"){
            win.Browse(win,new());
            for(int i=0;i<150;i++){
                await Task.Delay(100);
                if(win.reader==null||win.reader.HasExited)throw new Exception("Reader quit before editor");
                win.reader.Refresh();
                if(!win.reader.MainWindowTitle.StartsWith("Media Hub"))continue;
                File.WriteAllText(At("reader.pid"),win.reader.Id.ToString());
                await Task.Delay(30000);win.Close();return;
            }
            throw new Exception("No reader window");
        }
        if(mode=="--window-hub"){await win.CheckHub(root,Log);win.Close();return;}
        if(mode=="--window-audio"){
            await win.OpenFile(At("window.nexcut"));
            var lab=new AudioLab(win,win.model,0,4,next=>win.Commit(next,0)){ShowActivated=false};
            lab.Show();
            lab.Sources.SelectedIndex=1;
            lab.AddLayer(lab,new());
            lab.Offset.Text="2.75";lab.Finish.Text="4";lab.Tempo.Text="1.25";lab.Volume.Text="38";
            lab.Pitch.Text="5";lab.Middle.Text="-3";lab.Bass.Text="4";lab.High.Text="2";lab.Fades.Text="0.25";lab.Room.Value=18;
            lab.Apply(lab,new());
            if(win.model.Tracks.Length!=1||win.model.Tracks[0].Audio.Sound?.Pitch!=5||win.model.Room!=.18)throw new Exception("Lab commit failed");
            await lab.WriteAudio(win.model,Path.Combine(Local.Root,"proxy-"+Guid.NewGuid().ToString("N")+".wav"),true);
            if(lab.Wave.Data==null)throw new Exception(lab.Status.Text);
            lab.Monitor.IsMuted=true;lab.Toggle(lab,new());
            for(int n=0;n<100&&lab.Monitor.Position.TotalSeconds<.65;n++)await Task.Delay(50);
            if(lab.Monitor.Position.TotalSeconds<.6)throw new Exception("No audio playback "+lab.Status.Text);
            Log("PASS Audio Lab transport "+lab.Monitor.Position);
            lab.Toggle(lab,new());
            lab.UpdateLayout();
            var bitmap=new RenderTargetBitmap((int)lab.ActualWidth,(int)lab.ActualHeight,96,96,PixelFormats.Pbgra32);
            bitmap.Render(lab);
            var png=new PngBitmapEncoder();
            png.Frames.Add(BitmapFrame.Create(bitmap));
            using(var output=File.Create(At("audio.png")))png.Save(output);
            lab.Close();
            if(Directory.EnumerateFiles(Local.Root,"*.wav").Any())throw new Exception("Audio preview leaked");
            win.Travel(win.history,win.future);
            if(win.model.Tracks.Length!=1||win.model.Room!=0)throw new Exception("Audio undo failed");
            win.Travel(win.future,win.history);
            if(win.model.Room!=.18)throw new Exception("Audio redo failed");
            Log("PASS Audio Lab apply, waveform, preview cleanup, undo and redo");
            win.Close();return;
        }
        if(mode=="--window-frames"){
            await win.LoadFiles([At("counter.mp4")]);
            win.Player.IsMuted=true;
            win.PreviewEdit(win,new());
            for(int n=0;n<600&&!win.playing;n++)await Task.Delay(20);
            if(!win.playing)throw new Exception("Counter preview did not start");
            // "playing" can be set a moment before the video has its size on screen.
            for(int n=0;n<200&&(win.Player.ActualWidth<1||win.Player.ActualHeight<1);n++)await Task.Delay(10);
            if(win.Player.ActualWidth<1||win.Player.ActualHeight<1)throw new Exception("Counter preview has no size");
            var ids=new HashSet<int>();
            int samples=0;
            var clock=Stopwatch.StartNew();
            var brush=new VisualBrush(win.Player){Stretch=Stretch.Fill};
            var visual=new DrawingVisual();
            byte[] pixels=new byte[(int)win.Player.ActualWidth*4];
            int width=pixels.Length/4;
            var row=new RenderTargetBitmap(width,2,96,96,PixelFormats.Pbgra32);
            while(win.playing && clock.Elapsed.TotalSeconds<10){
                using(var dc=visual.RenderOpen())dc.DrawRectangle(brush,null,new Rect(0,1-win.Player.ActualHeight/2,width,win.Player.ActualHeight));
                row.Render(visual);
                row.CopyPixels(new Int32Rect(0,1,width,1),pixels,pixels.Length,0);
                int number=0;
                for(int bit=0;bit<8;bit++)if(pixels[4*((2*bit+1)*width/16)]>128)number|=1<<bit;
                if(number>=1&&number<=180)ids.Add(number);
                samples++;
                await Task.Delay(5);
            }
            var missing=Enumerable.Range(1,180).Except(ids).ToArray();
            Log($"Preview sample: {ids.Count}/180 distinct frame markers in {samples} reads over {clock.ElapsedMilliseconds}ms. Unobserved: {string.Join(",",missing)}");
            win.Close();
            if(ids.Count<2)throw new Exception("Frame markers unreadable");
            return;
        }
        if(mode=="--window-profile"){
            var process=Process.GetCurrentProcess();
            async Task Measure(string label,int ms){
                process.Refresh();
                var cpu=process.TotalProcessorTime;
                var sw=Stopwatch.StartNew();
                long peak=0;
                double last=0,delay=0;
                while(sw.ElapsedMilliseconds<ms){
                    await Task.Delay(50);
                    process.Refresh();
                    peak=Math.Max(peak,process.WorkingSet64);
                    delay=Math.Max(delay,sw.Elapsed.TotalMilliseconds-last);
                    last=sw.Elapsed.TotalMilliseconds;
                }
                Log($"{label} elapsed={sw.ElapsedMilliseconds} cpuMs={(process.TotalProcessorTime-cpu).TotalMilliseconds} peakWS={peak} maxHeartbeatMs={delay:F1} position={win.Player.Position}");
            }
            await Measure("idle",4000);
            await win.OpenFile(At("window.nexcut"));
            win.PreviewEdit(win,new());
            for(int i=0;i<150&&!win.playing;i++)await Task.Delay(100);
            if(!win.playing)throw new Exception("No preview");
            Log("cache bytes "+new FileInfo(win.preview!).Length);
            await Measure("preview",6500);
            win.Pause();
            var task=win.Work("Measuring",ct=>win.Render(At("profile.mp4"),1080,false,ct));
            await Measure("export",3500);
            await task;
            win.Close();
            return;
        }
        void Require(bool pass,string name){
            if(!pass)throw new Exception(name);
            Log("PASS "+name);
        }
        void Snapshot(string file,Window? other=null){
            var view=other??win;
            view.UpdateLayout();
            var bitmap=new RenderTargetBitmap((int)view.ActualWidth*2,(int)view.ActualHeight*2,192,192,PixelFormats.Pbgra32);
            bitmap.Render(view);
            var png=new PngBitmapEncoder();
            png.Frames.Add(BitmapFrame.Create(bitmap));
            using var output=File.Create(At(file));
            png.Save(output);
        }
        if(mode=="--window-shot"){
            if(12.5.ToString("0.0")!="12.5")throw new Exception("Number format depends on the PC language");
            // Workspace screenshots with real thumbnails and waveforms (test builds only).
            Engine.VisualsEnabled=true;
            await win.LoadFiles([At("Nightfall.mp4"),At("Harbour.mp4"),At("Evening.wav")]);
            win.Bin.SelectedIndex=1;win.Add(win,new());
            win.Bin.SelectedIndex=2;win.Soundtrack(win,new());
            win.Track.SelectedIndex=1;win.Caption.Text="First light";win.LookBox.SelectedIndex=2;win.Contrast.Value=20;win.Apply(win,new());
            win.Track.SelectedIndex=0;
            for(int i=0;i<300&&(win.BedWave.Data==null||win.clipThumbs.Any(t=>t.Background is not ImageBrush));i++)await Task.Delay(100);
            Require(win.BedWave.Data!=null&&win.clipThumbs.All(t=>t.Background is ImageBrush),"timeline thumbnails and waveforms");
            win.FitTimeline(win,new());win.Seek.Value=4;
            foreach(var (w,h) in new[]{(1440,900),(1920,1080),(1024,700)}){
                win.Width=w;win.Height=h;await Task.Delay(400);
                Snapshot($"studio-{w}.png");
            }
            async Task Dialog(Window dialog,string file){
                dialog.Owner=win;dialog.ShowActivated=false;dialog.Show();
                await Task.Delay(500);Snapshot(file,dialog);dialog.Close();
            }
            await Dialog(new ExportDialog(await Engine.Analyze(win.model,default),win.model.Duration,false,default),"export.png");
            await Dialog(new AccountWindow(win.model,"Holiday"),"cloud.png");
            await Dialog(new AudioLab(win,win.model,0,4,_=>{}),"audio-lab.png");
            win.ShowShortcuts(win,new());await Task.Delay(200);Snapshot("shortcuts.png");win.HideShortcuts(win,new());
            // The rendered preview shows that titles and color reach the picture.
            win.Track.SelectedIndex=1;win.PreviewEdit(win,new());
            for(int i=0;i<600&&win.job!=null;i++)await Task.Delay(100);
            Require(win.preview!=null&&File.Exists(win.preview),"graded preview render");
            File.Copy(win.preview!,At("graded.mp4"));
            for(int i=0;i<200&&win.Welcome.Visibility==Visibility.Visible;i++)await Task.Delay(100);
            Log("Preview player: "+(win.Welcome.Visibility==Visibility.Visible?"did not open here. ":"open. ")+win.Status.Text);
            await Task.Delay(1000);Snapshot("preview.png");
            // Phone photos hide a second image or a video after the first one.
            foreach(var name in new[]{"photo-plain.jpg","photo-hdr.jpg","photo-motion.jpg"}){
                var photo=await Engine.Probe(At(name),default);
                var watch=Stopwatch.StartNew();
                using var limit=new CancellationTokenSource(TimeSpan.FromSeconds(60));
                await Engine.Render(new Project([photo],[NexCut.Clip.From(photo)]),At(name+".mp4"),360,false,4,new Progress<double>(),limit.Token);
                Log($"PASS still render {name} in {watch.Elapsed.TotalSeconds:0.0}s");
            }
            win.GuidesToggle.IsChecked=true;win.ToggleGuides(win,new());win.Theme(win,new());
            win.Width=1440;win.Height=900;await Task.Delay(400);
            Snapshot("studio-light-guides.png");
            win.Close();return;
        }
        if(mode=="--window-screenshots"){
            Engine.VisualsEnabled=true;
            var shotsDir=At("shots");
            Directory.CreateDirectory(shotsDir);
            void SaveShot(string file,Window? other=null){
                var view=other??win;
                view.UpdateLayout();
                var bitmap=new RenderTargetBitmap((int)view.ActualWidth,(int)view.ActualHeight,96,96,PixelFormats.Pbgra32);
                bitmap.Render(view);
                var png=new PngBitmapEncoder();
                png.Frames.Add(BitmapFrame.Create(bitmap));
                using var output=File.Create(Path.Combine(shotsDir,file));
                png.Save(output);
            }
            var mediaPaths=new List<string>{At("test.mp4"),At("bed.wav")};
            if(File.Exists(At("harbour.jpg")))mediaPaths.Add(At("harbour.jpg"));
            if(File.Exists(At("nightfall.jpg")))mediaPaths.Add(At("nightfall.jpg"));
            await win.LoadFiles([..mediaPaths]);
            // Add test.mp4 again as Clip 2 so StartAt=1..EndAt=6 stays valid and Coastal Drive uses the sunset video thumbnail!
            win.Bin.SelectedIndex=0;
            win.Add(win,new());
            int audioIdx=Array.FindIndex(win.model.Bin,s=>s.Kind=="Audio");
            if(audioIdx>=0){win.Bin.SelectedIndex=audioIdx;win.Soundtrack(win,new());}
            win.Track.SelectedIndex=1;
            win.StartAt.Text="1";win.EndAt.Text="6";
            win.Caption.Text="Coastal Drive · Cutvia Studio";
            win.LookBox.SelectedIndex=6;win.MotionBox.SelectedIndex=1;win.EasingBox.SelectedIndex=4;
            win.TitleAnimBox.SelectedIndex=1;win.TitleStyleBox.SelectedIndex=3;win.Apply(win,new());
            win.Commit(win.model with{BeatMarkers=[0.8,1.6,2.4,3.2,4.0,4.8]},1);
            win.Track.SelectedIndex=0;
            // Save 3 distinct real local projects so Home showcases grouped autosaves + real thumbnails!
            if(File.Exists(At("nightfall.jpg"))){
                var nightSrc=await Engine.Probe(At("nightfall.jpg"),default);
                var nightProj=new Project([nightSrc],[NexCut.Clip.From(nightSrc) with{Out=6}],CanvasAspect:2);
                Local.Save(nightProj,At("nightfall-loop.nexcut"));
                Local.RememberRecent(At("nightfall-loop.nexcut"));
            }
            if(File.Exists(At("harbour.jpg"))){
                var harbSrc=await Engine.Probe(At("harbour.jpg"),default);
                var harbProj=new Project([harbSrc],[NexCut.Clip.From(harbSrc) with{Out=8}],CanvasAspect:1);
                Local.Save(harbProj,At("harbour-reel.nexcut"));
                Local.RememberRecent(At("harbour-reel.nexcut"));
            }
            Local.Save(win.model,At("coastal-drive.nexcut"));
            Local.RememberRecent(At("coastal-drive.nexcut"));
            for(int i=0;i<300&&(win.BedWave.Data==null||win.clipThumbs.Any(t=>t.Background is not ImageBrush));i++)await Task.Delay(100);
            win.FitTimeline(win,new());win.Seek.Value=2.5;
            win.Track.SelectedIndex=1;
            win.PreviewEdit(win,new());
            for(int i=0;i<600&&win.job!=null;i++)await Task.Delay(100);
            for(int i=0;i<150&&win.Welcome.Visibility==Visibility.Visible;i++)await Task.Delay(100);
            await Task.Delay(600);
            win.Pause();
            win.Width=1440;win.Height=900;await Task.Delay(400);
            win.SwitchInspTab(win.TabBtnColor,new());await Task.Delay(250);
            SaveShot("windows-editor.png");
            win.SwitchInspTab(win.TabBtnMotion,new());await Task.Delay(250);
            SaveShot("windows-editor-curves.png");
            win.SwitchInspTab(win.TabBtnColor,new());await Task.Delay(150);

            async Task DialogShot(Window dialog,string file){
                dialog.Owner=win;dialog.ShowActivated=false;dialog.Show();
                await Task.Delay(500);SaveShot(file,dialog);dialog.Close();
            }
            var info=await Engine.Analyze(win.model,default);
            await DialogShot(new ExportDialog(info,win.model.Duration,true,default,win.model.CanvasAspect),"windows-export.png");

            win.ShowShortcuts(win,new());await Task.Delay(300);SaveShot("windows-shortcuts.png");win.HideShortcuts(win,new());

            win.ShowHome(win,new());await win.WaitForHomeThumbnails();await Task.Delay(350);SaveShot("windows-home.png");
            win.Theme(win,new());await Task.Delay(300);SaveShot("windows-home-light.png");
            win.HideHome(win,new());
            win.GuidesToggle.IsChecked=true;win.ToggleGuides(win,new());
            await Task.Delay(400);SaveShot("windows-editor-light.png");
            await DialogShot(new ExportDialog(info,win.model.Duration,true,default,win.model.CanvasAspect),"windows-export-light.png");
            win.Close();return;
        }
        if(mode=="--window-demo"){
            // Real interactive 65-second visible desktop walkthrough for screen recording + real MP4 export verification.
            Engine.VisualsEnabled=true;
            win.ShowActivated=true;
            win.WindowStartupLocation=WindowStartupLocation.Manual;
            win.Left=40;win.Top=20;win.Width=1440;win.Height=900;
            win.Activate();
            File.WriteAllText(At("demo-ready.txt"),$"{win.Left},{win.Top},{win.Width},{win.Height}");
            await Task.Delay(1200);
            // 1. Show Home (Dark -> Light -> Dark)
            win.ShowHome(win,new());await Task.Delay(3200);
            win.Theme(win,new());await Task.Delay(2600);
            win.Theme(win,new());await Task.Delay(1800);
            win.HideHome(win,new());await Task.Delay(1000);
            // 2. Import real scenic video + soundtrack + stills
            var mediaPaths=new List<string>{At("scenic.mp4"),At("bed.wav")};
            if(File.Exists(At("harbour.jpg")))mediaPaths.Add(At("harbour.jpg"));
            await win.LoadFiles([..mediaPaths]);
            await Task.Delay(2500);
            int audioIdx=Array.FindIndex(win.model.Bin,s=>s.Kind=="Audio");
            if(audioIdx>=0){win.Bin.SelectedIndex=audioIdx;win.Soundtrack(win,new());}
            await Task.Delay(2000);
            for(int i=0;i<150&&(win.BedWave.Data==null||win.clipThumbs.Any(t=>t.Background is not ImageBrush));i++)await Task.Delay(100);
            win.FitTimeline(win,new());await Task.Delay(1800);
            // 3. Split (Cut) clip at 4.0s
            win.Seek.Value=4.0;await Task.Delay(1400);
            win.Split(win,new());await Task.Delay(2400);
            // 4. Motion & Keyframe Bezier Curve + Speed Curve
            win.Track.SelectedIndex=1;await Task.Delay(1200);
            win.SwitchInspTab(win.TabBtnMotion,new());await Task.Delay(2000);
            win.MotionBox.SelectedIndex=1; // Zoom in
            win.bezX1=0.16;win.bezY1=1.0;win.bezX2=0.30;win.bezY2=1.0;win.EasingBox.SelectedIndex=4;
            win.DrawBezierCanvas();await Task.Delay(2400);
            win.CopyBezierCurve(win,new());await Task.Delay(1200);
            win.SpeedCurveBox.SelectedIndex=1; // Montage speed ramp
            win.DrawSpeedCurveCanvas();await Task.Delay(2200);
            win.Apply(win,new());await Task.Delay(1600);
            // 5. Text style & animation
            win.SwitchInspTab(win.TabBtnText,new());await Task.Delay(1800);
            win.Caption.Text="Cutvia Studio v2 · Live Export Proof";
            win.TitleStyleBox.SelectedIndex=4; // Editorial
            win.TitleAnimBox.SelectedIndex=2; // Slide
            win.titleColor="#FF5E4D";
            win.UpdateInspectorState();await Task.Delay(2200);
            win.Apply(win,new());await Task.Delay(1600);
            // 6. Color & Live Filter Thumbnails
            win.SwitchInspTab(win.TabBtnColor,new());await Task.Delay(2000);
            win.LookBox.SelectedIndex=5; // Teal & Orange
            win.Contrast.Value=16;win.Satur.Value=18;await Task.Delay(2400);
            win.Apply(win,new());await Task.Delay(1600);
            // 7. Key/FX tab (Video FX + Transition)
            win.SwitchInspTab(win.TabBtnKeyFx,new());await Task.Delay(1800);
            win.VideoFxBox.SelectedIndex=3; // Vignette
            win.TransitionBox.SelectedIndex=3; // Flash Cut
            win.UpdateInspectorState();await Task.Delay(2000);
            win.Apply(win,new());await Task.Delay(1500);
            // 8. Auto-Detect Beat Markers on soundtrack
            win.AutoDetectBeats(win,new());
            for(int i=0;i<120&&win.job!=null;i++)await Task.Delay(100);
            await Task.Delay(2400);
            // 9. Render live 360p preview & play for 4 seconds
            win.SwitchInspTab(win.TabBtnColor,new());
            win.PreviewEdit(win,new());
            for(int i=0;i<300&&win.job!=null;i++)await Task.Delay(100);
            for(int i=0;i<100&&win.Welcome.Visibility==Visibility.Visible;i++)await Task.Delay(100);
            await Task.Delay(4500);
            win.Pause();await Task.Delay(1200);
            // 10. Open Export Dialog (synced aspect) -> showcase presets -> close & run REAL 720p MP4 export!
            var info=await Engine.Analyze(win.model,default);
            var dlg=new ExportDialog(info,win.model.Duration,true,default,win.model.CanvasAspect){Owner=win,ShowActivated=true};
            dlg.Show();await Task.Delay(4000);dlg.Close();await Task.Delay(800);
            var outMp4=At("cutvia-windows-exported.mp4");
            var exportSettings=ExportSettings.Create(720,new(30,1),16,9,false,1);
            await win.Work("Exporting 720p MP4…",ct=>win.Render(outMp4,720,true,ct,exportSettings));
            await Task.Delay(3500);
            // Save project & briefly show Home card with real thumbnail
            Local.Save(win.model,At("coastal-drive.nexcut"));
            Local.RememberRecent(At("coastal-drive.nexcut"));
            win.ShowHome(win,new());await win.WaitForHomeThumbnails();await Task.Delay(3500);
            Log("PASS windows demo export: "+outMp4);
            win.Close();return;
        }
        if(mode=="--window-edit"){
            await win.LoadFiles([At("test.mp4"),At("card.png"),At("bed.wav")]);
            win.StartAt.Text="1";win.EndAt.Text="11";win.Fade.Text="0.15";win.Caption.Text="Cutvia   /   Field test";
            win.Apply(win,new());
            win.Seek.Value=5;win.Split(win,new());
            win.Bin.SelectedIndex=2;win.Soundtrack(win,new());
            win.Earlier(win,new());win.Undo(win,new());win.Redo(win,new());win.Later(win,new());
            Require(win.model.Clips.Length==2&&win.model.Bed!=null&&win.model.Duration==10,"window edit, history and soundtrack");
            Local.Save(win.model,At("window.nexcut"));
            var export=win.Work("Rendering before interruption",ct=>win.Render(At("interrupted.mp4"),1080,false,ct));
            for(int n=0;n<500&&!export.IsCompleted;n++){
                if(Directory.EnumerateFiles(Local.Root,".nexcut-*.mp4").Any(path=>new FileInfo(path).Length>0)){
                    Log("READY for forced exit during active export");
                    break;
                }
                await Task.Delay(10);
            }
            await export;
            throw new Exception("Forced exit did not interrupt the export");
        }else{
            Require(!File.Exists(At("interrupted.mp4")) &&
                !Directory.EnumerateFiles(Local.Root,".nexcut-*.mp4").Any()&&
                !Directory.EnumerateDirectories(Local.Root,"job-*").Any(),"interrupted export cleanup");
            await win.OpenFile(At("window.nexcut"));
            Require(win.model.Clips.Length==2,"window restart");
            await win.OpenFile(Local.Recovery);
            Require(win.model.Duration==10&&win.model.Bed!=null,"recover after forced exit");
            win.Track.SelectedIndex=0;
            win.PreviewEdit(win,new());
            var wait=Stopwatch.StartNew();
            while((!win.playing||win.Player.Position.TotalSeconds<1)&&wait.Elapsed.TotalSeconds<15)await Task.Delay(100);
            Require(win.playing&&win.Player.NaturalVideoWidth==640,"WPF preview "+win.Player.Position);
            win.Pause();
            Snapshot("desktop.png");
            var dialog=new ExportDialog(await Engine.Analyze(win.model,default),win.model.Duration,true,default){Owner=win,ShowActivated=false};
            dialog.Show();
            await Task.Delay(200);
            var capture=new RenderTargetBitmap((int)dialog.ActualWidth,(int)dialog.ActualHeight,96,96,PixelFormats.Pbgra32);
            capture.Render(dialog);
            var picture=new PngBitmapEncoder();
            picture.Frames.Add(BitmapFrame.Create(capture));
            using(var output=File.Create(At("export-dialog.png")))picture.Save(output);
            dialog.Close();
            win.Theme(win,new());win.Width=1000;win.Height=700;
            await Task.Delay(200);
            Snapshot("compact.png");
            win.ShortcutButton.RaiseEvent(new RoutedEventArgs(System.Windows.Controls.Button.ClickEvent));
            await Task.Delay(100);
            Require(win.ShortcutPanel.IsVisible&&!win.Workspace.IsEnabled,"shortcut guide opens and blocks edit commands");
            Snapshot("shortcuts.png");
            win.CloseShortcuts.RaiseEvent(new RoutedEventArgs(System.Windows.Controls.Button.ClickEvent));
            Require(!win.ShortcutPanel.IsVisible&&win.Workspace.IsEnabled,"shortcut guide restores editor");
            var activeProxy=win.preview;
            win.Track.SelectedIndex=1;
            Require(win.preview==activeProxy&&File.Exists(activeProxy!),"selecting another clip preserves rendered 360p preview");
            win.Caption.Text="Draft title before apply";
            win.UpdateInspectorState();
            Require(win.HasUnappliedInspectorChanges()&&(string)win.ApplyButton.Content=="Apply *","dirty inspector indicator before Apply");
            win.Track.SelectedIndex=0;
            Require(!win.HasUnappliedInspectorChanges()&&(string)win.ApplyButton.Content=="Apply","switching clip resets inspector indicator");
            await win.Work("Test export",ct=>win.Render(At("window-export.mp4"),720,true,ct));
            Require(File.Exists(At("window-export.mp4")),"window export");
            var player=new System.Windows.Media.MediaPlayer{IsMuted=true};
            try{
                player.Open(new Uri(At("window-export.mp4")));
                player.Play();
                wait.Restart();
                while(player.Position.TotalSeconds<1&&wait.Elapsed.TotalSeconds<12)await Task.Delay(50);
                Require(player.Position.TotalSeconds>=1&&player.NaturalVideoWidth==1280&&player.HasAudio,
                    "export playback with Windows MediaPlayer "+player.Position);
            }finally{player.Close();}
        }
        win.Close();
    }
}
