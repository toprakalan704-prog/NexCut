# NexCut Mobile · Android APK

Offline, single-clip editor. Official Android project. Version 0.1.0-alpha05 retains dev.nexcut.studio and uses version code 6. No public release or license. The Android UI compiles and passes offline lint and packaging checks, while physical device validation remains pending. See [STATUS.md](STATUS.md).

On this PC open the repository root in Android Studio. The workspace uses JDK 17 for Gradle and the SDK at %LOCALAPPDATA%\Android\Sdk. After the first online Gradle sync, from PowerShell 7 run `.\verify.ps1` for core tests, APK, debug and release lint, unsigned release APK and bundle, debug signature and ZIP alignment checks. See docs/PLAY.md before distribution.

Use JDK 17 and Android SDK Platform 36 with Build Tools 35.0.0. In Android Studio open SDK Manager, select those components and Platform Tools, review the license and set ANDROID_HOME to the SDK directory. Alternatively use Android command-line tools after reviewing the terms:

    sdkmanager.bat "platforms;android-36" "build-tools;35.0.0" "platform-tools"
    .\gradlew.bat clean :core:test :app:assembleDebug :app:lintDebug

Only the JVM tests can run without an SDK. Expected debug output after a successful build is app/build/outputs/apk/debug/app-debug.apk.

## Editor

Tap **Open video**. Press Play and drag on the ruler to seek. Edit changes trim points. Text and Audio expose the existing title, music and level controls. Fit, Fill, Speed and the layer eyes affect the monitor only. Export retains the original aspect, speed and layers. Tap the project name to rename, save or see the installed version. Back opens the local project library. Up to five revisions per project are retained. Named projects use v3 while unnamed edits continue to write v1/v2.

**Home** lists local projects. **New project** picks a video; the open edit is saved first. The editor's back arrow returns to Home, and Back on Home returns to the open edit. Each project card can open, show earlier versions, duplicate or delete. Split appends no footage: every clip comes from one source video. Drag the gold handles on the clip under the playhead to trim it, or use Delete clip in the bar above the timeline. The lane icons on the left show or hide text, video and music in the preview only. Captions are unavailable. Export opens temporary controls for rendering a verified preview and saving a new MP4. Keep the application in front. Use local document providers for offline work.

## Editor checks

Run these commands in PowerShell with the Android environment initialized.

    ./gradlew.bat assembleDebug :core:test
    ./gradlew.bat :app:testDebugUnitTest -PrecordEditor=true
    ./verify.ps1

The screenshot task uses test-only Roborazzi and Robolectric on API 34. The first run needs Maven artifacts including Robolectric's Android SDK jar. The reference viewport is 480 × 853 dp at 1.5× density. See [editor validation](EDITOR_ALPHA05.md) for limitations and the test matrix.
