param([Parameter(Mandatory)][string]$Destination)
$ErrorActionPreference='Stop'
$stage=Join-Path (Resolve-Path -LiteralPath $Destination).Path 'Cutvia-Windows'
$app=Join-Path $stage 'Cutvia.exe'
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
"Verified $version staged application, tool hashes, notice presence and release input method checks"
