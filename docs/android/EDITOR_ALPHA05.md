# Editor review · NexCut Mobile 0.1.0-alpha05 (6)

This checkpoint covers the editor only. The Android package remains dev.nexcut.studio, API 26–36. The working tree started with the alpha04 music fix. The incremental patch applies to that working tree, not to an older upstream checkout.

## Visual review

The supplied editor image 551.jpg was the reference because docs/mockups/editor.png was absent. No artwork from the mockup ships in the APK.

- [Editor](../renders/editor.png) — reference-size 720 × 1280 app content, without simulated system chrome. The first pass had low-contrast text, a thick zoom bar and a clipped Add clip button. The final pass uses explicit foreground colors, a slim track, a round thumb, tighter vertical gaps and a bold Space Grotesk heading.
- [Compact](../renders/editor-compact.png) and [200% type](../renders/editor-large.png) — the center area scrolls independently. The toolbar scrolls horizontally when enlarged labels require it. Add clip can be below the fold.
- [No video](../renders/editor-empty.png) — open a video, restore a project or inspect the version. Tap the project name in the loaded editor to rename or save.

The centered live title and full-duration title track reflect the current single-title model. The playhead is proportional to 0:42 of 4:28 at 1× timeline zoom. The reference uses different illustrative positions. The UI shows a disabled Captions tab. The screenshot tests use a generated fractal still and synthetic amplitude values. Neither fixture ships in the app. The real editor requests up to twelve scaled frames and extracts music peaks from local audio in background jobs.

## Changes

- Studio now applies the dark theme and launches the editor. StudioState manages rendering and session undo. EditorFiles and EditorSession handle project storage, document pickers, state and player lifecycle. The old vertical form is removed.
- EditorScreen, Timeline, LayersList, ToolBar and QuickControls implement the pinned monitor, local trim and mix controls, ruler, seeking, zoom, layers and bottom tools. The title and audio controls and export sheet preserve current functionality pending their own design approvals.
- Names are independent of titles. Existing v1 and v2 edits remain readable. A nonempty name writes v3. Older apps cannot read v3. Avoid downgrading after saving a named draft.
- The undo stack holds up to 40 edit snapshots in memory. Switching projects clears undo. Use saved revisions after restarting. The layer eyes, playback speed and Fit/Fill only change the preview. Add clip asks to save and switch sources. No multi-clip timeline yet.
- LivePreview, PreviewMix, Render and VideoMode are unchanged. No network SDK, paywall or billing dependency was introduced. Fonts are bundled with OFL notices. Roborazzi 1.50.0 and Robolectric 4.15.1 are test-only.

## Evidence

| Check | Result |
|---|---|
| Clean verify.ps1, including release APK and AAB | PASS |
| Final offline assembleDebug, assembleRelease, bundleRelease | PASS |
| Core JVM tests | PASS 16, including four preview mix tests |
| API 34 Robolectric / Roborazzi | PASS 5, activity startup plus four layout renders |
| Debug and release lint | PASS, no issues |
| Signing and ZIP alignment | PASS, same debug certificate as alpha04, version code 6 |
| APK inventory | PASS, both fonts and licenses present, no Internet permission |
| Device install, hardware playback, audio sync, actual MediaCodec export | NOT RUN, adb devices returned no targets |

The screenshot test JVM uses an English locale to avoid Turkish case conversion in the native test library loader. This does not change the device locale. The Gradle output includes existing deprecation and redundant permission-removal notices.

## Physical phone checks still needed

Install over the matching alpha04 debug build without uninstalling. Reopen a draft. Select the low-tone video and looping high-beep track from the earlier music check. Mute the original, seek across loop boundaries, pause, rotate, hide and restore music, undo an edit and reopen the project. Confirm the waveform and thumbnails come from actual files. Render and play the MP4 externally. Test a denied URI grant, thermal cancellation and a failed save. Check 200% fonts, keyboard visibility and system navigation insets. Screenshot evidence alone does not establish those behaviors.
