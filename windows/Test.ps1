param([Parameter(Mandatory)][string]$Media,[Parameter(Mandatory)][string]$Run)
$ErrorActionPreference='Stop'
$env:DOTNET_CLI_TELEMETRY_OPTOUT='1'
if(Test-Path -LiteralPath $Run){throw 'Choose a new empty run directory.'}
$runDir=(New-Item -ItemType Directory -Path $Run).FullName
$mediaDir=(Resolve-Path $Media).Path
$bin=Join-Path $PSScriptRoot 'bin\Release\net10.0-windows\win-x64'
$tools=Join-Path $bin 'tools'
Push-Location $PSScriptRoot
try {
    dotnet build -c Release -p:StudioTests=true -p:RestoreLockedMode=true
    if($LASTEXITCODE){throw 'Test build failed'}
    New-Item -ItemType Directory -Force $tools | Out-Null
    Copy-Item "$mediaDir\bin\ffmpeg.exe","$mediaDir\bin\ffprobe.exe" $tools
    $ff=Join-Path $tools ffmpeg.exe
    if((Get-FileHash $ff).Hash -ne 'ED8F66CB877087A96F5BBB40A2944F0E764F2AD8870D5CB647360D912E62BC07'){throw 'Encoder checksum mismatch'}
    Set-Location $runDir
    & $ff -v error -f lavfi -i "testsrc2=s=1920x1080:r=30:d=30,drawbox=x=0:y=0:w=200:h=200:color=white:t=fill:enable='lt(mod(t,1),0.1)'" -f lavfi -i "sine=frequency=880:duration=30:sample_rate=48000,volume='if(lt(mod(t,1),0.1),1,0)':eval=frame" -c:v libx264 -threads 5 -preset ultrafast -crf 20 -c:a aac test.mp4
    if($LASTEXITCODE){throw 'Video fixture failed'}
    & $ff -v error -f lavfi -i 'sine=frequency=220:duration=10' bed.wav
    & $ff -v error -f lavfi -i 'color=c=teal:s=640x360' -frames:v 1 card.png
    & $ff -v error -f lavfi -i 'color=s=128x128:d=1' -c:v rawvideo -pix_fmt rgb24 unsupported.mov
    if($LASTEXITCODE){throw 'Unsupported codec fixture failed'}
    $filters=0..7 | ForEach-Object {
        "drawbox=x=$($_*240):y=0:w=240:h=1080:color=white:t=fill:enable='bitand(n+1,$([math]::Pow(2,$_)))'"
    }
    & $ff -v error -f lavfi -i 'color=black:s=1920x1080:r=30:d=6' -vf ($filters -join ',') -c:v libx264 -threads 4 -preset ultrafast counter.mp4
    if($LASTEXITCODE){throw 'Frame counter fixture failed'}
    & $ff -v error -f lavfi -i 'testsrc2=s=320x180:r=60:d=2' -vf "select='if(lt(t,1),not(mod(n,2)),1)'" -fps_mode vfr -c:v libx264 -preset ultrafast variable.mp4
    if($LASTEXITCODE){throw 'VFR fixture failed'}
    $before=(Get-FileHash test.mp4).Hash
    foreach($mode in '--check','--window-edit','--window-recover','--window-audio','--window-frames','--window-profile','--window-hub'){
        $proc=Start-Process "$bin\Cutvia.exe" -WindowStyle Hidden -ArgumentList ($mode+' "'+$runDir+'"') -PassThru
        if($mode -eq '--window-edit'){
            for($i=0;$i -lt 200 -and !$proc.HasExited;$i++){
                Start-Sleep -Milliseconds 100
                if((Test-Path window.log) -and (Get-Content window.log -Tail 1) -like 'READY*'){break}
            }
            if($proc.HasExited -or !(Test-Path window.log) -or (Get-Content window.log -Tail 1) -notlike 'READY*'){throw 'Window edit failed'}
            $worker=Get-Process ffmpeg -ErrorAction SilentlyContinue | Where-Object { $_.Path -eq "$tools\ffmpeg.exe" -and $_.Parent.Id -eq $proc.Id }
            if(!$worker){throw 'No active worker under test editor'}
            $proc.Kill()
            $proc.WaitForExit()
            if(!$worker.WaitForExit(5000)){throw 'Orphan worker after crash'}
            if(!(Get-ChildItem ui-state -Filter '.nexcut-*.mp4' -File)){throw 'Expected interrupted temporary file'}
            'PASS live encoder exited with editor'
        } else {
            if(!$proc.WaitForExit(120000)){$proc.Kill();throw 'Test timeout'}
            if($proc.ExitCode){Get-Content check.log,window.log -Tail 8 -ErrorAction SilentlyContinue;throw "Failed $mode"}
        }
    }
    & "$PSScriptRoot/ReaderExit.ps1" -Bin $bin -Run $runDir
    Get-Content check.log,window.log
    foreach($f in 'cpu','intel','full','proxy','window-export','fallback'){
        $streams=(& "$tools\ffprobe.exe" -v error -show_entries stream=codec_name,width,height,start_time,duration,nb_frames -of json "$f.mp4" | ConvertFrom-Json).streams
        $duration=if($f -eq 'proxy'){7}else{10}
        $height=switch($f){'proxy'{360} 'full'{1080} default{720}}
        if($streams.Count -ne 2 -or $streams[0].codec_name -ne 'h264' -or $streams[1].codec_name -ne 'aac' -or
            $streams[0].height -ne $height -or $streams[0].nb_frames -ne 30*$duration -or
            [Math]::Abs([double]$streams[1].duration-$duration) -gt 0.04){throw "Stream mismatch $f"}
        $streams | ConvertTo-Json | Set-Content "$f.json"
    }
    if((Get-FileHash test.mp4).Hash -ne $before){throw 'Video modified'}
    & $ff -v error -i comic.mp4 -vf "select='eq(n,15)+eq(n,62)+eq(n,100)',scale=360:202,tile=3x1" -frames:v 1 overlay.png
    if($LASTEXITCODE){throw 'Could not review comic overlays'}
    foreach($f in 'mix.wav','mix.mp3','mix.mp4','extract.wav','comic.mp4'){
        $audioStream=(& "$tools\ffprobe.exe" -v error -select_streams a:0 -show_entries stream=codec_name,channels,sample_rate,duration,bit_rate -of json $f | ConvertFrom-Json).streams[0]
        $codec=switch([IO.Path]::GetExtension($f)){'.wav'{'pcm_s16le'} '.mp3'{'mp3'} '.mp4'{'aac'}}
        $seconds=if($f -eq 'extract.wav'){10}else{4}
        if($audioStream.codec_name -ne $codec -or $audioStream.channels -ne 2 -or $audioStream.sample_rate -ne 48000 -or
            [Math]::Abs([double]$audioStream.duration-$seconds) -gt .04){throw "Unexpected audio stream in $f"}
        "PASS $f $codec $seconds s stereo 48000 Hz"
    }
    & $ff -v error -i window-export.mp4 -vf 'crop=80:80:10:10,scale=1:1,format=gray' -an -f rawvideo flash.raw
    & $ff -v error -i window-export.mp4 -vn -af 'highpass=f=620:p=2,highpass=f=620:p=2' -ac 1 -ar 48000 -f s16le sound.raw
    & $ff -v error -ss 3 -i window-export.mp4 -frames:v 1 -vf 'crop=480:80:400:535' title.png
    $flash=[IO.File]::ReadAllBytes("$runDir\flash.raw")
    $audio=[IO.File]::ReadAllBytes("$runDir\sound.raw")
    foreach($sec in 1..9){
        $j=$sec*30-3
        while($j -lt $flash.Length -and $flash[$j] -lt 220){$j++}
        for($k=$sec*100-8;$k -lt $sec*100+10;$k++){
            $sum=0.0
            for($l=$k*480;$l -lt ($k+1)*480;$l++){ $sum+=[Math]::Pow([BitConverter]::ToInt16($audio,2*$l),2) }
            if([Math]::Sqrt($sum/480) -gt 300){break}
        }
        $delta=[Math]::Round($k*10-$j*1000/30)
        if([Math]::Abs($delta) -gt 34 -or $j -ne $sec*30){throw "Sync failed at $sec"}
        "$sec s audio minus flash = $delta ms"
    }
} finally { Pop-Location }
