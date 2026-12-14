# Architecture decisions
- Keep edit validation and a versioned draft codec in a Kotlin JVM module. Android storage, screen and Media3 adapter live in app until a second consumer exists.
- Use AtomicFile for one explicit save. No database or project index yet. Move to SQLite when multiple projects require querying. The source URI is a reference, never an editing destination.
- Render a temporary MP4 with Media3 Transformer and play it in ExoPlayer. Copy the reviewed bytes on save. This trades interactive preview and extra disk space for parity. Platform codec support varies. No FFmpeg dependency until a codec gap and license review justify it.
- No network feature or browser engine in the editor. Evaluate GeckoView separately for patch cadence, memory, cookie isolation and download mediation. A process sharing the app UID alone is insufficient storage isolation.
- Pinned build baseline follows [AGP compatibility](https://developer.android.com/build/releases/agp-8-13-0-release-notes), [Media3](https://developer.android.com/media/media3/transformer) and [SAF](https://developer.android.com/training/data-storage/shared/documents-files). Recheck versions before release.
