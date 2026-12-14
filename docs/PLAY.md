# Google Play preparation

This project builds an unsigned Android App Bundle for inspection. It cannot be installed directly or submitted as-is. Use the debug APK for local smoke tests only. No console account, upload key or release has been created by this setup.

1. Confirm final identity before first upload. Both dev.nexcut.studio and NexCut Studio are provisional. Verify ownership, branding, license, version code and support contact. Keep the current debug application separate from production installations.
2. Run verify.ps1 on Windows with PowerShell 7. Run the device plan in TESTS.md before a release candidate. Check playback, storage, cancellation, crash recovery and native 16 KB compatibility on real hardware or a compatible emulator. ZIP alignment alone does not prove runtime compatibility.
3. Review the merged release manifest, transitive SDKs, network traces, notices, asset rights and data flows. Prepare an accurate public privacy policy, Data safety responses, audience, content rating, ads declaration, store listing and screenshots. Do not make untested performance or privacy claims.
4. Review current Play Console eligibility, verification, fees, testing requirements and target API rules with the account owner. Confirm explicit authorization before enrollment or upload.
5. For an approved candidate, create an upload keystore outside the repository, back it up securely, sign the bundle with Android Studio and verify the signature. Configure Play App Signing and start with an authorized internal test. Keep credentials out of Git and CI logs.

References: [target SDK](https://support.google.com/googleplay/android-developer/answer/11926878), [signing](https://developer.android.com/studio/publish/app-signing), [16 KB verification](https://developer.android.com/guide/practices/page-sizes), [Play Console account](https://support.google.com/googleplay/android-developer/answer/6112435).
