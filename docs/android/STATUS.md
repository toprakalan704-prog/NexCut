# NexCut Mobile · 0.1.0-alpha05

Editor-only preview, version code 6. See [the alpha05 report](EDITOR_ALPHA05.md) for evidence and limitations. No device playback or public release is claimed.

## Historical alpha03 baseline

Private alpha 0.1.0-alpha03, code 4. The clean offline Gradle build (`verify.ps1`) produced a debug APK, unsigned standalone release APK and unsigned AAB. Nine JVM tests passed (including v1/v2 audio-gain draft compatibility). Both debug and release lint reports reported zero errors and zero warnings. The merged release requests only its own receiver permission, with no `INTERNET`, `ACCESS_NETWORK_STATE` or storage permissions.

Version 0.1.0-alpha03 moves active `Transformer` rendering and preview state into `StudioState : AndroidViewModel` (surviving screen rotation and picker recreation), mounts live `ExoPlayer` source scrubbing before render, supports transient document providers when `takePersistableUriPermission` is declined, prunes unused persisted URI grants, deletes incomplete SAF export documents on write failure, enables OpenGL HDR-to-SDR tone-mapping (`Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL`), adds `0%–100%` original-video and looped-music volume sliders (`ChannelMixingAudioProcessor`), and asks before replacing an active edit.

The local export build adds per-project history, an encoder capability check, AVC/HEVC settings, thermal callbacks and post-render checks. These changes remain untested on hardware.

The unsigned APK passed package, version, permission and ZIP alignment inspection, with 16 KiB LOAD alignment on all four packaged ABIs. `Test-AndroidSignature.ps1` passed 5/5 certificate and tamper-rejection checks. No production key was used, and no physical device runtime tests have been executed yet (`0/48` pending). Review the [submission draft](APKMIRROR.md) and [device plan](../TESTS.md) before distribution.
