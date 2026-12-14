# NexCut Mobile · Android APK

Offline, single-clip editor. Official Android project. Version 0.1.0-alpha02 retains dev.nexcut.studio and uses version code 3. No public release or license. The Android UI has compiled but has not been tested on a device. See STATUS.md.

On this PC open the repository root in Android Studio. The workspace uses JDK 17 for Gradle and the SDK at %LOCALAPPDATA%\Android\Sdk. After the first online Gradle sync, from PowerShell 7 run `.\verify.ps1` for core tests, APK, debug and release lint, unsigned release APK and bundle, debug signature and ZIP alignment checks. See docs/PLAY.md before distribution.

Use JDK 17 and Android SDK Platform 36 with Build Tools 35.0.0. In Android Studio open SDK Manager, select those components and Platform Tools, review the license and set ANDROID_HOME to the SDK directory. Alternatively use Android command-line tools after reviewing the terms:

    sdkmanager.bat "platforms;android-36" "build-tools;35.0.0" "platform-tools"
    .\gradlew.bat clean :core:test :app:assembleDebug :app:lintDebug

Only the JVM tests can run without an SDK. Expected debug output after a successful build is app/build/outputs/apk/debug/app-debug.apk.

Choose an owned local video, drag the trim endpoints, enter a title and optionally add audio. Save the draft before leaving or rotating. A new save replaces the single draft. Render the preview in the foreground. Review it and save to a new local MP4. Keep source documents available.

See docs/ADR.md, docs/TESTS.md and PRIVACY.md. No production signing material belongs here.
