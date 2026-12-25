param(
    [Parameter(Mandatory)][string]$Destination,
    [switch]$RequireInstaller
)
$ErrorActionPreference='Stop'
$destinationPath=(Resolve-Path -LiteralPath $Destination).Path
$stage=Join-Path $destinationPath 'Cutvia-Windows'
$app=Join-Path $stage 'Cutvia.exe'
$installer=Join-Path $destinationPath 'Cutvia-Studio-Setup.exe'
$sbom=Get-Content -Raw -LiteralPath "$stage/notices/sbom.cdx.json" | ConvertFrom-Json
$version=$sbom.metadata.component.version
if((Get-Item -LiteralPath $app).VersionInfo.ProductVersion -ne $version){throw 'Application version mismatch'}
if((Get-FileHash -LiteralPath "$PSScriptRoot/out/Cutvia.exe").Hash -ne (Get-FileHash -LiteralPath $app).Hash){throw 'Staged application differs from publish output'}
foreach($name in 'FFmpeg','FFprobe'){
    $component=$sbom.components | Where-Object name -eq "$name Gyan essentials"
    $actual=(Get-FileHash -LiteralPath "$stage/tools/$name.exe").Hash
    if($actual -ne $component.hashes[0].content){throw "$name checksum mismatch"}
}
foreach($name in 'AngleSharp-MIT.txt','Inter-OFL.txt','Manrope-OFL.txt','WebView2-LICENSE.txt','WebView2-NOTICE.txt','NOTICE.md','LICENSE.txt','ThirdPartyNotices.txt','assets.json','FFmpeg-GPL.txt','FFmpeg-build.txt'){
    if(!(Get-Item -LiteralPath "$stage/notices/$name").Length){throw "Empty notice $name"}
}
# Check the freshly compiled publish input before another build can replace it.
$stream=[IO.File]::OpenRead("$PSScriptRoot/bin/Release/net10.0-windows/win-x64/Cutvia.dll")
try{
    $reader=[System.Reflection.PortableExecutable.PEReader]::new($stream)
    $md=[System.Reflection.Metadata.PEReaderExtensions]::GetMetadataReader($reader)
    if($md.GetAssemblyDefinition().Version.ToString(3) -ne ($version -split '-')[0]){throw 'Unexpected publish input version'}
    $methods=foreach($handle in $md.MethodDefinitions){$md.GetString($md.GetMethodDefinition($handle).Name)}
    foreach($name in 'ReviewMedia','Acquire','Visit','Proceed'){
        if($name -notin $methods){throw "Missing application method $name"}
    }
    foreach($name in 'CheckHub','ExerciseReview','LiveSearch','CheckCredits','TestWindow','Inspect','PostMessage','FindWindow'){
        if($name -in $methods){throw "Test method $name detected in publish input"}
    }
}finally{
    if($reader){$reader.Dispose()}
    $stream.Dispose()
}
$legacy=Get-ChildItem -LiteralPath $destinationPath -File -ErrorAction SilentlyContinue |
    Where-Object { $_.Name -like 'NexCut-*' }
if($legacy){throw "Unexpected legacy package name $($legacy[0].Name)"}
if($RequireInstaller -or (Test-Path -LiteralPath $installer)){
    if(!(Test-Path -LiteralPath $installer)){throw 'Missing Cutvia-Studio-Setup.exe'}
    $setup=Get-Item -LiteralPath $installer
    if($setup.Name -cne 'Cutvia-Studio-Setup.exe'){throw 'Installer file name must be Cutvia-Studio-Setup.exe'}
    if($setup.Length -lt 1MB){throw 'Installer is unexpectedly small'}
    $header=[IO.File]::ReadAllBytes($setup.FullName)[0..1]
    if($header[0] -ne 0x4D -or $header[1] -ne 0x5A){throw 'Installer is not a Windows executable'}
    $setupHash=(Get-FileHash -LiteralPath $setup.FullName).Hash
    $sums=Join-Path $destinationPath 'SHA256SUMS.txt'
    "$($setupHash.ToLower())  Cutvia-Studio-Setup.exe" | Set-Content -LiteralPath $sums -Encoding ascii
    "Verified installer $($setup.Name) $setupHash"
}
"Verified $version staged application, tool hashes, notice presence and release input method checks"
