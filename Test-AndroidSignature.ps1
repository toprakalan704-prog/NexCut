# Local regression test only. No production credentials or release outputs.
[CmdletBinding()]
param([string]$Apk="$PSScriptRoot/app/build/outputs/apk/release/app-release-unsigned.apk")
$ErrorActionPreference='Stop'
$inputApk=(Resolve-Path -LiteralPath $Apk).Path
$tools=(Get-ChildItem -LiteralPath (Join-Path $env:ANDROID_HOME 'build-tools') -Directory | Sort-Object Name -Descending | Select-Object -First 1).FullName
if(!$tools){throw 'Install Android SDK Build-Tools or set ANDROID_HOME.'}
$keytool=Join-Path $env:JAVA_HOME 'bin/keytool.exe'
$check=Join-Path $PSScriptRoot 'Check-AndroidRelease.ps1'
$null=& $check -Apk $inputApk -InspectUnsigned
$folder=New-Item -ItemType Directory -Path (Join-Path ([IO.Path]::GetTempPath()) ("nexcut-test-"+[guid]::NewGuid()))
$store=Join-Path $folder 'temporary.p12'
$cert=Join-Path $folder 'temporary.der'
$sample=Join-Path $folder 'test-only.apk'
$prior=$env:NEXCUT_TEST_SECRET
try {
    $env:NEXCUT_TEST_SECRET=[guid]::NewGuid().ToString('N')
    & $keytool -genkeypair -alias disposable -storetype PKCS12 -keystore $store -storepass:env NEXCUT_TEST_SECRET -keyalg RSA -keysize 2048 -validity 1 -dname 'CN=Disposable Test Only'
    if($LASTEXITCODE){throw 'Test key generation failed'}
    & $keytool -exportcert -alias disposable -keystore $store -storepass:env NEXCUT_TEST_SECRET -file $cert
    if($LASTEXITCODE){throw 'Certificate export failed'}
    $pin=(Get-FileHash $cert -Algorithm SHA256).Hash
    & "$tools/apksigner.bat" sign --ks $store --ks-pass env:NEXCUT_TEST_SECRET --v4-signing-enabled false --out $sample $inputApk
    if($LASTEXITCODE){throw 'Fixture signing failed'}
    $result=(& $check -Apk $sample -CertificateSha256 $pin) | ConvertFrom-Json
    if($result.certificateSha256 -ne $pin -or $result.status -notlike 'Signature verified*'){throw 'Valid test certificate failed'}
    'PASS matching test certificate'
    try {
        $null=& $check -Apk $sample -CertificateSha256 ('0'*64)
        throw 'Wrong fingerprint accepted'
    } catch {
        if($_.Exception.Message -ne 'Production certificate mismatch'){throw}
        'PASS rejected wrong certificate'
    }
    $copyCheck=(& $check -Apk $sample -CertificateSha256 $pin -ExpectedFileSha256 $result.sha256) | ConvertFrom-Json
    if(!$copyCheck.fileHashCompared){throw 'File checksum not checked'}
    'PASS matching file checksum'
    try {
        $null=& $check -Apk $sample -CertificateSha256 $pin -ExpectedFileSha256 ('0'*64)
        throw 'Wrong file checksum accepted'
    } catch {
        if($_.Exception.Message -ne 'APK file checksum mismatch'){throw}
        'PASS rejected wrong file checksum with correct certificate'
    }
    $bytes=[IO.File]::ReadAllBytes($sample)
    $offset=[int]($bytes.Length/2)
    $bytes[$offset]=$bytes[$offset] -bxor 1
    [IO.File]::WriteAllBytes($sample,$bytes)
    try {
        $null=& $check -Apk $sample -CertificateSha256 $pin 2>$null
        throw 'Modified test file accepted'
    } catch {
        if($_.Exception.Message -notmatch 'Missing valid v2 signature|DOES NOT VERIFY|digest mismatch'){throw}
        'PASS rejected modified file'
    }
} finally {
    $env:NEXCUT_TEST_SECRET=$prior
    foreach($file in $store,$cert,$sample){
        if(Test-Path -LiteralPath $file){Remove-Item -LiteralPath $file -Force}
    }
    Remove-Item -LiteralPath $folder.FullName
}
