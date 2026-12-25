# Inspect a standalone APK. The default gate requires a known production certificate.
[CmdletBinding(DefaultParameterSetName='Signed')]
param(
    [Parameter(Mandatory)][string]$Apk,
    [Parameter(Mandatory,ParameterSetName='Signed')]
    [ValidatePattern('^[a-fA-F0-9]{64}$')][string]$CertificateSha256,
    [Parameter(ParameterSetName='Signed')]
    [ValidatePattern('^[a-fA-F0-9]{64}$')][string]$ExpectedFileSha256,
    [Parameter(Mandatory,ParameterSetName='Inspect')][switch]$InspectUnsigned
)
$ErrorActionPreference='Stop'
$apkPath=(Resolve-Path -LiteralPath $Apk).Path
if([IO.Path]::GetExtension($apkPath) -ne '.apk'){throw 'Expected a standalone APK'}
$sdk=if($env:ANDROID_HOME){$env:ANDROID_HOME}else{Join-Path $env:LOCALAPPDATA 'Android/Sdk'}
$toolsDir=Join-Path $sdk 'build-tools'
$tools=(Get-ChildItem -LiteralPath $toolsDir -Directory | Sort-Object Name -Descending | Select-Object -First 1).FullName
if(!$tools){throw 'Install Android SDK Build-Tools or set ANDROID_HOME.'}
$meta= & "$tools/aapt.exe" dump badging $apkPath
if($LASTEXITCODE){throw 'Cannot inspect APK'}
$info=$meta -join "`n"
if($info -match 'application-debuggable'){throw 'Debug APK rejected'}
if($info -notmatch "(?m)^package: name='dev\.nexcut\.studio' versionCode='(\d+)' versionName='([^']+)'"){throw 'Unexpected package'}
$code=[int]$Matches[1]
$version=$Matches[2]
$gradle=Get-Content -LiteralPath "$PSScriptRoot/app/build.gradle" -Raw
if(!$gradle.Contains("versionName '$version'") -or $gradle -notmatch "(?m)^\s*versionCode\s+$code\s*$"){throw 'Version differs from source'}
foreach($field in "sdkVersion:'37'","targetSdkVersion:'37'","application-label:'Cutvia'"){
    if($field -notin $meta){throw "Unexpected manifest field. Expected $field"}
}
$abiLine=@($meta | Where-Object {$_ -like 'native-code:*'})
$expectedAbis=@('arm64-v8a','armeabi-v7a','x86','x86_64')
if($abiLine.Count -ne 1){throw 'Missing or ambiguous native architecture list'}
$abis=@([regex]::Matches($abiLine[0],"'([^']+)'") | ForEach-Object {$_.Groups[1].Value})
if($abis.Count -ne $expectedAbis.Count -or (Compare-Object $abis $expectedAbis -CaseSensitive)){
    throw 'Unexpected native architectures for the standalone APK'
}
$fileHash=(Get-FileHash -LiteralPath $apkPath -Algorithm SHA256).Hash
if($ExpectedFileSha256 -and $fileHash -ne $ExpectedFileSha256){throw 'APK file checksum mismatch'}
$permissions= & "$tools/aapt.exe" dump permissions $apkPath
if($LASTEXITCODE){throw 'Cannot inspect permissions'}
foreach($line in $permissions){
    if($line -match '^uses-permission' -and $line -notmatch "^uses-permission: name='(android\.permission\.INTERNET|dev\.nexcut\.studio\.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION)'$"){
        throw "Permission review required. $line"
    }
}
& "$tools/zipalign.exe" -c -P 16 4 $apkPath
if($LASTEXITCODE){throw 'ZIP alignment failed'}
$state='INSPECTION ONLY - no signature assurance'
if($PSCmdlet.ParameterSetName -eq 'Signed'){
    $report=(& "$tools/apksigner.bat" verify --verbose --print-certs $apkPath) -join "`n"
    if($LASTEXITCODE -or $report -notmatch 'Verified using v2 scheme .*: true'){throw 'Missing valid v2 signature'}
    if($report -match 'CN=Android Debug' -or $report -notmatch '(?m)^Number of signers: 1$'){throw 'Unexpected signing identity'}
    if($report -notmatch '(?m)^Signer #1 certificate SHA-256 digest: ([0-9a-f]{64})$' -or $Matches[1] -ne $CertificateSha256){throw 'Production certificate mismatch'}
    $state='Signature verified against supplied fingerprint. Device and publication review still required.'
}
[ordered]@{
    status=$state; applicationId='dev.nexcut.studio'; version=$version; versionCode=$code
    minimumApi=37; targetApi=37; bytes=(Get-Item -LiteralPath $apkPath).Length
    sha256=$fileHash; fileHashCompared=[bool]$ExpectedFileSha256
    certificateSha256=$CertificateSha256; permissions=@($permissions)
    nativeCode=$abiLine
} | ConvertTo-Json -Depth 4
