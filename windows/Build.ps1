param(
    [Parameter(Mandatory)][string]$Media,
    [Parameter(Mandatory)][string]$Destination,
    [string]$Compiler,
    [string]$ReleaseTag='0.6.0-dev'
)
$ErrorActionPreference='Stop'
$env:DOTNET_CLI_TELEMETRY_OPTOUT='1'
$Media=(Resolve-Path -LiteralPath $Media).Path
$Destination=[IO.Path]::GetFullPath($Destination)
if ($ReleaseTag -notmatch '^\d+\.\d+\.\d+(-dev)?$') { throw 'Expected x.y.z or x.y.z-dev' }
$stage=Join-Path $Destination 'Cutvia-Windows'
$tools=Join-Path $stage 'tools'
$notices=Join-Path $stage 'notices'
$installer=Join-Path $Destination 'Cutvia-Studio-Setup.exe'
New-Item -ItemType Directory -Force $Destination,$tools,$notices | Out-Null
function Find-DotNetNotice([string]$Name){
    $roots=@()
    if($env:DOTNET_ROOT){$roots+=$env:DOTNET_ROOT}
    $cmd=Get-Command dotnet.exe -ErrorAction SilentlyContinue
    if(!$cmd){$cmd=Get-Command dotnet -ErrorAction SilentlyContinue}
    if($cmd){$roots+=(Split-Path $cmd.Source)}
    if($env:ProgramFiles){$roots+=(Join-Path $env:ProgramFiles 'dotnet')}
    foreach($root in $roots | Select-Object -Unique){
        $path=Join-Path $root $Name
        if(Test-Path -LiteralPath $path){return $path}
        $sdkRoot=Join-Path $root 'sdk'
        if(Test-Path -LiteralPath $sdkRoot){
            $nested=Get-ChildItem -LiteralPath $sdkRoot -Directory -ErrorAction SilentlyContinue |
                ForEach-Object { Join-Path $_.FullName $Name } |
                Where-Object { Test-Path -LiteralPath $_ } |
                Select-Object -First 1
            if($nested){return $nested}
        }
    }
    throw "Missing $Name next to the .NET SDK"
}
Push-Location $PSScriptRoot
try {
    $hashes=@{
        ffmpeg='ED8F66CB877087A96F5BBB40A2944F0E764F2AD8870D5CB647360D912E62BC07'
        ffprobe='DF0199F606FAA88E9AD192732A7C3987ACFB647663534C297772E17730611A08'
    }
    foreach($name in $hashes.Keys){
        $path=Join-Path $Media "bin\$name.exe"
        if((Get-FileHash -LiteralPath $path).Hash -ne $hashes[$name]){throw "Unrecognized $name"}
        Copy-Item -LiteralPath $path -Destination $tools
    }
    Copy-Item -LiteralPath "$Media\LICENSE" -Destination "$notices\FFmpeg-GPL.txt"
    Copy-Item -LiteralPath "$Media\README.txt" -Destination "$notices\FFmpeg-build.txt"
    Copy-Item -LiteralPath 'NOTICE.md','sbom.cdx.json','assets.json' -Destination $notices
    Copy-Item -LiteralPath (Find-DotNetNotice 'LICENSE.txt'),(Find-DotNetNotice 'ThirdPartyNotices.txt') -Destination $notices
    $properties=@('-r','win-x64','-p:SelfContained=true','-p:PublishSingleFile=true','-p:IncludeNativeLibrariesForSelfExtract=true','-p:EnableCompressionInSingleFile=true',"-p:Version=$ReleaseTag")
    $properties += "-p:NuGetLockFilePath=$PSScriptRoot\publish.lock.json"
    dotnet restore --locked-mode @properties
    if($LASTEXITCODE){throw 'Restore failed'}
    $packages=(Get-Content obj/project.assets.json -Raw | ConvertFrom-Json).packageFolders.PSObject.Properties.Name | Select-Object -First 1
    foreach($item in 'LICENSE.txt','NOTICE.txt'){
        Copy-Item -LiteralPath "$packages/microsoft.web.webview2/1.0.4314.35/$item" -Destination "$notices/WebView2-$item"
    }
    Copy-Item -LiteralPath AngleSharp-MIT.txt,'Fonts/Inter-OFL.txt','Fonts/Manrope-OFL.txt' -Destination $notices
    dotnet publish -c Release --no-restore @properties -o "$PSScriptRoot\out"
    if($LASTEXITCODE){throw 'Publish failed'}
    Copy-Item -LiteralPath "$PSScriptRoot\out\Cutvia.exe" -Destination $stage
    if($Compiler){
        if(!(Test-Path -LiteralPath $Compiler)){throw "Inno Setup compiler not found: $Compiler"}
        & $Compiler /Qp "/DStage=$stage" "/DDestination=$Destination" "/DReleaseTag=$ReleaseTag" Setup.iss
        if($LASTEXITCODE){throw 'Installer failed'}
        if(!(Test-Path -LiteralPath $installer)){throw 'Expected Cutvia-Studio-Setup.exe'}
        Get-FileHash -LiteralPath $installer
    }
    Get-FileHash "$stage\Cutvia.exe","$tools\*.exe"
} finally { Pop-Location }
