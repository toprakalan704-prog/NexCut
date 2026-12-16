# Preview music and scrubbing fix · branch ani/preview-audio-scrub

Local box branch on top of the alpha05 working tree (baseline commit 973094d). Version stays 0.1.0-alpha05 (code 6); the project bumps versions per alpha checkpoint, not per change. Not tested on a phone.

## Changes

- `LivePreview` keeps the two-player design. Music is no longer paused on every video seek. While the timeline is dragged, music keeps playing and follows the finger; realignments are limited to one per 120 ms and only when drift exceeds 100 ms. While paused and not scrubbing, music stays paused but is seeked to the matching position, so Play starts in sync.
- Music starts when Play is tapped (`playWhenReady`), not only after the video reports `isPlaying`.
- Both players use media `AudioAttributes`; only the video player handles audio focus.
- Dragging uses Media3 1.8.0 scrubbing mode (`ExoPlayer.setScrubbingModeEnabled`, confirmed present in the 1.8.0 AAR) plus `SeekParameters.CLOSEST_SYNC`, with at most one video seek per display frame and only the newest position. Release does one `EXACT` seek and lines the music up once. Taps, accessibility seeks and the ±5 s buttons stay exact.
- Rendered preview: the separate music player now loads the edit's music. It stays silent and paused while the rendered file plays (its audio already contains the mix), and plays while the rendered preview is paused and scrubbed. Scrubbing mode mutes the video player's audio, so the rendered file's own audio is silent during a drag either way.
- Pure decision logic moved to `core` (`PreviewSync`, `LatestSeek`) with unit tests.

## Evidence (Linux box, JDK 17.0.21, SDK 36, build-tools 35.0.0)

| Check | Result |
|---|---|
| Baseline `:core:test` / `:app:testDebugUnitTest` / `assembleDebug` | PASS, 16 core + 5 app tests |
| After fix, clean `:core:test` | PASS 25 (16 existing + 9 new PreviewSync tests) |
| After fix, `:app:testDebugUnitTest` | PASS 5 |
| After fix, `assembleDebug` | PASS |
| `lintDebug` | 0 errors, 9 warnings (dependency-version notices only) |
| Device playback, audio sync, scrub latency | NOT RUN |

## Phone checks needed

Play with music and confirm music starts with the video. Pause and drag the timeline: music should be heard and follow the finger. Drag while playing. Release and check the frame is exact and music is in sync. Tap the ruler and use ±5 s. Try speeds other than 1x, trim changes, loop boundaries of short music, hide/restore the audio layer, the rendered preview, rotation and backgrounding. Watch for scrub lag on a 4K source.

## Follow-ups

- Prototype a single Media3 `CompositionPlayer` fed by `RenderKt.composition` so preview and export share one mix.
- The build is still `debuggable`; measure lag on a non-debuggable build.
- Preview decodes the source at full resolution; consider a preview proxy for 4K.
