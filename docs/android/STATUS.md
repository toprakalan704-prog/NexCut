# NexCut Mobile · 14 December 2026

The official Android APK project is at 0.1.0-alpha01, version code 2. The debug APK and unsigned release bundle built locally. Five JVM tests passed. Lint reported zero errors and five warnings. See ../../TESTING.md and ../TESTS.md before device testing. The note below is historical.

# Android setup and verification · 13 December 2026

Google-signed Android Studio 2026.2.3.6 is registered in Windows with launcher and bundled Java runtime verified. One silent installer invocation returned 1223. The IDE first-run wizard has not been validated. SDK in %LOCALAPPDATA%\Android\Sdk, Platform 36 revision 2, Build Tools 35.0.0, Platform Tools 37.0.3, Command-line Tools 19 and 24. Accepted the Android SDK license for the selected components. Use SDK Manager 19 with JDK 17. For the latest Android CLI include Android Studio's jbr\bin on the session PATH for its VC runtime. No global PATH edits. The CLI version check reported usage metrics enabled by default. The editor does not include that tool.

Initial builds exposed draft loading, Windows SDK property escaping and a stale kotlin-stdlib-common lock. Removed the stale lock entry after regeneration reproduced it. Recheck after future lock updates.
Gradle 8.13 offline :core:test :app:assembleDebug :app:lintDebug :app:bundleRelease exited 0. PowerShell verify.ps1 repeated the tasks with the wrapper and passed APK v2 signature, 16 KB ZIP alignment and permission checks. Five JVM tests passed. Debug lint had zero errors, seven version warnings and one obsolete empty resource directory warning locally. No INTERNET permission in the debug APK. Release native library LOAD segments showed 16 KB alignment across four ABIs. No device verification.

Version 0.1-dev, min API 26, target API 36. APK debug signed, AAB unsigned. Neither is production ready. CI not run remotely. No device installation, runtime export, screenshots, traffic testing or Play upload. Next gates in docs/TESTS.md and docs/PLAY.md. Risks include full-volume audio clipping, preview storage pressure, stale grants, unsaved changes on rotation and interrupted copies. Save drafts explicitly.
