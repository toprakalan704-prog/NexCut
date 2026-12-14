using Microsoft.Win32.SafeHandles;
using System.IO.Pipes;
using System.Runtime.InteropServices;
using System.Security.Principal;
using System.Text;
namespace NexCut;

// Windows 11 x64. Only the three standard handles cross this process boundary.
internal static class MediaWorker
{
    [StructLayout(LayoutKind.Explicit,Size=112)]
    struct StartupEx {
        [FieldOffset(0)] public uint Size;
        [FieldOffset(16)] public nint Desktop;
        [FieldOffset(60)] public uint Flags;
        [FieldOffset(80)] public nint Input;
        [FieldOffset(88)] public nint Output;
        [FieldOffset(96)] public nint Error;
        [FieldOffset(104)] public nint Attributes;
    }
    [StructLayout(LayoutKind.Sequential)]
    struct ProcessInfo { public nint Process,Thread; public uint Id,ThreadId; }
    [StructLayout(LayoutKind.Sequential)]
    struct SidEntry { public nint Sid; public uint Attributes; }

    [DllImport("advapi32",SetLastError=true)]
    static extern bool CreateRestrictedToken(SafeAccessTokenHandle original,uint flags,int disable,nint disabled,int remove,nint privileges,int count,nint only,out SafeAccessTokenHandle token);
    [DllImport("advapi32",SetLastError=true,CharSet=CharSet.Unicode)]
    static extern bool CreateProcessAsUserW(SafeAccessTokenHandle token,string exe,StringBuilder cmd,nint pa,nint ta,bool inherit,uint flags,string env,string cwd,ref StartupEx start,out ProcessInfo info);
    [DllImport("kernel32",SetLastError=true)]
    static extern bool InitializeProcThreadAttributeList(nint list,int count,int flags,ref nuint size);
    [DllImport("kernel32",SetLastError=true)]
    static extern bool UpdateProcThreadAttribute(nint list,uint flags,nuint attribute,nint values,nuint size,nint previous,nint result);
    [DllImport("kernel32")] static extern void DeleteProcThreadAttributeList(nint list);
    [DllImport("kernel32")] static extern uint WaitForSingleObject(SafeProcessHandle handle,uint timeout);
    [DllImport("kernel32")] static extern bool GetExitCodeProcess(SafeProcessHandle handle,out uint code);
    static IOException Failed(string step)=>new($"Cannot start restricted media worker ({step}, Windows {Marshal.GetLastWin32Error()}).");

    [DllImport("advapi32",SetLastError=true)]
    static extern bool SetTokenInformation(SafeAccessTokenHandle token,int cls,ref SidEntry label,int size);
    static SafeAccessTokenHandle Restrict(){
        using var user=WindowsIdentity.GetCurrent(TokenAccessLevels.Duplicate|TokenAccessLevels.Query|TokenAccessLevels.AssignPrimary|TokenAccessLevels.AdjustDefault);
        // DISABLE_MAX_PRIVILEGE. TokenIntegrityLevel (25) enforces low integrity.
        if(!CreateRestrictedToken(user.AccessToken,1,0,0,0,0,0,0,out var token))throw Failed("token");
        var sid=new SecurityIdentifier("S-1-16-4096");
        var bytes=new byte[sid.BinaryLength];
        sid.GetBinaryForm(bytes,0);
        var memory=Marshal.AllocHGlobal(bytes.Length);
        try {
            Marshal.Copy(bytes,0,memory,bytes.Length);
            var label=new SidEntry{Sid=memory,Attributes=0x20};
            if(!SetTokenInformation(token,25,ref label,Marshal.SizeOf<SidEntry>()+bytes.Length))throw Failed("low integrity");
            return token;
        }catch{token.Dispose();throw;}
        finally{Marshal.FreeHGlobal(memory);}
    }
    [DllImport("advapi32",SetLastError=true,CharSet=CharSet.Unicode)]
    static extern bool ConvertStringSecurityDescriptorToSecurityDescriptorW(string sddl,uint revision,out nint descriptor,nint size);
    [DllImport("kernel32")] static extern nint LocalFree(nint block);
    static nint Descriptor(string sddl){
        if(!ConvertStringSecurityDescriptorToSecurityDescriptorW(sddl,1,out var sd,0))throw Failed("descriptor");
        return sd;
    }
    [DllImport("kernel32",SetLastError=true,CharSet=CharSet.Unicode)]
    static extern SafeFileHandle CreateFileW(string path,uint access,uint share,nint attributes,uint creation,uint flags,nint template);
    [DllImport("advapi32",SetLastError=true)]
    static extern bool SetKernelObjectSecurity(SafeFileHandle file,uint info,nint sd);
    static void Label(SafeFileHandle file,bool low){
        var sd=Descriptor(low?"S:(ML;;NW;;;LW)":"S:(ML;;NW;;;ME)");
        try{
            if(!SetKernelObjectSecurity(file,0x10,sd))throw Failed("staging label");
        }finally{LocalFree(sd);}
    }
    [StructLayout(LayoutKind.Sequential)]
    struct SecurityAttributes { public int Size; public nint Descriptor; public int Inherit; }
    [DllImport("user32",CharSet=CharSet.Unicode,SetLastError=true)]
    static extern nint CreateDesktopW(string name,nint device,nint mode,uint flags,uint access,ref SecurityAttributes security);
    [DllImport("user32")] static extern bool CloseDesktop(nint desktop);
    sealed class WorkerDesktop : IDisposable {
        readonly nint handle;
        public readonly nint Name;
        public WorkerDesktop(){
            var name="NexCut-"+Guid.NewGuid().ToString("N");
            using var user=WindowsIdentity.GetCurrent();
            var sa=new SecurityAttributes{Size=Marshal.SizeOf<SecurityAttributes>(),Descriptor=Descriptor($"D:P(A;;GA;;;{user.User})S:(ML;;NW;;;LW)")};
            try{
                handle=CreateDesktopW(name,0,0,0,0x1FF,ref sa);
                if(handle==0)throw Failed("desktop");
            }finally{LocalFree(sa.Descriptor);}
            Name=Marshal.StringToHGlobalUni(@"WinSta0\"+name);
        }
        public void Dispose(){CloseDesktop(handle);Marshal.FreeHGlobal(Name);}
    }
    static string Quote(string value){
        if(value.Contains('\0')||value.Contains('"'))throw new InvalidDataException("Invalid worker argument.");
        int suffix=value.Length-value.TrimEnd('\\').Length;
        return "\""+value+new string('\\',suffix)+"\"";
    }
    static SafeProcessHandle Launch(nint desktop,string exe,List<string> args,string cwd,WorkerJob job,SafeAccessTokenHandle token,
        AnonymousPipeServerStream input,AnonymousPipeServerStream output,AnonymousPipeServerStream error){
        nuint size=0;
        InitializeProcThreadAttributeList(0,2,0,ref size);
        var list=Marshal.AllocHGlobal(checked((int)size));
        var data=Marshal.AllocHGlobal(32);
        bool initialized=false;
        try{
            initialized=InitializeProcThreadAttributeList(list,2,0,ref size);
            if(!initialized)throw Failed("attributes");
            var start=new StartupEx{Desktop=desktop,Size=112,Flags=0x100,Attributes=list,
                Input=input.ClientSafePipeHandle.DangerousGetHandle(),Output=output.ClientSafePipeHandle.DangerousGetHandle(),
                Error=error.ClientSafePipeHandle.DangerousGetHandle()};
            Marshal.WriteIntPtr(data,0,start.Input);Marshal.WriteIntPtr(data,8,start.Output);
            Marshal.WriteIntPtr(data,16,start.Error);Marshal.WriteIntPtr(data,24,job.Handle.DangerousGetHandle());
            // PROC_THREAD_ATTRIBUTE_HANDLE_LIST and PROC_THREAD_ATTRIBUTE_JOB_LIST
            if(!UpdateProcThreadAttribute(list,0,0x20002,data,24,0,0)||
               !UpdateProcThreadAttribute(list,0,0x2000D,data+24,8,0,0))throw Failed("job or pipe list");
            var cmd=new StringBuilder(Quote(exe)+" "+string.Join(" ",args.Select(Quote)));
            string windows=Environment.GetFolderPath(Environment.SpecialFolder.Windows);
            string env=$"PATH={Environment.SystemDirectory}\0SystemRoot={windows}\0TEMP={cwd}\0TMP={cwd}\0WINDIR={windows}\0\0";
            // CREATE_NO_WINDOW | EXTENDED_STARTUPINFO_PRESENT | CREATE_UNICODE_ENVIRONMENT
            if(!CreateProcessAsUserW(token,exe,cmd,0,0,true,0x08080400,env,cwd,ref start,out var pi))throw Failed("launch");
            using var thread=new SafeFileHandle(pi.Thread,true);
            return new SafeProcessHandle(pi.Process,true);
        }finally{
            if(initialized)DeleteProcThreadAttributeList(list);
            Marshal.FreeHGlobal(data);Marshal.FreeHGlobal(list);
        }
    }
    internal static string Drain(Stream stream,Action<string>? progress){
        using var reader=new StreamReader(stream,Encoding.UTF8,false,4096,true);
        var text=new StringBuilder();
        char[] chunk=new char[4096];
        bool discard=false;
        int n;
        while((n=reader.Read(chunk,0,chunk.Length))>0){
            if(progress==null){
                text.Append(chunk,0,Math.Min(n,65536-text.Length));continue;
            }
            for(int i=0;i<n;i++){
                char c=chunk[i];
                if(c=='\n'||c=='\r'){
                    if(!discard&&text.Length>0)progress(text.ToString());
                    text.Clear();discard=false;
                }else if(text.Length<4096)text.Append(c);
                else discard=true;
            }
        }
        return progress==null?text.ToString():"";
    }
    internal static async Task<string> Run(string exe,List<string> args,string cwd,CancellationToken ct,int seconds,Action<string>? progress,string? outputPath,Action? onCreated=null){
        ct.ThrowIfCancellationRequested();
        using var token=Restrict();
        using var job=new WorkerJob();
        using var input=new AnonymousPipeServerStream(PipeDirection.Out,HandleInheritability.Inheritable);
        using var stdout=new AnonymousPipeServerStream(PipeDirection.In,HandleInheritability.Inheritable);
        using var stderr=new AnonymousPipeServerStream(PipeDirection.In,HandleInheritability.Inheritable);
        using var timer=CancellationTokenSource.CreateLinkedTokenSource(ct);
        timer.CancelAfter(TimeSpan.FromSeconds(seconds));
        SafeFileHandle? stage=null;
        try{
            if(outputPath!=null){
                if(args.Count<2||args[^1]!=outputPath||args[^2]!="-n"||!Path.GetFileName(outputPath).StartsWith(".nexcut-"))
                    throw new InvalidDataException("Expected private staging file.");
                if(!string.Equals(new DriveInfo(outputPath[..3]).DriveFormat,"NTFS",StringComparison.OrdinalIgnoreCase))
                    throw new IOException("Export to a local NTFS drive first, then copy the finished file.");
                // WRITE_OWNER, share read/write but deny removal while encoding.
                stage=CreateFileW(outputPath,0x80000,3,0,1,0x80,0);
                if(stage.IsInvalid)throw Failed("create staging file");
                onCreated?.Invoke();
                Label(stage,true);
                args=[..args];
                args[^2]="-y";
            }
            timer.Token.ThrowIfCancellationRequested();
            using var desktop=new WorkerDesktop();
            using var process=Launch(desktop.Name,exe,args,cwd,job,token,input,stdout,stderr);
            input.DisposeLocalCopyOfClientHandle();input.Dispose();
            stdout.DisposeLocalCopyOfClientHandle();stderr.DisposeLocalCopyOfClientHandle();
            using var cancel=timer.Token.Register(job.Stop);
            var results=await Task.WhenAll(Task.Run(()=>Drain(stdout,progress)),Task.Run(()=>Drain(stderr,null))).ConfigureAwait(false);
            if(WaitForSingleObject(process,5000)!=0||!GetExitCodeProcess(process,out uint code))
                throw new IOException("Media worker did not finish.");
            ct.ThrowIfCancellationRequested();
            if(timer.IsCancellationRequested)throw new TimeoutException("Media operation timed out. Try a shorter clip.");
            if(code!=0)throw new IOException($"Media processing failed ({code:X8}). Check codec and disk space. "+results[1][..Math.Min(390,results[1].Length)]);
            return results[0];
        }finally{
            if(stage!=null){
                using(stage)if(!stage.IsInvalid)Label(stage,false);
            }
        }
    }
}
