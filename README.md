# Cutvia

Cutvia Studio for Windows and Cutvia Mobile for Android are free video editors that work on local files, with no watermark, ads or required account. Formerly NexCut. The two project formats are independent.

| Project | Development version | Needs |
|---|---|---|
| Cutvia Studio | 0.6.0-dev | Windows 11 version 26H2, x64 · [Build and test](HANDOFF.md) |
| Cutvia Mobile | 0.3.0-alpha01 | Android 17 · [APK project](docs/android/README.md) |
| Website | [nexcutstudio.vercel.app](https://nexcutstudio.vercel.app/) | [How it is built](docs/WEBSITE.md) |

Not released yet. Windows builds are unsigned and Android APKs are debug signed. Keep build outputs, personal media, credentials and signing keys out of Git.

Backup is optional and goes to your own [home cloud server](docs/AUTH_SETUP.md). [Every network call](docs/NETWORK.md) · [Brand](design/BRAND.md)

## Windows quick start

Run Cutvia.exe with the adjacent tools and notices. Press F1 to see shortcuts. The website has a [first-edit guide](https://nexcutstudio.vercel.app/guide).

## Media Hub

Press **Ctrl+D** to search public pages or open a direct HTTPS link. Choose **Send to Studio**, select an output format and optionally record creator, license and permitted uses. Confirm usage rights, click **Choose destination** and select a new local filename. To edit notes for any bin item, select it and press **Ctrl+K**. Credits stay in the project. Add any required attribution to the finished work yourself. The optional reader requires the installed Microsoft Edge WebView2 Runtime. Scripts, login workflows, embedded streams and automatic downloads are unavailable. See [Media Hub](docs/BROWSER.md) for the supported formats, privacy controls and limitations.

## Audio Lab and comic overlays

Press **Ctrl+L** after adding media. Mix up to eight additional timed layers, audition the waveform, change pitch independently of tempo, adjust bass, mid, treble and reverb, or export WAV and MP3. Choose Speed lines or Impact in the clip inspector for a procedural comic overlay. See [Audio Lab and assets](docs/AUDIO.md). Save new project copies to retain compatibility with older versions.

## Make a cut

1. Drop an owned MP4, MOV, WAV, FLAC, MP3, M4A, JPEG or PNG into the media bin, or press Ctrl+I. The first item starts the timeline. Double-click more items to append them. Formats are codec-dependent.
2. Select a clip. Enter source in/out seconds and press **Apply** (or **Ctrl+Enter**). Unapplied edits mark the button as `Apply *`. The inspector also supports 0.5–2× tempo, volume up to 200%, linear audio fades at both ends, centered crop up to 40%, quarter turns, a lower third, a color look with brightness, contrast and saturation, and dip to black. Apply before switching clips, playing, saving or exporting. Still images default to five seconds. Audio-only clips render on a dark canvas.
3. Drag the scrubber to an edit point and press S. Before preview it addresses the selected clip. During preview it addresses the entire timeline. Use Earlier (`Alt+Left`), Later (`Alt+Right`), Delete, Ctrl+Z or Ctrl+Y to arrange clips. The timeline has a time ruler (click it to move the playhead), a green playhead, and clip widths exactly proportional to duration. V1 shows clip thumbnails, A1 each clip's audio waveform and A2 the soundtrack. Zoom with the slider or **Fit** (`Shift+Z`). Page Up and Page Down select the previous or next clip.
4. Choose an audio-bearing asset and **Use as music**. Adjust the mix under the timeline. The bed starts at zero, plays once, and is cut at the timeline end.
5. Space builds a 360p proxy and plays it from the selected position. Subsequent presses pause and resume. Preview is rendered, not real-time compositing. Selecting a different clip preserves the rendered proxy (and seeks to that clip when paused); applying or committing an edit invalidates the proxy. Use Stop to rewind. Escape cancels a job.
6. Ctrl+S saves a .nexcut project. Ctrl+O reopens one; if a referenced source file moved, Studio offers to relink a compatible replacement file. **File › Recover autosave** offers the latest autosave and up to eight checksum-protected revisions. Project files contain references, not copies. Save a separate project before replacing an edit.
7. Ctrl+E opens video export. The default is 1080p H.264/AAC MP4 at the first video’s average cadence (30 fps for stills). Select 480p–2160p, a canvas, rate, quality and AVC or HEVC. Use Test device for a local synthetic sample. Hardware mode tries QSV, NVENC, AMF and Media Foundation before software at the same settings. A preset is not proof of device support. The 360p preview still uses 16:9 at 30 fps. Review the final export for framing and timing.

[Build and handoff](HANDOFF.md) · [Test evidence](TESTING.md) · [Limits](STATUS.md) · [Roadmap](ROADMAP.md) · [Privacy](PRIVACY.md) · [Security](SECURITY.md)

The Windows v3.0 brief governs development. Export to a local NTFS volume, then copy to removable storage if needed. Network Shield and SafeGuard remain planned. Media Hub includes a limited reader. See [Cutvia Mobile](docs/android/README.md) for the Android project. No public distribution license has been chosen.

See [engineering status](docs/NEXCUT_STATUS.md) and [validation](docs/TEST_MATRIX.md) for the local development build, including the offline Mobile project library.
