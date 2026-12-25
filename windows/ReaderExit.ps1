param([Parameter(Mandatory)][string]$Bin,[Parameter(Mandatory)][string]$Run)
$ErrorActionPreference='Stop'
$dir=(New-Item -ItemType Directory -Path "$Run/reader-crash").FullName
$temp=(New-Item -ItemType Directory -Path "$dir/temp").FullName
$start=[Diagnostics.ProcessStartInfo]::new("$Bin/Cutvia.exe")
$start.UseShellExecute=$false
$start.WindowStyle='Hidden'
$start.Environment['TEMP']=$temp
$start.Environment['TMP']=$temp
$start.ArgumentList.Add('--window-owner')
$start.ArgumentList.Add($dir)
$editor=[Diagnostics.Process]::Start($start)
try {
    for($i=0;$i -lt 200 -and !$editor.HasExited;$i++){
        Start-Sleep -Milliseconds 100
        if(Test-Path -LiteralPath "$dir/reader.pid"){break}
    }
    if($editor.HasExited -or !(Test-Path -LiteralPath "$dir/reader.pid")){throw 'Editor did not open its reader'}
    $reader=Get-Process -Id ([int](Get-Content "$dir/reader.pid"))
    if($reader.Path -ne $editor.Path -or $reader.Parent.Id -ne $editor.Id){throw 'Unexpected reader owner'}
    $profiles=@(Get-ChildItem -LiteralPath $temp -Directory -Filter 'NexCut-*')
    if($profiles.Count -ne 1){throw 'Expected one isolated temporary profile'}
    $editor.Kill()
    if(!$editor.WaitForExit(5000) -or !$reader.WaitForExit(12000)){throw 'Reader survived editor crash'}
    if($reader.ExitCode -ne 0 -or (Test-Path -LiteralPath $profiles[0].FullName)){throw 'Reader cleanup failed'}
    'PASS forced editor exit closed Media Hub and removed its temporary profile'
} finally {
    if(!$editor.HasExited){$editor.Kill()}
}
