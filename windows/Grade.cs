using System.Text;

namespace NexCut;

/// Color looks and sliders. Same math as Cutvia Mobile (core/Look.kt), written as a 3D LUT for ffmpeg
/// AND evaluated directly on pixels to render live filter preview thumbnails in the Inspector.
static class Grade
{
    public static readonly string[] Looks=["None","Vivid","Warm","Cool","Cinema","Teal & Orange","Emerald","Sunset","Noir","Fade"];
    const double R=.2126,G=.7152,B=.0722;

    public static bool Neutral(Clip c)=>c.Look==0&&c.Brightness==0&&c.Contrast==0&&c.Saturation==0;

    /// Rows of a 3×4 matrix: r' = m[0,0]r + m[0,1]g + m[0,2]b + m[0,3].
    internal static double[,] Matrix(int lookIndex,int brightness=0,int contrast=0,int saturation=0)
    {
        var look=lookIndex switch{
            1=>Times(Contrast(1.12),Saturation(1.35)),
            2=>Times(Gain(1.10,1.01,.86),Saturation(1.05)),
            3=>Times(Gain(.88,1,1.12),Saturation(1.02)),
            4=>Times(Contrast(1.18),Times(Gain(1.03,0.99,0.94),Saturation(0.92))),
            5=>Times(Contrast(1.14),Times(Gain(1.12,0.98,1.08),Saturation(1.18))),
            6=>Times(Contrast(1.08),Times(Gain(0.90,1.08,0.98),Saturation(1.10))),
            7=>Times(Contrast(1.06),Times(Gain(1.16,0.96,0.84),Saturation(1.22))),
            8=>Saturation(0),
            9=>Times(Contrast(.80),Saturation(.80)),
            _=>Gain(1,1,1)};
        double exposure=Math.Pow(2,brightness/100d);
        return Times(Contrast(1+contrast/200d),Times(Gain(exposure,exposure,exposure),Times(Saturation(1+saturation/100d),look)));
    }

    internal static double[,] Matrix(Clip c)=>Matrix(c.Look,c.Brightness,c.Contrast,c.Saturation);

    public static string Cube(Clip c,int size=33)
    {
        var m=Matrix(c);
        var text=new StringBuilder($"LUT_3D_SIZE {size}\n");
        for(int b=0;b<size;b++)for(int g=0;g<size;g++)for(int r=0;r<size;r++){
            double x=r/(size-1d),y=g/(size-1d),z=b/(size-1d);
            for(int row=0;row<3;row++)
                text.Append(Math.Clamp(m[row,0]*x+m[row,1]*y+m[row,2]*z+m[row,3],0,1).ToString("0.######",CultureInfo.InvariantCulture)).Append(row==2?'\n':' ');
        }
        return text.ToString();
    }

    static double[,] Gain(double r,double g,double b)=>new[,]{{r,0,0,0},{0,g,0,0},{0,0,b,0}};
    static double[,] Contrast(double c){double s=(1-c)*.5;return new[,]{{c,0,0,s},{0,c,0,s},{0,0,c,s}};}
    static double[,] Saturation(double s){double i=1-s;return new[,]{{i*R+s,i*G,i*B,0},{i*R,i*G+s,i*B,0},{i*R,i*G,i*B+s,0}};}
    /// a × b: b happens first.
    static double[,] Times(double[,] a,double[,] b){
        var o=new double[3,4];
        for(int r=0;r<3;r++)for(int c=0;c<4;c++){
            for(int k=0;k<3;k++)o[r,c]+=a[r,k]*b[k,c];
            if(c==3)o[r,c]+=a[r,3];
        }
        return o;
    }
}
