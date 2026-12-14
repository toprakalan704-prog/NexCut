# Audio Lab

Open a project and press Ctrl+L, or choose **Audio Lab** above the timeline. Import files into the main media bin first. The monitor lists the timeline clips and any additional layers. The main soundtrack remains controlled by its slider in Studio.

1. Select a clip to edit its audio, or select a file under **Layer from media bin** and click **＋ Layer**. Each new layer starts at zero at 50% volume. Up to eight additional layers can overlap. Layers with offsets at or beyond the timeline end are silent.
2. Set source in/out seconds, gain (0–200%), fade length at both ends and tempo (0.5–2×). Offset applies to independent layers only. A main clip's trim and tempo also change its video duration. Set pitch in semitones from −12 to +12 independently. A value of +12 raises a 220 Hz tone to 440 Hz. Tempo alone preserves pitch.
3. Adjust the 120 Hz low shelf, 1.2 kHz mid band or 7.5 kHz high shelf within ±12 dB. Mix reverb applies to the combined output and is trimmed to timeline length. The stereo limiter controls peaks. Apply before switching channels or exporting. Applied changes autosave and are undoable in Studio. Closing without Apply discards pending field edits.
4. Choose **Render mix** for a local 48 kHz PCM preview. The waveform shows normalized, square-root-scaled peak magnitude, not a loudness meter. Click the waveform to seek, then Play. Re-render after edits. Preview is limited to 20 minutes and may use about 230 MB of temporary disk. Closing Audio Lab releases the player and deletes the preview.
5. **Export mix** includes the clips, soundtrack, layers and room effect. **Extract solo** exports the selected clip or layer with its own trim, fades, gain, tempo, pitch and EQ. It excludes timeline offset, master reverb and the other tracks. Pick a new WAV (16-bit PCM) or MP3 (256 kbps LAME) name. MP4 export in Studio uses the same mix with AAC. Sources are never rewritten.

## Implementation and rights

Windows schema 2 adds optional clip tone, a comic overlay identifier, layers and master reverb. Schema 1 files are upgraded in memory, leaving their bytes unchanged until an explicit save. The older application cannot open schema 2. Save a new copy for compatibility.

Audio.cs builds one FFmpeg graph for preview and export. The base audio is concatenated independently of video at 48 kHz. Tempo at zero pitch uses atempo. Independent pitch uses Rubber Band. Added layers are delayed by sample counts. Reverb uses afir with a deterministic, locally synthesized 0.8 s impulse and no external sample. Mix level and MP3 encoding may alter peaks. Avoid session-wide clipping instead of relying on limiting alone.

The pinned GPL build provides libmp3lame and librubberband. No new codec service or separate download is used. Review the full dependency source, build configuration and redistribution rights before release. The inventory is component-level and does not claim to enumerate all transitive FFmpeg dependencies.

## Comic overlays

Use the main clip inspector to select **Speed lines** or **Impact** and press Apply. The first lasts for the clip. The second covers its first 0.30 seconds. They use original, deterministic line geometry generated at the output size, composited before the title. The embedded presets are not an online store or third-party asset importer. See windows/assets.json for provenance and current local usage scope.
