# Cutvia Handoff (`redesign/editor-v2`)

Branch: `redesign/editor-v2` (branched from `step1/prep-and-fixes` @ `d7c22e1`).  
Design system: **Obsidian Signal** (Dark-first `#090A0E` darkroom + Signal Coral `#FF5E4D` + semantic multi-track color coding) with **Studio Paper** (`#F6F6F3` / `#DC3B2A`) Light theme. Zero Pro crowns, paywalls, ads, or watermarks.

---

## Done

### 1. Research & Design Exploration
- Studied real CapCut and Alight Motion official documentation, feature pages, and YouTube tutorials; saved links and UX takeaways in [docs/REFERENCES.md](docs/REFERENCES.md) (ideas only — all icons, layout geometry, palette, and motion identity are original to Cutvia).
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
- **Real Preview + Export parity** (`Effects.kt`, `Render.kt`, `LivePreview.kt`):
  - Unified GPU OpenGL ES 2.0 `CutviaVideoShaderEffect` applies Chroma Key (with spill suppression), soft feathered Masks (Rectangle/Circle/Split), 6 timed Video Effects, and Wipe transitions identically in BOTH ExoPlayer live preview AND Media3 `Transformer` MP4 export.
  - `SpeedCurveProvider` applies speed-curve ramps in export; `LivePreview` tracks speed-curve playback and independent audio fade-in/out envelopes in real time.
  - `FilterThumbnails.renderLook` generates real live filter preview thumbnails from the active video frame.
- **Android UI redesign** (`app/src/main/java/dev/nexcut/studio/editor/`, `ui/theme/`, `Studio.kt`):
  - **Home screen**: Quick Start by Aspect Ratio (`9:16`, `16:9`, `1:1`, `4:5`), large real-thumbnail project cards with aspect/duration/keyframe badges, resume bar, Dark/Light toggle with synced Android status/navigation bar icon contrast (`SystemBarStyle`).
  - **Multi-track sliding timeline**: fixed center playhead with sliding tracks (`T1`, `FX`, `V1`, `A1`, `A2`), two-finger pinch-to-zoom, real thumbnail filmstrips, `+` append clip button at clip end, audio waveforms with fade ramps and gold beat marker diamonds, draggable layer trims, magnetic snap + haptics.
  - **Contextual bottom toolbar**: switches automatically between Project tools (`Trim`, `Audio`, `Text`, `Stickers`, `Overlay`, `Effects`, `Filters`, `Canvas`) and Clip tools (`← Back`, `Split`, `Speed`, `Keyframes`, `Filters`, `Chroma`, `Mask`, `Blend`, `Transition`, `Trim`, `Duplicate`) when tapping a clip.
  - **Panels & Curve Editor**: compact bottom tray keeps the preview AND timeline visible above it; inline diamond keyframe button (`◇`/`◆`) + prev/next + curve shortcut on every property; interactive touch-draggable Cubic Bézier curve graph with presets and Copy / Paste / Paste All; interactive Speed Curve graph; Live Filter Thumbnails; Chroma Key; Masks; Blend Modes & Transitions; Text Styles & Animations; Stickers; Effects; Audio Fades + Auto-Detect Beats; honest device-gated Export Sheet.

### 3. Cutvia Windows 11 Studio (`windows/`)
- Redesigned into a cohesive 3-pane top (`Media Library` | `Preview` | `5-tab Visual Inspector`) + full-width multi-track timeline (`T1`, `FX`, `V1`, `A1`, `A2`) bottom workspace in Obsidian Signal Dark and Studio Paper Light (zero settings-page form layout).
- Visual Inspector tabs (`Color`, `Motion`, `Key/FX`, `Text`, `Audio`): live `WriteableBitmap` filter thumbnails from real clip frames, interactive mouse-draggable Cubic Bézier easing curve graph with presets & Copy/Paste, Speed Curve presets + graph, Chroma Key (`colorkey` in FFmpeg preview & export), 5 real FFmpeg Video FX, Masks, Blend Modes, Transitions, Text Styles & Animations, independent Fade-In / Fade-Out, and manual (`M`) + Auto-Detect Beat Markers.
- Home screen overlay with Quick Start aspect cards (`16:9`, `9:16`, `1:1`, `4:5`) and large real-thumbnail project cards.
- Keyboard shortcuts (`Ctrl+B`/`S` Split, `M` Beat marker, `Ctrl+Wheel` zoom, `I`/`O`, `J`/`K`/`L`, `F1` shortcut sheet).

---

## Verification

- **Gradle (`:core:test`, `:app:testDebugUnitTest`, `:app:assembleDebug`, `:app:lintDebug`)**: **PASS** (0 Kotlin compiler warnings; includes `CutviaV2CoreTest` and `RenderEffectsRegressionTest`).
- **Windows Studio (`windows/Test.ps1` under `pwsh`)**: **PASS** (0 C# warnings/errors; 180/180 preview frames, Intel `h264_qsv` + `libx264` fallback, 9/9 A/V sync within ±30 ms, Audio Lab, WebView2 Media Hub, plus new v2 checks: project round-trip, speed curve + chroma key + video FX + Bezier + fade-out render, and beat detector finding 10/10 beats).
- **Real Windows Screenshots (`docs/screenshots/windows-*.png`)**: Captured and visually verified (`windows-home.png`, `windows-home-light.png`, `windows-editor.png`, `windows-editor-curves.png`, `windows-editor-light.png`, `windows-export.png`, `windows-export-light.png`, `windows-shortcuts.png`).
- **Android 17 Emulator (`android17_test`, API 37)**: Installed `app-debug.apk` cleanly and walked through Home (Dark & Light), Editor, Clip Tools, Keyframes & Bezier Curve Graph, Speed Curve, Live Filters, Chroma Key, and Export with **zero crashes**. Real screenshots saved in `docs/screenshots/android-*.png` and visually inspected.
  - *Honest emulator caveat*: Under headless SwiftShader (`-gpu swiftshader_indirect`), the emulator's `c2.goldfish.h264.decoder` failed decoding the sample H.264 stream (`MediaCodecVideoDecoderException`), so the ExoPlayer preview viewport showed black with the playback error notice while thumbnails, live filter previews, timeline, and all v2 panels worked cleanly. No OpenGL shader errors occurred.
- **Physical Phone (`R5GYC1NG5FR`, Android 17)**:
  - `adb -s R5GYC1NG5FR install -r app/build/outputs/apk/debug/app-debug.apk` failed with `INSTALL_FAILED_UPDATE_INCOMPATIBLE` because the pre-existing `dev.nexcut.studio` debug build on the phone was signed with a different debug keystore (`ca43460e`).
  - Stopped immediately — did **not** uninstall anything or touch anything else on the phone.

---

## Half Done / Limitations

- **Physical phone playback/export smoke test**: Blocked only by the debug keystore signature mismatch on `R5GYC1NG5FR`.
- **Android Media3 multi-layer simultaneous blend compositing**: Single primary video track + GPU `CutviaVideoShaderEffect` (Chroma Key, Masks, timed Video Effects, Wipe transitions) + animated Text/Sticker/Image/Video overlay layers work in preview and export; advanced multi-video blend compositing stays cleanly scoped to the supported blend options shown.

---

## Waiting for Teto

1. **Phone debug install**: If you want to test this debug build on `R5GYC1NG5FR`, uninstall the previous debug install of `dev.nexcut.studio` on the phone (or point Gradle to the matching keystore) and let me know to re-run `adb install -r` and test live hardware playback/export.
2. **Merge / Release / App ID**: Branch is pushed only to `redesign/editor-v2` (never `main`). No release, deploy, merge, or `applicationId` change (`dev.nexcut.studio`) was performed.
