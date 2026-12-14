# 0.5.0-dev · Unreleased

- Added the F1 shortcut guide with focus restoration and protected editing while it is open.
- Aligned Windows development version handling across the executable, installer, SBOM and packaging checks.
- Established NexCut Mobile 0.1.0-alpha01 as the Android APK project with its existing application ID.
- Prepared the two-product website and preserved the Windows 0.4.3 user guide.

# Change log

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

## 0.4.3 · 14 December 2026

Fixed the pending media worker startup failure. Added low-integrity processing on a separate desktop, restricted pipe inheritance, bounded diagnostics, exclusive NTFS staging and restored output labels. Tests now exercise denied writes, finished export playback and process measurements. The editor model and project schema are unchanged.
