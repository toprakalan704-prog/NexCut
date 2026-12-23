#ifndef ReleaseTag
#define ReleaseTag "0.6.0-dev"
#endif
[Setup]
; Unchanged so an older NexCut install is upgraded in place.
AppId=NexCutStudioLocalPreview
AppName=Cutvia Studio
AppVersion={#ReleaseTag}
DefaultDirName={localappdata}\Programs\Cutvia Studio
UninstallDisplayIcon={app}\Cutvia.exe
SetupIconFile=Cutvia.ico
PrivilegesRequired=lowest
ArchitecturesAllowed=x64os
ArchitecturesInstallIn64BitMode=x64os
; Windows 11 version 26H2
MinVersion=10.0.26300
OutputDir={#Destination}
OutputBaseFilename=Cutvia-Setup-{#ReleaseTag}-x64
Compression=lzma2/fast
SolidCompression=yes
WizardStyle=modern
DisableProgramGroupPage=yes
AllowNoIcons=yes
CloseApplications=no
RestartApplications=no
[InstallDelete]
Type: files; Name: "{app}\NexCut.exe"
Type: files; Name: "{autoprograms}\NexCut Studio Preview.lnk"
[Files]
Source: "{#Stage}\Cutvia.exe"; DestDir: "{app}"; Flags: ignoreversion notimestamp
Source: "{#Stage}\tools\*"; DestDir: "{app}\tools"; Flags: ignoreversion notimestamp
Source: "{#Stage}\notices\*"; DestDir: "{app}\notices"; Flags: ignoreversion notimestamp
[Icons]
Name: "{autoprograms}\Cutvia Studio"; Filename: "{app}\Cutvia.exe"
