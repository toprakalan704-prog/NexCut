# Cutvia Handoff (`redesign/editor-v2`)

Branch: `redesign/editor-v2` (branched from `step1/prep-and-fixes` @ `d7c22e1`).  
Design system: **Obsidian Signal** (Dark-first `#090A0E` darkroom + Signal Coral `#FF5E4D` + semantic multi-track color coding) with **Studio Paper** (`#F6F6F3` / `#DC3B2A`) Light theme. Zero Pro crowns, paywalls, ads, or watermarks.

---

## Done

### 1. Research & Design Exploration
- Studied real CapCut and Alight Motion official pages, screenshots, and YouTube tutorials; saved links and UX takeaways in [docs/REFERENCES.md](docs/REFERENCES.md) (ideas only — all icons, layout geometry, palette, and motion identity are original to Cutvia).
- Created and compared 3 distinct mockups in `docs/mockups/`:
  - `v2-concept-a-obsidian-signal.png` (**Picked & built**)
  - `v2-concept-b-nordic-prism.png`
  - `v2-concept-c-kinetic-amber.png`

### 2. Cutvia Core & Android 17 Mobile (`core/`, `app/`)
- **Core engine** (`core/src/main/kotlin/`):
  - `SpeedCurve.kt`: multi-point speed ramps (`Normal`, `Montage`, `Hero`, `Bullet`, `Jump Cut`, `Flash In`, `Flash Out`) with quadrature duration & inverse source-time mapping.
  - `ChromaKey.kt`: `ChromaKeySpec`, `ChromaKeyMath`, `StickerKind` (8 vector stickers), `VideoEffectKind` (6 timed GPU effects).
  - `BeatDetector.kt`: deterministic peak-normalized energy-flux beat detector + manual beat marker toggle; wired directly into `TimelineSnap` (`Snap.kt`).
  - `Look.kt`, `TitleMotion.kt`, `Keyframes.kt`, `Compositing.kt`, `Edit.kt`, `Clips.kt`: 10 looks (`Original`, `Vivid`, `Warm`, `Cool`, `Cinema`, `Teal & Orange`, `Emerald`, `Sunset`, `Noir`, `Fade`), `TitleStyle.Neon`/`Editorial`, `TitleAnimation.Bounce`, `MaskShape.Split`, `LayerKind.Sticker`/`Effect`, `CubicBezierCurve.presets` (incl. overshoot/snap), multi-source clips (`appendClip`), and backward-compatible v8 serialization.
- **Real Preview + Export parity & MediaCodec fallback** (`Effects.kt`, `Render.kt`, `LivePreview.kt`):
  - Unified GPU OpenGL ES 2.0 `CutviaVideoShaderEffect` applies Chroma Key (with spill suppression), soft feathered Masks (Rectangle/Circle/Split), 6 timed Video Effects, and Wipe transitions identically in BOTH ExoPlayer live preview AND Media3 `Transformer` MP4 export.
  - `CodecFallback` + paused first-frame flush (`LivePreview.kt` + `Render.kt`): keeps real hardware decoders first on healthy phones, automatically falls back when a faulty/emulator decoder (`c2.goldfish.h264.decoder`) fails mid-stream, and flushes the first decoded frame on `STATE_READY` after cuts so the preview never sits black.
  - `SpeedCurveProvider` applies speed-curve ramps in export; `LivePreview` tracks speed-curve playback and independent audio fade-in/out envelopes in real time.
  - `FilterThumbnails.renderLook` generates real live filter preview thumbnails from the active video frame.
- **Android UI redesign** (`app/src/main/java/dev/nexcut/studio/editor/`, `ui/theme/`, `Studio.kt`):
  - **Home screen**: Quick Start by Aspect Ratio (`9:16`, `16:9`, `1:1`, `4:5`), large real-thumbnail project cards with aspect/duration/clip/keyframe badges, resume bar, Dark/Light toggle with synced Android status/navigation bar icon contrast (`SystemBarStyle`).
  - **Multi-track sliding timeline**: fixed center playhead with sliding tracks (`T1`, `FX`, `V1`, `A1`, `A2`), two-finger pinch-to-zoom, real thumbnail filmstrips, `+` append clip button at clip end, audio waveforms with fade ramps and gold beat marker diamonds, draggable layer trims, magnetic snap + haptics, compact unclipped `Fit` button.
  - **Contextual bottom toolbar**: switches automatically between Project tools (`Trim`, `Audio`, `Text`, `Stickers`, `Overlay`, `Effects`, `Filters`, `Canvas`) and Clip tools (`← Back`, `Split`, `Speed`, `Keyframes`, `Filters`, `Chroma`, `Mask`, `Blend`, `Transition`, `Trim`, `Duplicate`) when tapping a clip.
  - **Panels & Curve Editor**: compact bottom tray keeps preview AND timeline visible above it; inline diamond keyframe button (`◇`/`◆`) + prev/next + curve shortcut on every property; interactive touch-draggable Cubic Bézier curve graph with presets and Copy / Paste / Paste All; interactive Speed Curve graph; Live Filter Thumbnails; Chroma Key; Masks; Blend Modes & Transitions; Text Styles & Animations; Stickers; Effects; Audio Fades + Auto-Detect Beats; honest device-gated Export Sheet.

### 3. Cutvia Windows 11 Studio (`windows/`)
- Cohesive 3-pane top (`Media Library` | `Preview` | `5-tab Visual Inspector`) + full-width multi-track timeline (`T1`, `FX`, `V1`, `A1`, `A2`) bottom workspace in Obsidian Signal Dark and Studio Paper Light.
- Visual Inspector tabs (`Color`, `Motion`, `Key/FX`, `Text`, `Audio`): live `WriteableBitmap` filter thumbnails from real clip frames, interactive mouse-draggable Cubic Bézier easing curve graph with presets & Copy/Paste, Speed Curve presets + graph, Chroma Key (`colorkey` in FFmpeg preview & export), 5 real FFmpeg Video FX, Masks, Blend Modes, distinct Cut Transitions, Text Styles & Animations, independent Fade-In / Fade-Out, and manual (`M`) + Auto-Detect Beat Markers.
- Home screen overlay (`Projects`) with Quick Start aspect cards (`16:9`, `9:16`, `1:1`, `4:5`), real high-res video/photo thumbnails on every project card, autosaves grouped cleanly under one project (`"2 clips · 9 autosaves saved"`), and zero technical `"SHA-256 Verified"` or `"Auto-Recovered"` badges.
- Keyboard shortcuts (`Ctrl+B`/`S` Split, `M` Beat marker, `Ctrl+Wheel` zoom, `I`/`O`, `J`/`K`/`L`, `F1` shortcut sheet).

---

## Visible Button & Feature Audit (Zero Fake Features)

Every visible button, tab, toggle, and dialog across both Cutvia Android and Cutvia Windows was audited end-to-end (UI → model → preview → export). Every mismatch or half-wired control found was fixed or hidden:

| Platform | Issue Found During Audit | Resolution |
|---|---|---|
| **Android** (`Panels.kt`) | `+ Audio` button in `LayersPanel` added extra `LayerKind.Audio` tracks that were exported by `Render.kt` but not simultaneously played in `LivePreview.kt`. | **Hidden** from `LayersPanel`; soundtrack + fades + ducking + beats live cleanly in the `Audio` panel, which plays identically in both preview and export. |
| **Android** (`LivePreview.kt`, `Render.kt`) | Emulator/faulty hardware decoder (`c2.goldfish.h264.decoder`) threw `MediaCodecVideoDecoderException` mid-stream, showing black preview instead of falling back. | **Fixed** with `CodecFallback` + `setEnableDecoderFallback(true)` across both `LivePreview` and `Render`. |
| **Android** (`Timeline.kt`) | `Fit` button at the right end of the timeline toolbar clipped slightly (`Fi`) on 1080px screens when zoomed. | **Fixed** by tightening utility icon spacing (`32dp`) and using a compact `Fit` pill. |
| **Windows** (`Studio.xaml`, `Studio.xaml.cs`) | Timeline end-of-track `＋` button (`TimelineAppendBtn`) called `Import`, which only added media to the Media Library if clips already existed on V1 instead of appending to the timeline. | **Fixed** with a dedicated `AppendToTimeline` handler that imports chosen media AND appends clips directly to `V1`. |
| **Windows** (`ExportDialog.xaml.cs`, `Studio.xaml.cs`) | `ExportDialog` ignored `model.CanvasAspect` (`16:9`/`9:16`/`1:1`/`4:5`) and lacked a `4:5` option, risking aspect mismatch between preview and export. | **Fixed** by passing `model.CanvasAspect` into `ExportDialog` and adding `"4 : 5"`. |
| **Windows** (`Engine.cs`) | `TransitionIn` modes 2 (`Dip to Black`), 3 (`Flash Cut`), and 4 (`Soft Fade`) all mapped to identical black fades, and `#RRGGBB` hex chroma colors could miss FFmpeg's `0xRRGGBB` prefix. | **Fixed** distinct FFmpeg filters (`Crossfade`, two-sided `Dip to Black`, white `Flash Cut`, `0.65s` `Soft Fade`) and normalized `#RRGGBB` → `0xRRGGBB`. |

---

## Real Running-App Proof & Verification

### 1. Screen Recordings (`docs/video/`)
- **Cutvia Mobile on Android 17 emulator** ([docs/video/cutvia-android-demo.mp4](docs/video/cutvia-android-demo.mp4)): **`76.8s`** (`2.85 MB`, `540×1200` H.264) — live capture in Dark Obsidian Signal showing Home (Dark ↔ Light ↔ Dark), `16:9` Quick Start import, **real golden-hour clip visibly playing**, midpoint split (`Clip 2/2`), Keyframe Bezier curve presets, text (`Cutvia v2`), live filter thumbnails (`Vivid`), real Media3 Transformer render (`Rendered`, `3.93 MB`), and playback of the finished rendered video.
- **Cutvia Studio on Windows 11** ([docs/video/cutvia-windows-demo.mp4](docs/video/cutvia-windows-demo.mp4)): **`72.7s`** (`0.99 MB`, `1280×800` 20fps H.264) — live capture of the redesigned Home screen (real thumbnails, grouped autosaves, Dark ↔ Light), importing `scenic.mp4` + `bed.wav` + `harbour.jpg`, split at `4.0s`, interactive Cubic Bézier curve + Copy + Speed Curve ramp (`Montage`), Editorial title, live filter thumbnails (`Teal & Orange`), Vignette + Flash Cut transition, Auto-Detect Beats, 360p preview playback, synced Export Dialog, and real 720p MP4 export (`9.61s`, `6.94 MB`).

### 2. Real Exported MP4 Verification (Picture, Sound & Baked-In Edits)
- **Cutvia Android exported MP4** (`Cutvia.mp4` saved to `/sdcard/Download/Cutvia.mp4` via Media3 `Transformer` + SAF `Save MP4`, pulled and verified):
  - `ffprobe`: `1280×720` H.264 `30 fps` (`300` frames, `10.05s`, `7.81 MB`) + `aac` `48000 Hz` stereo (`471` frames).
  - Audio energy (`ffmpeg volumedetect`): non-silent real audio (`mean_volume: -43.5 dB`, `max_volume: -34.3 dB`).
  - Visual frame inspection (`2.0s` & `6.5s`): confirmed colorful moving frames, `Vivid` color grade, and crisp `Cutvia v2 Proof` title baked directly into the exported video with zero watermark.
- **Cutvia Windows exported MP4** (`cutvia-windows-exported.mp4` rendered by `Cutvia.exe` FFmpeg pipeline):
  - `ffprobe`: `1280×720` H.264 `30 fps` (`288` frames, `9.61s`, `7.36 MB`) + `aac` `48000 Hz` stereo (`452` frames).
  - Audio energy (`ffmpeg volumedetect`): non-silent real mixed audio (`mean_volume: -42.8 dB`, `max_volume: -32.8 dB`).
  - Visual frame inspection (`1.5s` unedited Clip 1 vs `5.5s` edited Clip 2): confirmed Clip 2 is visibly zoomed in (keyframed Zoom In), graded with `Teal & Orange`, framed with dark `Vignette`, and overlaid with `Cutvia Studio v2 · Live Export Proof` baked into the pixels.

### 3. Full-Size Dark & Light Screenshots (`docs/screenshots/`)
- **Android 17 (Dark & Light)**: `android-home-dark.png`, `android-home-light.png`, `android-editor.png`, `android-editor-light.png`, `android-clip-tools.png`, `android-keyframes-curve.png`, `android-keyframes-graph.png`, `android-speed-curve.png`, `android-filters.png`, `android-chroma-key.png`, `android-export.png`, `android-export-light.png`.
- **Windows 11 (Dark & Light)**: `windows-home.png`, `windows-home-light.png`, `windows-editor.png`, `windows-editor-light.png`, `windows-editor-curves.png`, `windows-export.png`, `windows-export-light.png`, `windows-shortcuts.png`.
- **Website (PC & Phone)**: `site-pc.png` (`1440×900`), `site-phone.png` (`390×844`).

### 4. Automated Tests & Website Audit
- **Gradle (`:core:test`, `:app:testDebugUnitTest`, `:app:assembleDebug`, `:app:lintDebug`)**: **PASS** (0 Kotlin warnings).
- **Windows Studio (`dotnet build -c Release -p:StudioTests=true -p:RestoreLockedMode=true` + `windows/Test.ps1`)**: **PASS** (0 C# warnings/errors; 180/180 preview frames, QSV + `libx264`, 9/9 A/V sync, Audio Lab, Media Hub, v2 feature checks).
- **Cutvia Website (`site/` & `site/dist/`)**:
  - Updated screenshots to real v2 Windows + Android 17 GPU captures and updated EN + TR copy to match real v2 features (Windows installer remains honestly marked `"Windows: coming soon"`).
  - `node --test site/site.test.mjs`: **4/4 PASS**.
  - Headless Edge CDP audit across all 10 EN/TR routes at PC (`1440×900`) and mobile (`390×844`) widths: **0 px horizontal overflow**, **0 overlapping buttons/cards**, **31/31 local assets HTTP 200**, live APK download & GitHub Releases link **HTTP 200**, Dark ↔ Light theme switch verified on both widths.

---

## Half Done / Limitations

- **Physical phone (`R5GYC1NG5FR`, `SM_S731B`)**:
  - Recorded old build (`dev.nexcut.studio`, `0.3.0-alpha01`, `versionCode=12`, `CN=Android Debug`, SHA-256 `95cd3fd82cca1975e7da47af05336682ee761c0e5260a717d02fd367cb384a1a`), uninstalled ONLY that package per Teto's approval, and installed the new debug build (`0.3.0-alpha01`, `versionCode=12`, SHA-256 `e2b0b4884716231001e35e6c3e4439642298230434813f5fc1852421ce0e6dcd`).
  - Launched `dev.nexcut.studio/.Studio` with **zero crashes** in `logcat -b crash`, but the screen was asleep/locked (AOD only), and the phone disconnected from ADB before unlocked on-device screenshots could be captured. Nothing else on the phone was opened, modified, or uninstalled.
- **Android simultaneous multi-video compositing**: Single primary video track + GPU `CutviaVideoShaderEffect` (Chroma Key, Masks, timed Video Effects, Wipe transitions) + animated Text/Sticker/Image/Video overlay layers work in preview and export; multi-audio layer tracks remain intentionally scoped to the single soundtrack track (`Audio` panel) so preview and export stay 100% identical.
- **Windows public installer release**: Cutvia Studio runs and exports cleanly locally on Windows 11, while the public site honestly shows `"Windows: coming soon"` until a signed release is approved.

---

## Waiting for Teto

1. **Unlocked phone screenshots**: Both new debug builds are installed on `R5GYC1NG5FR`; plug the phone back in unlocked if you want me to open Cutvia & Ozvia on-device, capture real phone screenshots, and check `logcat` live.
2. **Merge / Release / Deploy / App ID**: Pushed only to `redesign/editor-v2` (never `main`). No release, website deploy, merge, or `applicationId` change (`dev.nexcut.studio`) was performed, and signing keys were never opened.
