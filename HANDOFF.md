# NexCut development handoff

For Studio 0.5.0-dev use Windows 11 x64, PowerShell 7 and the inputs below. Use separate clean output directories per build. Verify the stage before rebuilding the test target. The F1 panel lists editor shortcuts and Escape closes it. For Android, start at [NexCut Mobile](docs/android/README.md). For the static site, serve only site/ and check all local links. Public publishing, signing and hosted automation require separate authorization.
## Reproduce in PowerShell 7

Start in the supplied repository root. SDK and verified tool directories on this PC are in the sibling work area. No machine-wide SDK setup required.

    $w=Read-Host "Folder containing dot, media and inno"
    $env:DOTNET_ROOT="$w\dot"
    $env:Path="$w\dot;$env:Path"
    $env:DOTNET_CLI_TELEMETRY_OPTOUT='1'
    $env:DOTNET_CLI_HOME="$w\home"
    $env:NUGET_PACKAGES="$w\packages"
    Set-Location windows
    .\Test.ps1 -Media "$w\media" -Run "$w\run-$([guid]::NewGuid())"
    .\Build.ps1 -Media "$w\media" -Destination "$w\local-package" -Compiler "$w\inno\ISCC.exe"

    .\VerifyRelease.ps1 -Destination "$w\local-package" -RequireInstaller

The test script terminates only its own test editor after a ready marker. Keep the disposable run directory for evidence. The build script stages a self-contained portable folder. Omit Compiler for a portable-only build. Test and publish use separate lockfiles. Restore may contact NuGet. No pipeline was enabled.

## Pinned inputs

- [Microsoft SDK](https://dotnet.microsoft.com/en-us/download/dotnet/10.0) win-x64 10.0.405 ZIP verified against Microsoft release metadata SHA-512 0F6F74B00A3A610520F722AE54EF00FDD5039DF797EAE23F42ED705A0D7D156759CA4AEDBF888F5039D60D75E9A547E330E03E3F73A567A06C519FB09237C282. Use the extracted root as DOTNET_ROOT.
- [Gyan release ZIP](https://github.com/GyanD/codexffmpeg/releases/download/9.1/ffmpeg-9.1-essentials_build.zip) SHA-256 B9BBBB3ACECE000CBEEC994F856649354E52C773807841E78908374B24D658FD. Extract the folder containing bin, LICENSE and README.txt. This independent Windows build is linked from [FFmpeg downloads](https://ffmpeg.org/download.html). Inspect windows/NOTICE.md before any distribution.
- [Inno Setup](https://jrsoftware.org/isdl.php) 7.1.1 x64 installer signed by Pyrsys B.V., SHA-256 8A5A6711C3766A6E5FB74F280BA0E3551E719CE94538D901FDBD1F8F9920B3F0. Installed for this Windows user in work\inno. Keep this compiler available for future packages. No Visual Studio installation required.

The first desktop ADR is docs/ADR-Windows.md. Next prioritize the W1 hardening list in ROADMAP.md. No cloud publishing, API keys or remote dependencies in the local workflow.
