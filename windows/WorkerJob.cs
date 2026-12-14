using System.Runtime.InteropServices;
using Microsoft.Win32.SafeHandles;

namespace NexCut;

// Windows x64 JOBOBJECT_EXTENDED_LIMIT_INFORMATION. Kill the child even on an editor crash.
sealed class WorkerJob : IDisposable
{
    [DllImport("kernel32",EntryPoint="CreateJobObjectW",SetLastError=true)]
    static extern SafeFileHandle CreateJobObject(IntPtr attributes,IntPtr name);
    [DllImport("kernel32",SetLastError=true)]
    static extern bool SetInformationJobObject(SafeFileHandle job,int cls,byte[] info,int size);
    [DllImport("kernel32",SetLastError=true)]
    static extern bool TerminateJobObject(SafeFileHandle job,uint code);
    internal readonly SafeFileHandle Handle=CreateJobObject(0,0);
    public WorkerJob()
    {
        byte[] limits=new byte[144];
        // ACTIVE_PROCESS | JOB_MEMORY | KILL_ON_JOB_CLOSE
        BitConverter.GetBytes(0x2208).CopyTo(limits,16);
        BitConverter.GetBytes(1).CopyTo(limits,40);
        BitConverter.GetBytes(4L<<30).CopyTo(limits,120);
        if(Handle.IsInvalid || !SetInformationJobObject(Handle,9,limits,limits.Length)){
            Handle.Dispose();
            throw new IOException("Could not isolate the media worker. Restart from a standard Windows session.");
        }
    }
    public void Stop()=>TerminateJobObject(Handle,1);
    public void Dispose()=>Handle.Dispose();
}
