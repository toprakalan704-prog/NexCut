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
