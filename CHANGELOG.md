# Cutvia Mobile 0.3.0-alpha01 and Cutvia Studio 0.6.0-dev · test builds, not released

- Renamed from NexCut to Cutvia, with a new logo, the white, green, black and dark blue theme, and Manrope and Inter fonts.
- Mobile: color looks and sliders, canvas formats, duplicate and move for clips, a new tool bar and safe-area guides. Android 17 only.
- Studio: color looks and sliders, duplicate, safe-area guides, preview badges, a light theme to match. Windows 11 26H2 only.
- Studio: photos from phones (HDR or motion photos) no longer hang the preview and export, and all photos render much faster.
- Optional backup to your own home cloud server with Google, Microsoft or email sign-in. It replaces the Supabase sign-in.
- New website.

# NexCut Mobile 0.2.0-alpha03-rev4 · test build, not released

- versionCode 11, installs over rev3.
- Adaptive editor:
  - phones turned sideways now show the timeline (it was unreachable): preview on the left, timeline or the open tool on the right;
  - landscape tablets open tools beside the preview, so the timeline stays visible while editing text, audio or speed;
  - portrait layout unchanged.
- Rotating keeps the playhead position (edits and undo history were already kept).
- Settings reorganised:
  - Privacy & network says when the app goes online and holds the update switch;
  - Projects & storage shows the space used, measured on the device, with Clear temporary files. Clearing removes leftover export renders only, keeps a render waiting for review, and is refused while an export runs;
  - Help explains the existing tools;
  - About shows the version and the open-source licences of the bundled libraries.
- Home lists projects two per row on landscape tablets.

# NexCut Mobile 0.2.0-alpha03-rev3 · test build, not released

- versionCode 10, installs over 0.2.0-alpha02-rev2 when signed with the same key.
- Launcher icon is the N mark (gold and purple), the same symbol as NexCut Studio.
- New Home screen:
  - New project button, and local project cards with a cover frame, duration, last saved, and clip and version counts;
  - a menu on each card: open, earlier versions, duplicate, delete;
  - the open project is outlined in gold, and Back from Home returns to it;
  - the editor's back arrow now goes to Home instead of opening the projects dialog.
- Editor, laid out like the mockups:
  - header: project name, an export size chip (opens the export sheet) and a gold Export button;
  - transport: time on the left, previous / play / next in the centre, playback speed on the right;
  - timeline edit bar: Split, Delete clip, Undo, Redo and zoom;
  - lane headers for text, video and music, which show or hide each layer in the preview (replacing the Layers list);
  - the clip under the playhead has gold trim handles: drag either end and release to apply, as one undo step. Screen readers get "one second earlier/later" actions;
  - brand colours: gold selection and playhead, cyan music waveform, purple title lane;
  - the tool bar reads Trim, Text, Audio, Speed, Fit.
- Delete clip removes the clip under the playhead; the last clip cannot be deleted (core `removeClip`, with tests).
- Removed two controls that did not do what they said:
  - the disabled Captions "Soon" tool;
  - "Add clip", which replaced the whole video. Use New project on Home.
- No device testing yet.

# NexCut Studio 0.5.0-dev · Rev 3 workspace · not released

- New workspace layout:
  - menu bar with shortcuts shown;
  - quick undo/redo and a save-state indicator in the title bar;
  - resizable media and inspector panels that can be hidden;
  - a grouped inspector with an empty state.
- Timeline lanes:
  - V1 with clip thumbnails, A1 with each clip's audio waveform, A2 with the soundtrack;
  - a time ruler you can click to seek, and a gold playhead;
  - clip widths proportional to duration, with Fit (`Shift+Z`).
- Preview: the frame follows the video's aspect ratio, and safe-area and rule-of-thirds guides can be turned on (`G`).
- New shortcuts:
  - `Ctrl+N` new project, `P` render preview;
  - Page Up / Page Down for the previous or next clip;
  - single-letter shortcuts no longer fire with Shift or Ctrl held.
- Brand colours (gold `#F2C36F`, purple `#8545E8`) replace the old mint accents. The light theme uses a darker purple for labels to keep contrast.
- Thumbnails and waveforms are made locally by the restricted media worker and cached for 30 days.
- No change to the project format, export pipeline or encoder selection.

# NexCut Mobile 0.2.0-alpha02-rev2 · Box debug build, not released

- versionCode 9.
- Launcher icon: gold scissors on deep purple (reference 08), from Dr Xenon's adaptive icon set. Other branding unchanged.
- Update check is off by default until the releases repository exists. The setting stays; nothing is requested on first launch.
- Split: the Split button in the transport row cuts the clip under the playhead in two. Trim then edits the clip under the playhead; the timeline marks the cuts. Title, music, levels and fades still cover the whole video.
- Redo next to Undo. Any new edit clears redo.
- Drafts with more than one clip are saved as format 5. Unsplit projects keep the older formats, so earlier builds still open them; earlier builds cannot open split projects.
- No device testing yet.

# NexCut Mobile 0.2.0-alpha01-rev2 · Box debug build, not released

- Rev 2 Phase A (stabilization, feature freeze). versionCode 8 so a test build can replace 0.2.0-alpha01 (versionCode 7) when signed with the same key.
- Preview: music stays audible while paused and while scrubbing; timeline drags use Media3 scrubbing mode with one seek per frame and an exact seek on release (docs/android/PREVIEW_AUDIO_SCRUB.md).
- Fixed the garbled "Creating sample clip…" message in the debug-only developer tools.
- No device testing yet.

# 0.5.0-dev · Unreleased

- Added the F1 shortcut guide with focus restoration and protected editing while it is open, plus `Ctrl+Enter` inspector apply, dirty `Apply *` indicator, `Alt+Left`/`Alt+Right` clip reordering and screen-reader `AutomationProperties` across Studio, Audio Lab and Media Hub.
- Preserved rendered 360p previews across timeline clip selection and added interactive missing-media relinking when reopening `.nexcut` projects whose source files moved.
- Hardened Media Hub HTTPS IPv6/IPv4 filtering (`2001::/16` public global unicast vs IANA special-purpose ranges, plus socket-level DNS rebinding rejection of mixed private/loopback answers).
- Updated Windows hardware H.264 encoding to probe `h264_qsv` (ICQ `-global_quality 21/23`), `h264_nvenc` (`-cq 21/23`) and `h264_amf` (`-rc cqp`) at runtime with automatic `libx264` fallback, and added lower-third Windows font fallback resolution.
- Aligned Windows `0.5.0-dev` (`0.5.0.0` in `app.manifest`) across the executable, installer, SBOM and packaging checks.
- Advanced NexCut Mobile to `0.1.0-alpha03` (`versionCode 4`): `AndroidViewModel`-backed render survival across rotation, live `ExoPlayer` source scrubbing, transient SAF URI compatibility, unused URI grant pruning, orphan SAF output cleanup on failed export, OpenGL HDR-to-SDR tone-mapping, original/music gain sliders (`0%–100%`) with v2 backward-compatible drafts, and replace-edit confirmation.
- Hardened the static website (`style-src 'self'` across all pages including `/guide`) and synchronized `0.5.0-dev` / `0.1.0-alpha03` documentation.

# Change log

## 0.4.3 · 14 December 2026
- Fixed the pending media worker startup failure. Added low-integrity processing on a separate desktop, restricted pipe inheritance, bounded diagnostics, exclusive NTFS staging and restored output labels.
- Tests exercise denied writes, finished export playback and process measurements. The editor model and project schema are unchanged.

## 0.4.2 · Import review and credit records
- Choose the output format in Studio, confirm usage rights and select a new filename in the Windows Save dialog. An occupied name returns an inline warning.
- Record the source domain and optional attribution, license and reuse notes in projects and recovery. Ctrl+K edits the selected item. Undo and redo preserve the record.
- Enforce the 2 MB project limit on save as well as reopen. Earlier builds can drop credit fields on resave.

## 0.4.1 · Media Hub reliability
- Show distinct search destinations with descriptions and suppress icon and duplicate entries.
- Close an editor-launched reader after unexpected editor exit and limit progress updates during transfers.
- Test live search separately from the local fixture suite. Cover rendered link activation, cookie exceptions, tab history, active transfer cancellation and reader cleanup.

## 0.4.0 · Media Hub
- Added a temporary WebView2 reader for public pages, tabs, search and site-specific session cookies.
- Added authorized direct downloads, pause and validated range resume, cancellation, reset, conversion and local bin import.
- Added a test-only TLS fixture and native process handoff checks. Project format remains at schema 2. The reader requires the WebView2 Runtime.

## 0.3.0 · Audio Lab and comic presets · 13 December 2026
- Added mix waveform, audio extraction, WAV and MP3, independent layers, offset, tempo, pitch, three-band EQ and synthetic room reverb.
- Added two local comic overlays with recorded provenance. Added schema 1 migration and schema 2 project saves.
- Added decoded mix checks, version migration and Audio Lab window checks. Verified an upgrade from 0.2.1.

## 0.2.1 · Windows recovery update · 13 December 2026
- Retry a hardware export through software if encoding or validation fails. Refuse to publish unverified results.
- Keep unfinished same-drive renders in local app storage for recovery cleanup after unexpected exit.
- Added active-worker crash, fallback and preview frame-marker checks. Tested the per-user upgrade from 0.2.0.

## 0.2.0 · Windows local preview · 13 December 2026
- Added the x64 desktop shell, media bin, timeline, monitor, clip inspector, local draft recovery and keyboard controls.
- Added a versioned edit model and structured FFmpeg worker for proxy and H.264/AAC rendering, Quick Sync support and software fallback.
- Added a build script, unsigned per-user installer, repeatable synthetic media checks, UI restart test, dependency inventory and operational documentation.
- Preserved Android implementation and moved its CI definition out of the active workflow directory.

## 0.1-dev · Android archive
See docs/android/STATUS.md and commit 062ca1a. No mobile build in this phase.
