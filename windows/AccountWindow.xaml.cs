using System.Text.Json;
using System.Windows;
using System.Windows.Controls;
using Microsoft.Win32;
namespace NexCut;

public partial class AccountWindow:Window
{
    readonly AccountService account=new();
    readonly CancellationTokenSource stop=new();
    readonly Project project;
    CancellationTokenSource? action;

    public AccountWindow(Project open,string name){
        InitializeComponent();
        project=open;
        NameBox.Text=name;ServerBox.Text=account.Server;
        Refresh();
        Loaded+=async (_,_)=>{if(account.Server!="")await Run(async ct=>{
            await account.Connect(account.Server,ct);
            if(account.Email!=null)Show(await account.Projects(ct));
            return $"{account.Computer} is on.";
        });};
    }

    async Task Run(Func<CancellationToken,Task<string>> work){
        if(action!=null)return;
        using var current=action=CancellationTokenSource.CreateLinkedTokenSource(stop.Token);
        Busy.Visibility=Visibility.Visible;Message.Text="";
        ServerPart.IsEnabled=SignInPart.IsEnabled=SignedInPart.IsEnabled=false;
        try{Message.Text=await work(current.Token);}
        catch(OperationCanceledException){}
        catch(Exception e) when(e is CloudException or IOException or InvalidDataException or UnauthorizedAccessException){Message.Text=e.Message;}
        finally{
            action=null;
            if(!stop.IsCancellationRequested){Busy.Visibility=Visibility.Collapsed;ServerPart.IsEnabled=SignInPart.IsEnabled=SignedInPart.IsEnabled=true;Refresh();}
        }
    }
    static Visibility On(bool show)=>show?Visibility.Visible:Visibility.Collapsed;
    void Refresh(){
        bool signedIn=account.Email!=null;
        ServerPart.Visibility=On(!signedIn);
        SignInPart.Visibility=On(!signedIn&&account.Ways.Length>0);
        SignedInPart.Visibility=On(signedIn);
        GoogleButton.Visibility=On(account.Ways.Contains("google"));
        MicrosoftButton.Visibility=On(account.Ways.Contains("microsoft"));
        EmailPart.Visibility=On(account.Ways.Contains("email"));
        EmailLabel.Text=account.Email??"";
        BackUpButton.IsEnabled=project.Bin.Length>0;
        RestoreButton.IsEnabled=RemoveButton.IsEnabled=List.SelectedItem!=null;
    }
    void Show(List<CloudProject> projects){
        List.ItemsSource=projects;
        ListLabel.Text=projects.Count==0?"No projects backed up yet":$"Backed up · {projects.Count}";
    }
    void Picked(object s,SelectionChangedEventArgs e)=>Refresh();

    async void Connect(object s,RoutedEventArgs e)=>await Run(async ct=>{
        await account.Connect(ServerBox.Text,ct);
        return account.Ways.Length==0?"Connected, but no sign-in is set up on this server yet.":$"{account.Computer} is on. Choose how to sign in.";
    });
    Task Browser(string provider)=>Run(async ct=>{
        Message.Text="Continue in your browser…";
        await account.SignIn(provider,ct);
        Activate();
        Show(await account.Projects(ct));
        return "Signed in.";
    });
    async void SignInGoogle(object s,RoutedEventArgs e)=>await Browser("google");
    async void SignInMicrosoft(object s,RoutedEventArgs e)=>await Browser("microsoft");
    async void SendCode(object s,RoutedEventArgs e)=>await Run(async ct=>{
        await account.SendCode(EmailBox.Text,ct);
        CodePart.Visibility=Visibility.Visible;CodeBox.Clear();
        return "If this address is invited, a 6-digit code is on its way.";
    });
    async void VerifyCode(object s,RoutedEventArgs e)=>await Run(async ct=>{
        await account.VerifyCode(EmailBox.Text,CodeBox.Text,ct);
        CodePart.Visibility=Visibility.Collapsed;
        Show(await account.Projects(ct));
        return "Signed in.";
    });
    async void BackUp(object s,RoutedEventArgs e)=>await Run(async ct=>{
        var name=NameBox.Text.Trim();
        if(name.Length==0||name.Any(char.IsControl))throw new CloudException("Give the project a name.");
        project.Check();
        Show(await account.Save(name,JsonSerializer.Serialize(project),ct));
        return $"Backed up “{name}” to {account.Computer}.";
    });
    async void Restore(object s,RoutedEventArgs e)=>await Run(async ct=>{
        if(List.SelectedItem is not CloudProject item)return "";
        var safe=string.Concat(item.Name.Split(Path.GetInvalidFileNameChars()));
        var dialog=new SaveFileDialog{Filter="Cutvia project|*.nexcut",FileName=(safe.Length==0?"Project":safe)+".nexcut"};
        if(dialog.ShowDialog(this)!=true)return "";
        await Local.SaveText(item.Json,dialog.FileName,ct);
        return "Saved. Open it from File › Open project. Missing media can be located there.";
    });
    async void RemoveOne(object s,RoutedEventArgs e){
        if(List.SelectedItem is not CloudProject item)return;
        if(MessageBox.Show(this,$"Remove “{item.Name}” from your home cloud? Files on this PC stay.","Cutvia Studio",MessageBoxButton.OKCancel,MessageBoxImage.Question,MessageBoxResult.Cancel)!=MessageBoxResult.OK)return;
        await Run(async ct=>{Show(await account.Remove(item.Name,ct));return "Removed.";});
    }
    async void DeleteAll(object s,RoutedEventArgs e){
        if(MessageBox.Show(this,"Delete every Cutvia Studio project from your home cloud and sign out? This can't be undone. Files on this PC stay.",
            "Delete cloud data?",MessageBoxButton.OKCancel,MessageBoxImage.Warning,MessageBoxResult.Cancel)!=MessageBoxResult.OK)return;
        await Run(async ct=>{await account.DeleteData(ct);Show([]);return "Your cloud data is deleted.";});
    }
    async void SignOut(object s,RoutedEventArgs e)=>await Run(async ct=>{await account.SignOut(ct);Show([]);return "Signed out.";});
    void CloseWindow(object s,RoutedEventArgs e)=>Close();
    void Leaving(object? s,System.ComponentModel.CancelEventArgs e){stop.Cancel();account.Dispose();}
}
