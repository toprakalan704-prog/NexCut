# NexCut Mobile · Android APK

Offline editor for one source video split into clips. Official Android project. Version 0.2.0-alpha03-rev4 retains dev.nexcut.studio and uses version code 11. No public release or license. The Android UI compiles and passes offline lint and packaging checks, while physical device validation remains pending. See [STATUS.md](STATUS.md).

On this PC open the repository root in Android Studio. The workspace uses JDK 17 for Gradle and the SDK at %LOCALAPPDATA%\Android\Sdk. After the first online Gradle sync, from PowerShell 7 run `.\verify.ps1` for core tests, APK, debug and release lint, unsigned release APK and bundle, debug signature and ZIP alignment checks. See docs/PLAY.md before distribution.

Use JDK 17 and Android SDK Platform 36 with Build Tools 35.0.0. In Android Studio open SDK Manager, select those components and Platform Tools, review the license and set ANDROID_HOME to the SDK directory. Alternatively use Android command-line tools after reviewing the terms:

    sdkmanager.bat "platforms;android-36" "build-tools;35.0.0" "platform-tools"
    .\gradlew.bat clean :core:test :app:assembleDebug :app:lintDebug

Only the JVM tests can run without an SDK. Expected debug output after a successful build is app/build/outputs/apk/debug/app-debug.apk.

## Editor

Tap **Open video**. Press Play and drag on the ruler to seek. Edit changes trim points. Text and Audio expose the existing title, music and level controls. Fit, Fill, Speed and the layer eyes affect the monitor only. Export retains the original aspect, speed and layers. Tap the project name to rename, save or see the installed version. Back opens the local project library. Up to five revisions per project are retained. Named projects use v3 while unnamed edits continue to write v1/v2.

**Home** lists local projects. **New project** picks a video; the open edit is saved first. The editor's back arrow returns to Home, and Back on Home returns to the open edit. Each project card can open, show earlier versions, duplicate or delete. Split appends no footage: every clip comes from one source video. Drag the gold handles on the clip under the playhead to trim it, or use Delete clip in the bar above the timeline. The lane icons on the left show or hide text, video and music in the preview only.

**Layouts.** Portrait phones use one column. Turn a phone sideways and the preview sits on the left with the timeline or the open tool on the right. On a landscape tablet (at least 720 × 560 dp) the open tool appears beside the preview and the timeline stays visible underneath. Rotating keeps the edit, undo history and playhead position.

**Settings** (⋯): optional account; privacy and network (when the app goes online, update check switch); projects and storage (sizes measured on the device, and Clear temporary files, which removes leftover export renders only and waits while an export runs); help; version and open-source licences. Captions are unavailable. Export opens temporary controls for rendering a verified preview and saving a new MP4. Keep the application in front. Use local document providers for offline work.

## Editor checks

Run these commands in PowerShell with the Android environment initialized.

    ./gradlew.bat assembleDebug :core:test
    ./gradlew.bat :app:testDebugUnitTest -PrecordEditor=true
    ./verify.ps1

The screenshot task uses test-only Roborazzi and Robolectric on API 34. The first run needs Maven artifacts including Robolectric's Android SDK jar. The reference viewport is 480 × 853 dp at 1.5× density. See [editor validation](EDITOR_ALPHA05.md) for limitations and the test matrix.

## Device checks (not yet run on hardware)

Use disposable media in a fresh install. Record the phone or tablet model and Android version.

1. Portrait: open a video, split twice, drag a trim handle, undo and redo.
2. Rotate to landscape during each step above. The edit, the undo history and the playhead stay; the timeline is reachable.
3. Landscape tablet: open Text, change the title, and confirm the timeline is still visible and the preview updates.
4. Settings → Projects & storage: the sizes appear; Clear temporary files during an export is refused; after export it frees space; projects still open.
5. Export 1080p at the source frame rate, then check the file with `ffprobe` and play it to confirm audio sync.
6. TalkBack: the trim handles, lane icons and the size chip read sensibly; system font at 200 % has no overlap.
