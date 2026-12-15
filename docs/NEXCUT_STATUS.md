# NexCut · local engineering handoff

15 December 2026 · development/v0.5.0 · base d82a9a0

The starting tree was clean. This checkout is an independent local clone. No hosted build workflow was present, only a pull request template. The original checkout, older working copies and hosted branches are unchanged. The local clone's origin points to the source checkout. Do not push to it.

## Implemented

**Studio 0.5.0-dev** uses .NET 10 WPF win-x64 with locked NuGet dependencies and restricted FFmpeg 9.1 workers. Previously, export was fixed to landscape 30 fps and used a 256-pixel capability check. Ctrl+E now exposes resolution, cadence, canvas, codec, quality, bitrate and size. The first video sets project cadence. A bounded sample of packet timestamps flags likely VFR. The first visual supplies the default canvas. Capability trials use the requested size, codec and rate. A failed hardware path retries software with the same settings. Completed video must pass metadata, timing and decode checks before the no-overwrite move.

Test device runs a cancellable synthetic render and records one local result. Recover lists the atomic autosave plus eight checksummed revisions. Applied changes are saved immediately. Unapplied inspector text is not persisted. Studio's native JSON remains schema 2 with the existing v1 migration.

**Mobile 0.1.0-alpha03**, code 4, minSdk 26 and target 36, is one revision newer than the supplied estimate. Kotlin, Compose and Media3 remain in place. The single AtomicFile draft migrates to an app-private project store with five verified revisions per project, autosave after 1.2 seconds of idle time for persistent sources, recovery, duplicate and confirmed delete. Project grants are retained across history. The export screen includes five presets, AVC/HEVC and three qualities. MediaCodec capability checks precede Media3. The temporary result is checked with MediaExtractor and frame decode. Android 10+ thermal callbacks warn at severe and stop at critical. Device behavior is pending.

**Shared and infrastructure** include an export schema, a references-only archive implementation and fixture, an isolated migration test and a Cloudflare staging checklist. No live changes. [Validation and build commands](TEST_MATRIX.md) · [Dependencies](DEPENDENCIES.md) · [Security](SECURITY.md).

## Risks and next work for Antigravity

1. **High — Android runtime.** Connect a disposable API 26–28 target and a modern device with USB debugging enabled. Check adb devices, install the debug build on a fresh profile, and run docs/TESTS.md. Do not uninstall an existing build to work around a signing mismatch. Verify portrait rotation, actual codec/bitrate selection, silent clips, URI aliases, legacy migration, cancellation and recovery under storage pressure. The job remains foreground UI scoped. No mediaProcessing service, explicit FPS override, sustained thermal throttling or Android benchmark cache yet.
2. **High — release gate.** These are unsigned Windows and debug Android evaluation builds. The existing media tools are GPL. Never publish until source obligations, patent review, licenses, signing and clean-machine installation tests are complete. No signing key requested or generated for release.
3. **Medium — export fidelity.** The synthetic benchmark times a short filtered encode, not an entire project or a sustained workload. No automatic ladder, multi-adapter scoring or persistent fingerprint. QSV won the first successful trial here. Test on another PC and compare per-adapter throughput. VFR detection samples only the start. Rotation metadata, arbitrary display aspect, long sync, bitrate/level compliance and HDR need more validation. Studio blocks detected PQ/HLG in the video export dialog. The fixed 360p preview may differ from output.
4. **Medium — project interchange.** Implement lossless native readers using shared/project.json and shared/exchange.py. No native archive integration or portable media copies yet. Verify unknown-field retention before migrating a real project. Confirm storage cost of immediate Studio snapshots on slower disks.
5. **Deferred services and captions.** No account or sync code is wired. The checkout's offline rules exclude registration and inference in this build. Do not enable account UI via configuration alone. See infra/README.md for the separate provider setup, consent and deletion gates. A subsequent local-caption change needs a reviewed native integration, model license, pinned checksum and offline device tests. No audio or media was sent to a service. New transitions, speed ramps, keyframes and color tools remain future work.

## Changed files

The patch is based on d82a9a0. The application code, fixtures and handoff are in this working tree. The accompanying checksums cover deliverables outside Git.

- app/src/main/java/dev/nexcut/studio/Render.kt
- app/src/main/java/dev/nexcut/studio/Studio.kt
- app/src/main/java/dev/nexcut/studio/VideoMode.kt
- core/src/main/kotlin/Drafts.kt
- core/src/test/kotlin/DraftsTest.kt
- docs/android/README.md
- docs/android/STATUS.md
- docs/DEPENDENCIES.md
- docs/NEXCUT_STATUS.md
- docs/SECURITY.md
- docs/TEST_MATRIX.md
- infra/cloudflare/staging.example.json
- infra/README.md
- infra/supabase/.gitignore
- infra/supabase/isolation.mjs
- infra/supabase/migrations/20261215140752_preferences.sql
- PRIVACY.md
- README.md
- shared/exchange.py
- shared/export.schema.json
- shared/project.json
- shared/README.md
- shared/test_exchange.py
- windows/BenchmarkCache.cs
- windows/Checks.cs
- windows/Engine.cs
- windows/ExportDialog.xaml
- windows/ExportDialog.xaml.cs
- windows/ExportPolicy.cs
- windows/Project.cs
- windows/Setup.iss
- windows/Studio.xaml
- windows/Studio.xaml.cs
- windows/Test.ps1
- windows/WindowChecks.cs
