# 16 December 2026 · UI/UX reference pass (branch claude/rev3-foundation)

Brief: `Claude_Opus_5.5_Prompt.md` with the owner's reference pack (6 Alight Motion and 6 CapCut tablet captures, used as inspiration only). Full audit, capability matrix, backlog and Stage 2 proposals: [docs/UX_AUDIT.md](docs/UX_AUDIT.md).

## Implemented and tested (NexCut Mobile 0.2.0-alpha03-rev4, versionCode 11)
- **Bug fixed:** on a phone turned sideways the timeline could not be reached. The landscape layout now puts the preview on the left and the timeline or open tool on the right.
- **Landscape tablet:** tools open beside the preview; the timeline stays visible.
- **Rotation:** the playhead position is kept (edits and undo were already kept).
- **Settings:** privacy and network statement, measured storage with a guarded Clear temporary files, help, version and open-source licences.
- **Home:** two project cards per row on landscape tablets.

## Evidence
- Android:
  - `:core:test :app:testDebugUnitTest`: 82 tests, 0 failures. New: `EditorLayoutTest`, `StorageTest`, `NoticesTest`.
  - Renders: before images are in `docs/renders/android/before-*.png`, after images in `docs/renders/*.png`. Portrait renders are unchanged.
  - `verify.ps1` in a clean worktree at 836bb43: passed (core and app tests, renders, lint, debug and release builds, bundle). Permissions: INTERNET plus the dynamic-receiver permission only. Test APK `nexcut-0.2.0-alpha03-rev4-TEST-debug.apk`, SHA-256 AF9D7903…7A4B (gitignored).
- Windows (Studio code unchanged): `windows/Test.ps1` in a fresh folder exited 0 with 128 PASS lines; A/V offsets −20 to +30 ms.

## Not done or not verified
- No physical phone or tablet. The new layouts are verified in Robolectric renders only; device checklist in `docs/android/README.md`.
- TalkBack, stylus, keyboard and mouse were not exercised. No Settings render (the account object would restore a session during the test).
- Android export has no 1440p tier yet (backlog P1). Export pipeline unchanged and not re-validated on hardware.
- Windows was not changed in this pass: about box, licences and storage figures are backlog P1.

# 16 December 2026 · Rev 3 foundation (branch claude/rev3-foundation)

Built on `ani/rev2-stabilize` (826f11e, Mobile 0.2.0-alpha02-rev2). The uncommitted website contact-email change was preserved. Feature freeze respected: no sign-in, cloud, Supabase or Cloudflare work.

## Completed and tested
- **NexCut Studio workspace redesign (Windows)**. The layout is new, not a re-skin:
  - menu bar (File, Edit, View, Tools, Help), with every item wired to an existing command;
  - quick undo/redo and a save-state indicator;
  - resizable media and inspector panels that can be hidden, and shrink on narrow windows so the preview stays usable;
  - media list with thumbnails;
  - inspector grouped into Trim, Speed and audio, Picture and Title, with an empty state when no clip is selected;
  - preview frame sized to the video, with optional safe-area guides (`G`);
  - multi-lane timeline:
    - V1 thumbnails, A1 clip waveforms, A2 soundtrack waveform;
    - a ruler you can click to seek;
    - a gold playhead, and clip widths exactly proportional to duration.
- Thumbnails and waveforms come from `windows/Visuals.cs`. They use the existing restricted worker and private `.nexcut-*` staging, are cached under `%LOCALAPPDATA%\NexCut\Studio\visuals` (pruned at 30 days or 3,000 files), and never leave the PC.
- Brand tokens live in `windows/App.xaml` and `design/BRAND.md`.
- **Evidence (Windows 11 x64, this laptop):**
  - `dotnet build -c Release`: 0 warnings, 0 errors.
  - `windows/Test.ps1` in a fresh folder: passed, 121 PASS lines, A/V offset within ±30 ms. It covers edit, recover, audio, frame accuracy, profile and Media Hub window checks against the new layout.
  - New test-only `--window-shot` check: thumbnails and waveforms loaded from fixture media.
  - Clean `Build.ps1` with Inno Setup produced `NexCut-Setup-0.5.0-dev-x64.exe` (126 MB). `VerifyRelease.ps1` passed, including the check that no test methods ship.
  - Screenshots in `docs/renders/windows/`: before at 1440 px; after at 1024, 1440 and 1920 px, with a preview, and in the light theme with guides.

## Completed and tested, second pass (same day)
- **One brand symbol:** the N mark (owner decision). `design/icon/make_icon.py` generates the Android adaptive icon, the SVG tile and `windows/NexCut.ico`.
- **NexCut Mobile 0.2.0-alpha03-rev3 (versionCode 10):**
  - a new Home screen (project library with covers, an open-project marker, and open, earlier versions, duplicate and delete);
  - the editor in brand colours, with Layers collapsed by default;
  - two misleading controls removed: Captions "Soon" and "Add clip", which replaced the video.
- **Editor layout from the mockups (third pass):** size chip and Export in the header; time, transport and speed in one row; an edit bar (Split, Delete clip, Undo, Redo, zoom); lane headers with show/hide; draggable trim handles on the selected clip; core `Edit.removeClip` with `RemoveClipTest`. Renders: `editor*.png`, including `editor-tablet.png`.
- **Contact email guard:** `site/scripts/build.mjs` refuses personal webmail addresses and never prints them. A public address can come from `NEXCUT_CONTACT_EMAIL`. The owner's local `release.config.json` edit stays uncommitted.
- **Evidence:**
  - `verify.ps1` passed in a clean worktree: core and app unit tests, render tests, lint for debug and release, debug and release builds, bundle, and the permission allow-list (INTERNET only).
  - Renders are in `docs/renders/` (`home*.png`, `editor*.png`), with the earlier versions in `docs/renders/android/before-*`.
- **Gaps:** no physical-device test; the render tests use Robolectric, not a real phone.

## Live-site privacy issue found 16 December
The production deployment at nexcutstudio.vercel.app came from a local folder deploy on 15 December, not from Git, and it published the owner's personal address on its public pages.
- **Fixed with the owner's approval:** production was rolled back to the 14 December build from `main` (dpl_9rM8AE6g…). Before the rollback, every page of that build was checked and none contains an email address.
- **Checked after the rollback, as an anonymous visitor:**
  - `/`, `/android`, `/windows` and `/guide` return 200 and contain no email address;
  - `/privacy`, `/terms` and `/delete-account` return 404, because that build predates them.
- **Still containing the address:** the former production deployment (`nexcutstudio-h8ykkzjq8-…`) and one preview from a local folder deploy (`nexcutstudio-fovr8wjgi-…`). Both are behind Vercel sign-in, so anonymous visitors are redirected. They were left unchanged by request.
- **Consequences:** the redesigned site and its policy pages are offline until a Git-built production release, which needs a non-personal contact address. Rolled back means Vercel will not auto-promote new `main` builds until production is promoted again.

## Not changed on purpose
- Snapping, free clip positioning, keyframes and extra video tracks: the engine renders one sequential track, so these controls were left out rather than faked.
- Audio Lab, Export, Media Hub, Review and Account dialogs keep their older styling. Next step: move them onto the App.xaml tokens.

## Not started this session
- Android redesign to the new mock-ups (home screen, editor panels, tablet layouts).
- Hardware-encoder validation on AMD and NVIDIA (the driver here is too old for NVENC 13.1, and there is no AMD device).
- Physical-device testing for Android.

## Decisions for the owner
1. Decided: the N mark for both apps.
2. Decided: keep the personal address private. A public project contact address is still needed before release.
3. Whether to merge `ani/rev2-stabilize` and this branch into PR toprakalan704-prog/NexCut#1, or open a separate PR.

## Files changed
`windows/Studio.xaml`, `windows/Studio.xaml.cs`, `windows/Visuals.cs` (new), `windows/App.xaml`, `windows/App.xaml.cs`, `windows/WindowChecks.cs` (test-only), `README.md`, `STATUS.md`, `CHANGELOG.md`, `design/BRAND.md` (new), `docs/renders/windows/*` (new).

# 15 December 2026 · 0.5.0-dev and 0.1.0-alpha03 hardening

- **Public status website**: Live static site deployed on Vercel at `https://nexcutstudio.vercel.app/` with zero analytics, cookies or public binary download links. All application builds remain private development artifacts (Windows unsigned, Android debug-signed/unsigned release).
- **NexCut Studio 0.5.0-dev (Windows 11 x64)**: Hardened Media Hub `Transfer` IPv6 global-unicast filtering (allowing `2001::/16` public unicast while blocking special-purpose `2001:0000::/23`, `2001:2::/48`, `2001:10::/28`, `2001:20::/28`, `2001:db8::/32` and rejecting DNS responses mixing private/loopback addresses at `ConnectCallback`); switched Intel Quick Sync to constant-quality ICQ (`-global_quality 21/23`) with a 1-frame runtime capability probe across `h264_qsv`, `h264_nvenc` and `h264_amf` plus automatic `libx264` fallback; added system/per-user lower-third font resolution, missing-media relink on project open, 360p preview preservation across clip selection, dirty inspector `Apply *` state (`Ctrl+Enter`), `Alt+Left`/`Alt+Right` clip reordering, `app.manifest` `0.5.0.0` alignment and screen-reader `AutomationProperties.Name` coverage across Studio, Audio Lab and Media Hub.
- **NexCut Mobile 0.1.0-alpha03 (Android 8+, versionCode 4)**: Moved active `Transformer` render state and preview file tracking into `StudioState : AndroidViewModel` so screen rotation and picker recreation do not abort active renders; mounted live `ExoPlayer` source scrubbing before render; wrapped `takePersistableUriPermission` for transient cloud/chat providers, pruned unused persisted URI grants and cleaned up incomplete SAF output documents on failure; enabled `Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL`; added `0%–100%` original-video and looped-music level sliders (`ChannelMixingAudioProcessor`) with backward-compatible v2 drafts; added a confirmation dialog before replacing an active edit.
- **Remaining validation gates before public release**: Physical Android device testing remains `0/48` pending hardware runs on owned media, Windows second-PC testing (including non-Intel GPU and standard-user environments) remains pending, and production code/APK signing keys remain offline outside Git.

# 14 December 2026 · Private development

Studio 0.5.0-dev includes an accessible shortcut guide and a development version in the installer and package metadata. NexCut Mobile is the Android APK project, built from app and core. See TESTING.md for scope. No public distribution or site deployment. Earlier entries describe previous builds.
# Windows 0.4.3 · 14 December 2026

W1 passed on this Windows 11 Pro x64 build 26300 laptop. Intel UHD driver 32.0.101.7088 and NVIDIA RTX 5050 Laptop driver 32.0.15.9191 were present. Free space at initial inspection was 424,431,566,848 bytes. The repository was on main at 00c5399 without a remote. Pending Engine, MixChecks, WorkerJob and MediaWorker edits were retained and developed further. No dependency version changed. The 0.4.2 documentation below is historical.

The local build includes Studio, Audio Lab and limited Media Hub reader/import functionality. No general private browser, Network Shield, SafeGuard, full performance modes or public release. Low integrity limits worker writes. NTFS is required for staging. Read access and OS-level network isolation remain open. Next test on a second PC, including software-only export, standard-user permissions, accessibility and removable-drive handling. No Android or Roblox changes.

# 13 December 2026 · Windows preview 0.4.2

W0, W1 and the W2 Audio Lab and comic presets run on the audited ASUS laptop. The shipped preview is self-contained x64. An independent player opened the exported clip, and the editor recovered an applied draft across a forced process exit. See TESTING.md for scope and limitations. This is a local test build, not a public release.

Version 0.4.2 adds editable credits for bin items and an import review with format choice and required rights confirmation. Older schema 2 builds can discard credit information when saving a project. Keep the current project copy.

## Limits and risks
- One sequential 16:9 track, one bed, up to eight extra sound layers and one autosave slot. No arbitrary video layers, free-position titles, per-edge crop or overlapping dissolves. A dip to black is the transition. Apply edits explicitly. Only committed changes recover. Undo history is session-only.
- Up to 100 assets, 48 clips, 2 hours of timeline and 20 minutes of preview. Proxy playback incurs render latency. A long render can hit the 4 GiB worker limit. Very long titles may clip. Variable frame rate, HDR, unusual rotation metadata and high-DPI accessibility need more testing. Native playback depends on Windows media features.
- Current driver API 13.0 cannot run this build's NVENC 13.1 requirement. No AMD device. Intel QSV and libx264 work. A forced encoder failure passed automatic fallback. Retry can also repeat a non-encoder I/O failure. Hardware decoding is not guaranteed.
- No hostile-file sandbox, signed release, public website update, online asset catalog or general converter. Media Hub is a static public-page reader and direct-file importer. One live search returned 10 distinct results. Transfer tests used owned fixtures. Provider changes and interactive pages may break search. Protected platforms are unsupported. See SECURITY.md. No physical Android changes this phase.
