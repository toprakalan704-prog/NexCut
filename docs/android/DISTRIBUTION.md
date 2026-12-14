# NexCut Mobile distribution

## Before publishing

1. Keep the private repository and debug APK private. Confirm the release package ID, developer identity and applicable [Android developer verification](https://developer.android.com/developer-verification) requirements.
2. Test a release candidate on supported physical devices with owned files. Check fresh install, updates, draft retention, permissions, offline editing, cancellation, low storage, playback and exported MP4s.
3. Use an owner-controlled [release signing key](https://developer.android.com/studio/publish/app-signing) outside the repository. Back it up securely. Build a standalone release APK. Never post a debug APK, unsigned bundle or private key.
4. Verify the final file with apksigner verify --verbose --print-certs, aapt dump badging and aapt dump permissions. Record the version, version code, minimum OS, file size, signing certificate SHA-256 and file SHA-256 separately. Review licenses and privacy disclosures.

## When the owner approves public distribution

1. The website is live. Publish only the reviewed signed APK to a public HTTPS location. Keep source, test logs and keys outside the web root. Put the release details, changelog and file hash next to the download on site/android.html. Update the homepage build status and remove stale preview copy.
2. Test the link while signed out on Android. Hash the downloaded copy and compare it with the original. Confirm the certificate and install it on a test device.
3. Read the [APKMirror FAQ](https://www.apkmirror.com/faq/) and use the [official submission form](https://www.apkmirror.com/apk-upload/). Provide the same signed APK, a clear app description, official release URL and developer contact for verification. Approval is discretionary.
4. If listed, verify the exact version, package, file hash and certificate from APKMirror before linking to its release page. Keep the direct download available if review is delayed or declined. Repeat these checks for updates. Remove links immediately if any file differs.
