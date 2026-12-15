#ifndef ReleaseTag
#define ReleaseTag "0.5.0-dev"
#endif
[Setup]
AppId=NexCutStudioLocalPreview
AppName=NexCut Studio Preview
AppVersion={#ReleaseTag}
DefaultDirName={localappdata}\Programs\NexCut Studio Preview
UninstallDisplayIcon={app}\NexCut.exe
SetupIconFile=NexCut.ico
PrivilegesRequired=lowest
ArchitecturesAllowed=x64os
ArchitecturesInstallIn64BitMode=x64os
MinVersion=10.0.22000
OutputDir={#Destination}
OutputBaseFilename=NexCut-Setup-{#ReleaseTag}-x64
Compression=lzma2/fast
SolidCompression=yes
WizardStyle=modern
DisableProgramGroupPage=yes
AllowNoIcons=yes
CloseApplications=no
RestartApplications=no
[Files]
Source: "{#Stage}\NexCut.exe"; DestDir: "{app}"; Flags: ignoreversion notimestamp
Source: "{#Stage}\tools\*"; DestDir: "{app}\tools"; Flags: ignoreversion notimestamp
Source: "{#Stage}\notices\*"; DestDir: "{app}\notices"; Flags: ignoreversion notimestamp
[Icons]
Name: "{autoprograms}\NexCut Studio Preview"; Filename: "{app}\NexCut.exe"
