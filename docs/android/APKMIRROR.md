# NexCut Mobile · APKMirror submission draft

**Private alpha · hold for release review.** No file from this build is suitable for distribution.

## Listing copy

**NexCut Mobile**
Trim a video, add a centered title and loop a music track over the original audio. Preview the edit and save a new MP4 on your Android device.

Choose a local video with the Android document picker, scrub to set the start and end points, adjust original and music audio levels, then render a preview. Save one draft to return to later. Keep the selected files available.

NexCut Mobile works without a NexCut account, subscription, advertisements or export watermark. Editing uses local files. A cloud document provider can use its own network connection. Use only media you have permission to edit.

## Build details for the reviewer

- [Official Android page](https://nexcutstudio.vercel.app/android) and [privacy information](https://nexcutstudio.vercel.app/#privacy)
- Application ID dev.nexcut.studio · Android 8.0 or newer · target API 36
- Standalone APK · arm64-v8a, armeabi-v7a, x86 and x86_64
- Private test version 0.1.0-alpha03 (4). Confirm the final public version after testing.
- This iteration retains active `Transformer` render progress across screen rotation, adds live source scrubbing, supports transient SAF providers and orphan output cleanup, enables OpenGL HDR-to-SDR tone-mapping, adds `0%–100%` video/music gain controls and rejects export to the exact source video or music URI. Save a draft explicitly before closing the app.

## Owner checklist

1. Confirm publisher identity, app name, package ownership, contact address, applicable [developer verification](https://developer.android.com/developer-verification) and third-party distribution rights. Keep contact information out of test logs.
2. Complete the device tests in [TESTS.md](../TESTS.md), including draft reload, audio levels, rotation and preservation of originals. Capture real screenshots with owned media.
3. Sign the standalone release APK using the owner’s protected key outside Git. Record the trusted signing certificate SHA-256 from the owner’s key independently. Never share the private key or password.
4. Run the check below on the final file. Stop on any error. Verify playback on the signed build, compare the file SHA-256 after download and confirm the signer again. The file hash and signing certificate fingerprint are different values.
5. After release approval, update the Android page with the exact version, size, release notes, verified file, hash and certificate. Submit that same file via [APKMirror](https://www.apkmirror.com/apk-upload/) with the official release URL and a contact the reviewer can verify. APKMirror manually reviews submissions and [may decline new or beta apps](https://www.apkmirror.com/faq/). Only link an accepted listing after checking its identity.

## PowerShell verification

Run from the project root with JDK 17, Android SDK Platform 36 and Build Tools 35.0.0. Use a trusted 64-character certificate fingerprint without colons.

    ./verify.ps1
    ./Check-AndroidRelease.ps1 -Apk app/build/outputs/apk/release/app-release-unsigned.apk -InspectUnsigned
    ./Check-AndroidRelease.ps1 -Apk $signedApk -CertificateSha256 $trustedFingerprint

The inspection switch skips signature assurance. The signed check validates manifest fields, allowed permissions, ZIP alignment and the v2 certificate. Neither mode verifies legal rights, device support or APKMirror acceptance.

## Signature regression test

After building the unsigned APK, set JAVA_HOME and ANDROID_HOME and run ./Test-AndroidSignature.ps1 from the repository root. It signs a temporary copy with a disposable certificate, verifies its fingerprint, checks rejection of a different fingerprint and a modified file, then deletes the fixture and key. This test does not sign the release.

## Verify the downloaded copy

Keep the signed original offline. Use the same independently recorded certificate fingerprint for both checks. The standalone APK must include all four listed architectures. Compare a fresh download against the SHA-256 of the signed original before linking the listing.

    $original = ./Check-AndroidRelease.ps1 -Apk $signedApk -CertificateSha256 $trustedFingerprint | ConvertFrom-Json
    ./Check-AndroidRelease.ps1 -Apk $downloadedApk -CertificateSha256 $trustedFingerprint -ExpectedFileSha256 $original.sha256

Stop if either command fails. Confirm that fileHashCompared is true on the second report. A matching certificate alone cannot distinguish two different files signed with the same key.
