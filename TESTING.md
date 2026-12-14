# 14 December 2026 · 0.5.0 development checks

Windows Test.ps1 logged 87 PASS lines including opening and closing the new shortcut guide, crash recovery and Windows playback of the exported file. The 360p preview sampler observed 180/180 markers. Build.ps1 and VerifyRelease.ps1 passed. Portable and upgraded launches exited normally. The isolated per-user 0.4.3 to 0.5.0-dev upgrade matched both application hashes and uninstall removed the test executable. Windows 11 x64 on one laptop only.

NexCut Mobile verify.ps1 passed offline with cached dependencies and the five core tests passed again with --rerun-tasks. Debug lint reported zero errors and five warnings. The APK verified with v2 debug signing and 16 KB alignment. The packaged label is NexCut Mobile. Network state and Internet permissions were absent. No device runtime, store or production signing tests.

Website inspection on loopback at 1280 and 375 CSS pixels found no horizontal overflow on the homepage, no missing fragment targets and working local images. The mobile-width Windows guide link opened successfully.

# 0.4.3 · 14 December 2026

Initial test compilation succeeded but ffprobe failed with C0000142. Other token trials timed out or failed with access denied. A concurrent experimental rebuild encountered a locked test executable. A new collision test left its own sentinel in the cancellation scan. Cleanup now removes that test fixture after verifying its contents. The final run used a separate clean Windows source directory, locked restore and fresh synthetic inputs.

Test.ps1, Build.ps1 and VerifyRelease.ps1 each completed with exit 0. The test build reported zero warnings and errors. The log contains 85 PASS lines. Tests exercised real FFmpeg denials of ordinary file creation, overwrite and finished-output modification, exclusive staging, bounded diagnostics, cancellation, forced crash and restart, source SHA-256 equality, audio, overlay, reader lifecycle, controlled HTTPS and native Save dialogs. The low-space check used a supplied capacity. No actual disk exhaustion or public download was attempted.

The UI imported a 30 s synthetic 1080p source plus PNG and WAV, trimmed to 10 s, added a title and soundtrack, split, reordered, undid and redid edits, saved and restarted. Windows MediaPlayer advanced past one second on the finished 720p file with audio. ffprobe confirmed H.264/AAC at both 720p and 1080p, 300 frames each. Nine audio minus flash samples ranged from −20 to +30 ms. The 360p preview sampler observed 180/180 markers in 395 reads over 6079 ms. This samples the rendered surface and cannot measure monitor drops.

Single-run render wall times for the 10 s edit were 1123 ms for 720p libx264, 1289 ms for 720p QSV and 1780 ms for 1080p QSV. Settings differ. Forced encoder failure retried successfully in software. No NVENC measurement.

| Editor sample | Wall ms | CPU ms | Peak working set bytes |
|---|---:|---:|---:|
| Idle | 4006 | 390.625 | 161341440 |
| Proxy playback | 6501 | 1968.75 | 337469440 |
| Software export interval | 3550 | 781.25 | 340058112 |

The editor samples exclude child processes and GPU usage. The proxy used 507505 bytes. The first release launch check missed the window title. Waiting explicitly for the title succeeded. Portable launch took 1138 ms and upgraded launch took 3967 ms in separate samples. Both exited 0. Per-user 0.4.2 setup, 0.4.3 upgrade and isolated uninstall exited 0. Both installed executable hashes matched their stages. Test executable removal was confirmed. The test build exercises editing. Release binaries received packaging and launch checks.

# W0/W1 verification · Windows 11 x64 · 13 December 2026

## Workstation and build

ASUS TUF Gaming F16 FX608JHR_FX608JHR, Intel i7-14650HX, 33,940,463,616 bytes installed RAM. Windows 11 Pro 10.0.26300 x64. NVIDIA RTX 5050 Laptop GPU driver 591.91 (32.0.15.9191), 8151 MiB reported, Intel UHD 32.0.101.7088. Active power plan Nihai Performans f8cdf67a-6b21-4a0e-b473-059a4a1fcbe0. Initial free disk 403.73 GiB. No desktop build chain on PATH beyond the OS tools. Initial branch main clean at 062ca1a. Previous Android wrapper log reported success. No APK tasks were rerun.

See HANDOFF.md for the environment and exact script invocation. dotnet clean -c Release -v:q returned 0. The SDK built an independent WPF spike with no warnings or errors. dotnet build -c Release -p:StudioTests=true and the final locked Test.ps1 run succeeded. Restore, publish and ISCC compile in Build.ps1 succeeded. Separate repeat-package build produced the identical NexCut.exe hash. These checks establish binary repeatability on this machine only. Installer timestamps can differ.

## Functional checks

Test.ps1 uses the pinned tool to generate 30 seconds of 1920×1080 testsrc2 at 30 fps with synchronized white markers and 880 Hz clicks, plus 220 Hz audio and a teal PNG. It uses dedicated directories. The first unsupported MOV fixture used an invalid raw pixel layout and failed earlier than intended. Changed the test fixture to valid RGB24. Final two complete test runs passed.

- In-process engine tests import all three assets. Trim 1–11 seconds, split at five seconds, add text, fade and bed, crop, rotate, monochrome and dip in the second half. Persist, re-probe and reopen. SHA-256 verified the source video did not change. Proxy test concatenates a still, 2× audio and 0.5× video. Verified actual output counts with FFprobe.
- Window harness inside a test-only executable drives the same window methods and controls, including reorder, undo and redo. It saves, terminates its own PID unexpectedly, starts a new process, reopens the saved project and recovery slot, plays the proxy, captures the WPF visual tree in both themes, and exports. This bypasses file-dialog input. It is not an automated physical mouse, keyboard, or accessibility audit.
- FFprobe reported 300 frames, 10.000 s, H.264 at 1280×720 or 1920×1080, AAC duration 10.000 s and zero start times. The 360p mixed-media proxy was 210 frames over seven seconds. Separate WPF MediaElement opened the exported 720p MP4 and advanced to 1.13 s (exit 0). The 480×80 crop at 3 s shows the expected title. FFmpeg sampled a white marker region once per frame and high-pass-filtered PCM in 10 ms bins. Across second markers 1–9 the signed audio-minus-flash differences were −20, −20, −10, −10, +30, 0, −20, −20, −20 ms. This is a synthetic timing check, not a general sync guarantee.
- Confirmed rejection of missing, corrupt and unsupported-codec media, URL input and existing output. Checked simulated low-space rejection in the guard without filling the disk. Cancellation after 250 ms left no target or temporary MP4. Actual disk exhaustion, crash during final export, offline packet capture and source path races remain untested. No external services used by the test editor.
- Windows-Evidence contains the screenshots, MP4, title crop, stream reports, results and sampled counters. WPF screenshots are from the real controls, not mockups.

## Performance and limits

Two-second encoder checks: QSV exit 0, x264 exit 0, NVENC exit −40 (API 13.1 required, 13.0 available), AMF exit −1313558101 (no AMD runtime). Both valid paths were tested separately. Automatic retry on a machine with no QSV was not exercised. No driver changes.

Representative run, warm machine, 10 s edit, four encoder thread hint, wall clock via Stopwatch including output probe:

| Output | Encoder | Elapsed | Bytes |
|---|---|---:|---:|
| 720p | libx264 | 1.069 s | 1,912,306 |
| 720p | h264_qsv | 1.270 s | 4,815,148 |
| 1080p | h264_qsv | 1.702 s | 8,149,461 |
| 360p mixed 7 s | libx264 | 0.229 s | 233,793 |

Settings use different rate-control modes. This is not a matched-quality benchmark. The installed minimized app used 245,215,232 working-set bytes and 0 measurable additional CPU seconds in one five-second interval. Separately, --window-profile in the test build sampled the UI every 50 ms. Test-host idle including early warm-up consumed 438 ms CPU in 4.06 s with peak working set 165 MB. Playback consumed 1.81 CPU seconds over 6.51 s with peak 342 MB. The maximum observed dispatcher heartbeat interval during software 1080p export was 65.2 ms. A 507,547-byte preview cache file was removed on close.

External PowerShell sampled the test process and matching children with Get-Process, and the maximum per-process GPU engine counter using Win32_PerfFormattedData_GPUPerformanceCounters_GPUEngine approximately every 0.54 s. Peak observed aggregate working set was 676,683,776 bytes during software export. GPU engine usage reached 8% during preview. Counters can miss short bursts. perf.csv uses the host decimal comma. CPU seconds in that CSV are cumulative for currently alive processes only. No NexCut, FFmpeg or FFprobe process was observed after exit. No exact presented-frame drop count was obtained. The proxy clock advancing is not proof of smooth native 1080p playback.

## Packaging

Built a disposable 0.1.9 version of the same code and installed into work\install-test via /VERYSILENT /NORESTART /NOICONS with a specified /DIR. Installer exit 0. Upgraded to 0.2.0 with the same AppId, exit 0. Version and installed executable SHA-256 matched. The first observation saw an untitled window before initialization. Rechecking the same PID confirmed NexCut Studio responding. Gracefully closed the test window. unins000.exe /VERYSILENT /NORESTART returned 0 and the executable was absent. The final portable executable reached a responding titled window in 4.02 s on one minimized launch and closed with exit 0. The installer is unsigned. No persistent application installation, public upload or certificate purchase.

## 0.2.1 follow-up · 13 December 2026

The earlier measurements above apply to 0.2.0. See Windows-Evidence/0.2.1 for the current run. After dotnet clean -c Release, Test.ps1 and Build.ps1 completed successfully with locked dependencies. The test build reported zero errors or warnings. Test-only switches are excluded from the released executable.

- Forced FFmpeg to reject a deliberately unavailable encoder in the test build. The same retry path used by the editor selected libx264. Independent probing found 300 video frames, H.264 1280×720, 10 s AAC and video with zero start offsets. This verifies automatic retry, not physical testing on a second PC.
- The harness waited for an actively written temporary MP4, matched its FFmpeg worker to the test editor PID, killed only that editor, verified the worker exited, and confirmed the incomplete file existed. On restart, the application cache sweep removed the partial MP4 and job directory. The intended final file was absent and the previous timeline and soundtrack recovered. Cancellation and the simulated disk guard also passed. Cross-drive crash cleanup is not automatic.
- Generated six seconds of 1920×1080, 30 fps binary frame markers. The actual WPF 360p monitor rendered all 180 unique IDs across 398 sampled rows over 6.088 s. Zero unobserved markers in that sample. This measures UI-surface observations, not display scan-out or native 1080p presentation.
- The separate Windows player advanced past 1.12 seconds on the exported file, exit 0. The 10 s clip has the same hash as the previous UI export. The nine synthetic flash-tone deltas still range from −20 ms to +30 ms. Timings were 1.068 s software and 1.239 s QSV at 720p, 1.693 s QSV at 1080p.
- Per-user setup 0.2.0 to 0.2.1 in an isolated test directory, both exits 0. The installed app matched the portable hash, opened a responsive named window after 1.219 s and closed with exit 0. Uninstall exited 0 and reported all removed. No editor or encoder was left running. Both packages are unsigned.

## 0.3.0 · Audio Lab and original overlays

The final clean Windows run on the same workstation produced 48 PASS records in Windows-Evidence/0.3.0/results.txt. Test.ps1, locked restore, publish and installer compilation returned success. The prior negative test for an absent source reference was triggered by an incomplete comic fixture. The fixture was fixed to include the image in the bin and the production guard remains intact.

- The main 10-second sequence exported at 720p in 1.040 s software or 1.244 s QSV. 1080p QSV took 1.741 s. The separate WPF player advanced past 1.11 s. Nine flash/tone deltas were within 30 ms. The final preview run observed 180 of 180 patterns in 397 samples over 6.094 seconds. An earlier intermediate build missed two end markers. The transport now uses the native end event rather than stopping on a timer threshold.
- Generated a four-second mix with silence, a 220 Hz tone transposed +12 semitones while doubling tempo, a second 220 Hz layer and a synthetic reverb tail. FFprobe confirmed 48 kHz stereo PCM, MP3 and AAC. Each decoded to 192,000 mono samples for analysis. Zero-crossing frequency estimates in the two test windows were within 3 Hz of 440 and 220. The suite also checks silence, decay and finite samples. Nine simultaneous high-gain channels peaked at 0.940 in the limited PCM test. This is not a universal true-peak or loudness guarantee.
- Verified solo audio extraction from the edited MP4 input, source overwrite denial, refusal of image-only audio and invalid reverb settings. Reopened saved layers and a schema 1 fixture without rewriting its source. Window tests exercised layer addition, Apply, waveform generation, audio playback advancement past 0.65 s, cleanup, undo and redo. Listening quality was not measured. The audio preview was muted during the test.
- The comic export contains 120 frames at 720p. Reviewed the three-frame strip from frames 15, 62 and 100 for speed rays, gold impact and the unmodified teal background respectively. Preset metadata is under windows/assets.json and in the installed notices.
- Local test installation 0.2.1 and upgrade 0.3.0 both exited 0. The installed executable hash matched the portable build. The responsive editor appeared in 1.208 s and exited 0. Uninstall returned 0 and reported all files removed. No production signature or external distribution.

## W3 · 0.4.0

PowerShell 7 from windows, using the private SDK environment in HANDOFF.md. Ran dotnet clean -c Release -v:q, then .\Test.ps1 -Media "$w/media" -Run "$w/hubFinal" and .\Build.ps1 -Media "$w/media" -Destination "$w/desktop040" -Compiler "$w/inno/ISCC.exe". Combined exit 0. Test build produced zero warnings and zero errors. Evidence files are under Windows-Evidence/0.4.0. The script produced 67 PASS lines including negative cases.

- A real WebView2 instance rendered a local HTTPS fixture. The harness checked that scripts and bridges were disabled, that one supported link remained and that reset removed it. An early screenshot caught a blank document. The corrected reader permits the exact generated data URI and the test now checks navigation success and screenshot size. A second process sent a known URL through the native Send button and redirected output.
- An owned 10-second WAV passed a same-authority redirect and converted to MP3. The editor committed it to the bin and timeline and reopened recovery. Independent FFprobe inspection returned MP3, 48 kHz stereo, 10.000 seconds. Original-mode bytes matched. Checked Internet zone on NTFS. A validated range resume reconstructed the original bytes. The test caught an initial ETag comparison bug. Changed ETag, TLS failure, HTTP downgrade, cross-origin media redirect, oversized length, short transfer, fake executable, archive, wrong MIME, malformed media, missing permission, pre-cancellation, existing filename and private address failed closed.
- These tests exercise individual stages through native handlers. They call Visit and Acquire directly for fixture URLs and supply a test destination and rights flag. Manual pointer activation, the actual consent and Save dialogs, live search, cookie exceptions, proxy environments, long pauses and packet-level privacy remain unverified. A failed early test left a temporary profile. Normal shutdown attempts cleanup.
- On the same ASUS fixture, 10 seconds of 720p rendered in 1.083 s software and 1.266 s QSV. 1080p QSV took 1.716 s. The 360p proxy rendered in 236 ms. WPF sampled 180/180 distinct markers in 396 reads over 6.089 s. All nine flash-tone deltas were within 30 ms. These measurements do not count actual monitor presentations.
- Installed 0.3.0 and upgraded to 0.4.0 in a separate per-user directory, both exit 0. The installed EXE hash matched the portable EXE. Window title and responsiveness checks took 1101 ms for Studio and 772 ms for Media Hub. Both closed normally. Uninstaller exit 0 with the app executable absent. No NexCut or FFmpeg process remained in the follow-up check. See upgrade040.txt. Static hashes were rechecked against the delivery manifest.

## Media Hub reliability · 0.4.1

From windows in the HANDOFF.md environment, ran dotnet clean -c Release -v:q, .\Test.ps1 -Media "$w/media" -Run "$w/hub041", and .\Build.ps1 -Media "$w/media" -Destination "$w/desktop041" -Compiler "$w/inno/ISCC.exe". Combined exit 0. The clean test build had zero errors and warnings. See Windows-Evidence/0.4.1/results.txt for 71 PASS records plus timing observations.

- A test-only WebView2 pointer press and release on the rendered fixture link reached the direct media selection. Back, forward, new tab and closing a tab restored the expected state. The HTTPS server set a secure HttpOnly cookie and echoed a marker on requests bearing it. The marker appeared after opt-in and disappeared after revocation and session clear. The same server denied media with that cookie. The media request succeeded without it.
- A slow HTTPS fixture supplied part of a WAV then stalled. The test waited for positive progress below 100 percent and the existence of a partial file, invoked the editor Cancel handler and verified no new item or temporary output. Changed ETag rejection requires evidence of a range request.
- ReaderExit.ps1 started an isolated test editor with its own temporary directory, verified the executable and parent of the opened reader, and forced that editor to exit. The reader exited 0 and its profile folder was absent. The test does not cover forced death of the reader itself.
- Separate optional live test after dotnet build -c Release -p:StudioTests=true, using the resulting NexCut.exe --live-search "<fresh existing test folder>". Exit 0. The fixed query Wikimedia Commons public domain produced ten distinct links, including commons.wikimedia.org. See search.png and search.log. No third-party files were imported. Results vary over time and by region.
- ASUS F16 timeline export, same fixture as before. Software 720p 1.029 s, Intel 720p 1.252 s, Intel 1080p 1.716 s. Proxy render 231 ms. WPF observed 180 of 180 frame markers in 396 samples over 6.100 s. All nine sync deltas were within 30 ms.
- Isolated setup 0.4.0 and upgrade to 0.4.1 both returned 0. The installed executable matched the portable hash. Studio responded in 1.216 s and the reader in 0.877 s. Uninstall returned 0 and removed the test executable. See upgrade041.txt. No matching editor or encoder processes observed afterward. The SHA-256 manifest and site release hashes matched. Native rights confirmation and the Save dialog still need interactive coverage.

## Import review · 0.4.2

From windows using the SDK settings in HANDOFF.md, ran dotnet clean -c Release -v:q, .\Test.ps1 -Media "$w/media" -Run "$w/hub042", and .\Build.ps1 -Media "$w/media" -Destination "$w/desktop042" -Compiler "$w/inno/ISCC.exe". The combined test, build and installer run exited 0. The test build reported zero errors and warnings. There were 78 PASS records in Windows-Evidence/0.4.2/results.txt.

- The owned HTTPS test opened the real review window. The automated driver invoked WPF controls and posted Save or Cancel to the Windows dialog after verifying the test process ID and owner window. It supplied a disposable absolute path. No manual keyboard or screen-reader test was performed. The first development attempt stalled on the modal picker. A separate timer now targets the test-owned dialog.
- Unchecked permission, picker cancellation and a pre-existing destination started no transfer and left no draft or bin entry. The protected file remained byte-identical. For approval the driver chose MP3, filled the notes and confirmed rights for the owned tone. FFprobe reported 10.000 seconds, 48 kHz stereo MP3. Recovery contained the domain and notes and omitted the source URL. Ctrl+K's edit handler, undo, redo and a saved-project reopen preserved the expected values. Invalid credit domains, orphan records and excessive length were rejected. See review.png and hub.mp3.
- Same ASUS fixture. 720p software 1.045 s and Quick Sync 1.251 s. 1080p Quick Sync 1.721 s. Proxy 233 ms. WPF observed 180 of 180 markers in 395 samples over 6.085 s. All nine measured audio offsets were within 30 ms.
- Setup for 0.4.1 and upgrade to 0.4.2 exited 0. Installed and portable EXE hashes matched. Studio responded in 1.202 s and the reader in 0.870 s. Uninstall returned 0 and the test executable was absent. No matching NexCut, FFmpeg or FFprobe processes were observed after the checks.
- .\VerifyRelease.ps1 -Destination "$w/desktop042" exited 0. The method check covers selected symbols in the publish input. It does not constitute a full audit of the bundled executable. The manifest, static page links and listed release digests were checked locally. No publishing or signing.
