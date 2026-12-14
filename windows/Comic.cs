using System.Windows;
using System.Windows.Media;
using System.Windows.Media.Imaging;

namespace NexCut;

// Original procedural graphics. The editor does not load user-supplied overlay code.
static class Comic
{
    public static string Build(int art,int width,int height,string directory)
    {
        string name=$"comic{art}.png";
        var random=new Random(1447+art);
        var visual=new DrawingVisual();
        using(var dc=visual.RenderOpen()){
            var ink=new SolidColorBrush(Color.FromArgb(212,8,15,31));
            var light=new SolidColorBrush(Color.FromArgb(230,253,253,242));
            var accent=new SolidColorBrush(Color.FromArgb(245,255,202,43));
            dc.PushTransform(new ScaleTransform(width/1920d,height/1080d));
            dc.PushTransform(new TranslateTransform(960,540));
            int rays=art==1?176:66;
            for(int i=0;i<rays;i++){
                double angle=(i+random.NextDouble()*.85)*Math.PI*2/rays;
                var unit=new Vector(Math.Cos(angle)*1.78,Math.Sin(angle));
                var normal=new Vector(-Math.Sin(angle),Math.Cos(angle));
                double start=art==1?292+random.NextDouble()*302:194+random.NextDouble()*255;
                double thickness=art==1?2+random.NextDouble()*11:12+random.NextDouble()*55;
                Point P(double r,double t)=>(Point)(unit*r+normal*t);
                var g=new StreamGeometry();
                using(var path=g.Open()){
                    path.BeginFigure(P(start,0),true,true);
                    path.LineTo(P(850,-thickness),true,false);
                    path.LineTo(P(850,thickness*.38),true,false);
                }
                g.Freeze();
                dc.DrawGeometry(art==1?(i%3==0?ink:light):i%3==0?accent:i%3==1?light:ink,null,g);
            }
            dc.Pop();dc.Pop();
        }
        var bitmap=new RenderTargetBitmap(width,height,96,96,PixelFormats.Pbgra32);
        bitmap.Render(visual);
        var png=new PngBitmapEncoder();
        png.Frames.Add(BitmapFrame.Create(bitmap));
        using var stream=File.Create(Path.Combine(directory,name));
        png.Save(stream);
        return name;
    }
}
