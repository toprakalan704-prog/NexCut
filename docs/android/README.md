# NexCut Mobile · Android APK

Offline, single-clip editor. Official Android project. Version 0.1.0-alpha03 retains dev.nexcut.studio and uses version code 4. No public release or license. The Android UI compiles and passes offline lint and packaging checks, while physical device validation remains pending. See [STATUS.md](STATUS.md).

On this PC open the repository root in Android Studio. The workspace uses JDK 17 for Gradle and the SDK at %LOCALAPPDATA%\Android\Sdk. After the first online Gradle sync, from PowerShell 7 run `.\verify.ps1` for core tests, APK, debug and release lint, unsigned release APK and bundle, debug signature and ZIP alignment checks. See docs/PLAY.md before distribution.

Use JDK 17 and Android SDK Platform 36 with Build Tools 35.0.0. In Android Studio open SDK Manager, select those components and Platform Tools, review the license and set ANDROID_HOME to the SDK directory. Alternatively use Android command-line tools after reviewing the terms:

    sdkmanager.bat "platforms;android-36" "build-tools;35.0.0" "platform-tools"
    .\gradlew.bat clean :core:test :app:assembleDebug :app:lintDebug

Only the JVM tests can run without an SDK. Expected debug output after a successful build is app/build/outputs/apk/debug/app-debug.apk.

Choose an owned local video, scrub the live frame preview with the trim endpoints, enter a title, optionally add looped audio and adjust original-video and music levels (`0%–100%`). Active foreground renders and unsaved fields survive screen rotation via `AndroidViewModel`. Save the draft before closing the app; replacing an active edit asks for confirmation. Render the preview, review it and export to a new local MP4. Keep source documents available.

See [ADR.md](../ADR.md), [TESTS.md](../TESTS.md) and [PRIVACY.md](../../PRIVACY.md). No production signing material belongs here.
