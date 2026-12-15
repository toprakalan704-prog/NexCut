using System.Windows;
namespace NexCut;

public partial class AccountWindow:Window
{
    readonly AccountService account=new();
    readonly CancellationTokenSource stop=new();

    public AccountWindow(){
        InitializeComponent();
        Loaded+=async (_,_)=>{
            if(!account.Configured){
                Intro.Text="Sign-in isn't set up in this build. Everything else works as usual.";
                SignInButton.IsEnabled=false;return;
            }
            await Run(async()=>{await account.Restore(stop.Token);return null;});
        };
    }

    async Task Run(Func<Task<string?>> action){
        Busy.Visibility=Visibility.Visible;Message.Text="";
        SignInButton.IsEnabled=SignOutButton.IsEnabled=DeleteButton.IsEnabled=false;
        try{Message.Text=await action()??"";}
        catch(OperationCanceledException){}
        finally{
            if(!stop.IsCancellationRequested){Busy.Visibility=Visibility.Collapsed;Refresh();}
        }
    }

    void Refresh(){
        var user=account.User;
        SignedIn.Visibility=user==null?Visibility.Collapsed:Visibility.Visible;
        NameLabel.Text=user?.Name??"";NameLabel.Visibility=user?.Name==null?Visibility.Collapsed:Visibility.Visible;
        EmailLabel.Text=user?.Email??"";
        SignInButton.Visibility=user==null?Visibility.Visible:Visibility.Collapsed;
        SignOutButton.Visibility=DeleteButton.Visibility=user==null?Visibility.Collapsed:Visibility.Visible;
        SignInButton.IsEnabled=account.Configured;SignOutButton.IsEnabled=DeleteButton.IsEnabled=true;
    }

    async void SignIn(object s,RoutedEventArgs e){
        Message.Text="Continue in your browser…";
        await Run(()=>account.SignIn(stop.Token));
        if(account.User!=null){Message.Text="Signed in.";Activate();}
    }
    async void SignOut(object s,RoutedEventArgs e){
        await Run(async()=>{await account.SignOut(stop.Token);return "Signed out.";});
    }
    async void Delete(object s,RoutedEventArgs e){
        var answer=MessageBox.Show(this,
            "This permanently deletes your NexCut account and the data stored with it (your Google name, email and avatar link). It can't be undone.\n\nYour projects and media stay on this PC.",
            "Delete your account?",MessageBoxButton.OKCancel,MessageBoxImage.Warning,MessageBoxResult.Cancel);
        if(answer!=MessageBoxResult.OK)return;
        await Run(async()=>await account.DeleteAccount(stop.Token)??"Account deleted.");
    }
    void CloseWindow(object s,RoutedEventArgs e)=>Close();
    void Leaving(object? s,System.ComponentModel.CancelEventArgs e){stop.Cancel();account.Dispose();}
}
