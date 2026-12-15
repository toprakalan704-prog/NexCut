# Local verification · 15 December 2026

PASS means the stated test ran on this host. NOT RUN also covers unfinished features. All media fixtures were synthetic. See the handoff Evidence folder for the Windows assertions and screenshots.

| Case | Result | Evidence or limit |
|---|---|---|
| Baseline and expanded Windows suite | PASS | Test.ps1 exit 0 on fresh runs. 121 PASS entries in final application logs. |
| H.264 portrait 480×854 | PASS | 30000/1001 with AAC, Unicode target, sample decoded |
| HEVC square 480×480 | PASS | 24000/1001, software x265 with AAC, sample decoded |
| H.264 1280×720 | PASS | 60000/1001 and 30 fps. Simulated hardware failure retried in software. |
| H.264 1920×1080 | PASS | QSV 30 fps, 10-second edit and separate synthetic benchmark |
| Mixed CFR/VFR 2560×1440 | PASS | QSV High level 52, 240 frames at 120 fps in 2.000 s |
| Mixed CFR/VFR 3840×2160 | PASS | QSV High level 52, 120 frames at 60 fps in 2.000 s. 4K120 policy rejected. |
| Cancellation, corrupt input, source hashes, exclusive stage, low disk policy | PASS | Simulated space guard only. Forced editor exit cleaned up worker and recovery reopened. |
| Audio sync | PASS | Flash and tone, seconds 1–9, measured −20 to +30 ms. No long-form run. |
| Revisions and benchmark cache | PASS | Eight revisions, checksum corruption rejection, mode mismatch and reset, driver-keyed round trip |
| Windows standalone build and installer | PASS | Two clean publishes and release checks exit 0. Initial installer hashes differed. Recompiled both with notimestamp, identical hashes. |
| Windows install/upgrade, signing, second PC, CPU-only PC, forced NVIDIA/AMD/MF, HDR and long sync | NOT RUN | Local software path validated on a dual-GPU host. No production distribution. |
| Android offline verify.ps1 | PASS | Two final runs exit 0, 9 JVM tests, debug/release lint clean, APK alignment, v2 debug signature, unsigned release inspection and AAB. Manifest merger notes redundant INTERNET removal. |
| Android revisions | PASS | JVM test covers rotation of five revisions, corruption, duplicate, ID rejection and independent deletion. |
| API 26–28 and API 29+ Android runtime | NOT RUN | No ADB device or emulator. Test SAF, grants, deletion, thermal and low memory, codec negotiation, audio sync, tone mapping, rotation, process death, foreground limits and cancellation on hardware. |
| Reference archive | PASS | Three Python tests including damaged entries, links, traversal, schema mismatch, Unicode, hash and missing media |
| Cross-editor exchange and portable media | NOT RUN | Native import/export not wired |
| Owner-only SQL | PASS | PGlite 0.6.3, local auth.uid stub, anonymous denial, two owners, tampering, allowlist, missing identity and cascading user removal |
| Packet capture, OAuth, remote RLS, preference consent, provider deletion, offline captions | NOT RUN | No credentials provisioned, account client or model added. Android merged manifest has no network permissions. |
| Public license, codec patents, publisher signature | NOT RUN | Release blocked pending review and source compliance |

## Reproduction

From PowerShell 7 follow HANDOFF.md for DOTNET_ROOT, PATH, DOTNET_CLI_HOME, NUGET_PACKAGES and verified tool paths. Set JAVA_HOME to JDK 17, GRADLE_USER_HOME to a populated Gradle 8.13 cache, ANDROID_USER_HOME to the existing local debug profile and ANDROID_HOME to the SDK with platform 36 and build tools 35.0.0. Use new run and package folders. All final commands below returned 0. The final timestamp flag was also checked by compiling each already verified stage with ISCC, as shown below.

    ./windows/Test.ps1 -Media "$w/media" -Run "$t/modes"
    Push-Location windows
    dotnet clean -c Release
    Pop-Location
    ./windows/Build.ps1 -Media "$w/media" -Destination "$t/package" -Compiler "$w/inno/ISCC.exe"
    ./windows/VerifyRelease.ps1 -Destination "$t/package"
    & "$w/inno/ISCC.exe" /Q "/DStage=$t/package/NexCut-Windows" "/DDestination=$t/fixed-package" "/DReleaseTag=0.5.0-dev" windows/Setup.iss
    ./verify.ps1
    python -B -m unittest discover -s shared -v
    node "$t/sql/isolation.mjs"

Here $t is a disposable workspace. Create the ISCC output folder first. For Node copy infra/supabase to $t/sql and install the pinned PGlite as in infra/README.md. The initial Windows dialog compile failed on constructor visibility and was corrected before the suite. The first Mobile video-mode lint run had two warnings resolved by StatFs and toUri. No test thresholds were relaxed.
