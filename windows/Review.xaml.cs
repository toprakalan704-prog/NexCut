using System.Windows;
using Microsoft.Win32;
namespace NexCut;

public record Credit(string Path,string Domain,string Creator,string License,string Uses)
{
    public void Validate(){
        static bool Valid(string? value,int length)=>value!=null&&value.Length<=length&&!value.Any(char.IsControl);
        if(!Valid(Domain,253)||Domain!=""&&Uri.CheckHostName(Domain)==UriHostNameType.Unknown||
           !Valid(Creator,180)||!Valid(License,180)||!Valid(Uses,360))
            throw new InvalidDataException("Invalid credit fields. Use short single-line notes.");
    }
}
public partial class Review:Window
{
    readonly List<string> extensions=[];
    readonly Credit initial;
    readonly bool download;
    internal Credit? Result{get;private set;}
    internal Review(Studio owner,Credit credit,string? extension=null){
        InitializeComponent();Owner=owner;
        foreach(var key in owner.Resources.Keys)Resources[key]=owner.Resources[key];
        Accept.Style=(Style)owner.Resources["Primary"];
        initial=credit;
        download=extension!=null;
        Creator.Text=credit.Creator;License.Text=credit.License;Uses.Text=credit.Uses;
        if(extension==null){
            Title=Heading.Text="Project credits";
            Origin.Text=Path.GetFileName(credit.Path)+(credit.Domain==""?"   /   Local file":"   /   "+credit.Domain);
            Conversion.Visibility=Rights.Visibility=Visibility.Collapsed;
            Accept.Content="Save credits";Accept.IsEnabled=true;Height=485;
        }else{
            Origin.Text="HTTPS   /   "+credit.Domain+"   /   "+extension[1..].ToUpperInvariant();
            void Add(string label,string ext){Format.Items.Add(label);extensions.Add(ext);}
            Add("Original   ·   "+extension[1..].ToUpperInvariant(),extension);
            if(extension is not (".jpg" or ".jpeg" or ".png")){
                if(extension!=".wav")Add("WAV   ·   Uncompressed audio",".wav");
                if(extension!=".mp3")Add("MP3   ·   Compressed audio",".mp3");
                if(extension==".mov")Add("MP4   ·   720p video",".mp4");
            }
            Format.SelectedIndex=0;
        }
        Origin.ToolTip=Origin.Text;
    }
    void Consent(object s,RoutedEventArgs e)=>Accept.IsEnabled=Rights.IsChecked==true;
    void Proceed(object s,RoutedEventArgs e){
        try{
            Warning.Text="";
            var note=initial with{Creator=Creator.Text.Trim(),License=License.Text.Trim(),Uses=Uses.Text.Trim()};
            note.Validate();
            if(download){
                if(Rights.IsChecked!=true||Format.SelectedIndex<0)return;
                var ext=extensions[Format.SelectedIndex];
                var picker=new SaveFileDialog{
                    Title="Save Media Hub file",FileName="Studio media"+ext,
                    Filter=$"Media (*{ext})|*{ext}",DefaultExt=ext,AddExtension=true,
                    AddToRecent=false,OverwritePrompt=false,RestoreDirectory=true
                };
#if STUDIO_TESTS
                ConfigurePicker?.Invoke(picker);
#endif
                if(picker.ShowDialog(this)!=true)return;
                var path=picker.FileName;
                Local.DirectoryFor(path);
                if(!path.EndsWith(ext,StringComparison.OrdinalIgnoreCase)||File.Exists(path)||Directory.Exists(path))
                    throw new IOException($"Choose a new filename ending in {ext}. Existing files are protected.");
                note=note with{Path=path};
            }
            Result=note;DialogResult=true;
        }catch(Exception ex){Warning.Text=ex.Message;Warning.BringIntoView();}
    }
#if STUDIO_TESTS
    internal Action<SaveFileDialog>? ConfigurePicker;
#endif
}
