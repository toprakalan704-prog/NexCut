param(
    [Parameter(Mandatory)][string[]]$Path
)
$ErrorActionPreference='Stop'
$pfx64=$env:WINDOWS_CERTIFICATE_BASE64
$password=$env:WINDOWS_CERTIFICATE_PASSWORD
if(!$pfx64 -or !$password){
    'WINDOWS_CERTIFICATE_BASE64 and WINDOWS_CERTIFICATE_PASSWORD are absent; leaving an unsigned test build.'
    return
}
$signtool=Get-Command signtool.exe -ErrorAction SilentlyContinue
if(!$signtool){
    $kits=Join-Path ${env:ProgramFiles(x86)} 'Windows Kits\10\bin'
    $found=Get-ChildItem -LiteralPath $kits -Recurse -Filter signtool.exe -ErrorAction SilentlyContinue |
        Where-Object { $_.Directory.Name -eq 'x64' } |
        Select-Object -Last 1
    if(!$found){throw 'signtool.exe is required when a signing certificate is configured'}
    $signtool=$found
} else { $signtool=$signtool.Source }
$pfx=Join-Path ([IO.Path]::GetTempPath()) ("cutvia-sign-"+[guid]::NewGuid().ToString('N')+'.pfx')
try{
    [IO.File]::WriteAllBytes($pfx,[Convert]::FromBase64String($pfx64))
    $timestamp=if($env:WINDOWS_TIMESTAMP_URL){$env:WINDOWS_TIMESTAMP_URL}else{'http://timestamp.digicert.com'}
    foreach($file in $Path){
        $full=(Resolve-Path -LiteralPath $file).Path
        & $signtool sign /fd SHA256 /td SHA256 /tr $timestamp /f $pfx /p $password $full
        if($LASTEXITCODE){throw "Signing failed for $full"}
        & $signtool verify /pa $full
        if($LASTEXITCODE){throw "Signature verification failed for $full"}
    }
} finally {
    if(Test-Path -LiteralPath $pfx){Remove-Item -LiteralPath $pfx -Force}
}
