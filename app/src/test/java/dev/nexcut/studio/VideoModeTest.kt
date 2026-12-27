@file:Suppress("UnsafeOptInUsageError")
package dev.nexcut.studio

import androidx.media3.common.audio.SpeedChangingAudioProcessor
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.TimestampAdjustment
import androidx.media3.transformer.Composition
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class VideoModeTest {
    private val app get() = RuntimeEnvironment.getApplication()

    @After fun tearDown() {
        EncoderCaps.testProfiles = null
    }

    @Test fun estimateSourceFpsHandlesVfrSingleFramesAndInvalidInputs() {
        assertEquals(60.0, VideoMode.estimateSourceFps(frames = 300, durationMs = 0L, captureFps = 60.0), 0.0)
        assertEquals(30.0, VideoMode.estimateSourceFps(frames = 300, durationMs = -100L, captureFps = null), 0.0)
        assertEquals(60.0, VideoMode.estimateSourceFps(frames = 600, durationMs = 10_000L, captureFps = 30.0), 0.0)

        // VFR average (e.g., 473 frames over 10s = 47.3 fps)
        val vfrFps = VideoMode.estimateSourceFps(frames = 473, durationMs = 10_000L, captureFps = 60.0)
        assertEquals(47.3, vfrFps, 1e-4)
        val vfrFacts = SourceFacts(1080, vfrFps)
        assertTrue(ExportPlan.needsOriginalChoice(vfrFacts))
        assertEquals(47.3, ExportPlan.outputFps(ExportSettings(1080, null, false, 60), vfrFacts), 1e-4)

        // Single-frame still photo must not drop to ~0.1 fps
        assertEquals(30.0, VideoMode.estimateSourceFps(frames = 1, durationMs = 10_000L, captureFps = null), 0.0)
        assertEquals(30.0, VideoMode.estimateSourceFps(frames = 0, durationMs = 5_000L, captureFps = Double.NaN), 0.0)
        assertEquals(30.0, VideoMode.estimateSourceFps(frames = 0, durationMs = 5_000L, captureFps = 999.0), 0.0)
    }

    @Test fun verticalRotationAndHdrToneMappingArePreservedInComposition() {
        // 9:16 vertical clip (1080x1920), rotated or portrait
        assertEquals(9f / 16f, PreviewFit.aspect(1920, 1080, 1f, 90)!!, 1e-4f)
        assertEquals(9f / 16f, PreviewFit.aspect(1920, 1080, 1f, 270)!!, 1e-4f)

        val verticalProbe = SourceProbe(1080, 1920, SourceFacts(1080, 60.0), hasAudio = true, isHdr = true)
        val (w, h) = verticalProbe.outputSize(1080)
        assertEquals(1080 to 1920, w to h)

        val edit = Edit(
            source = "content://video/vertical_hdr",
            duration = 20_000L,
            title = "Vertical HDR",
            canvas = Canvas.Tall,
            fillCanvas = true,
            mask = MaskSpec(MaskShape.Vignette),
            keyframes = listOf(
                KeyframeTrack(KeyframeProperty.Scale, listOf(Keyframe(0L, 1f), Keyframe(2000L, 1.15f))),
                KeyframeTrack(KeyframeProperty.Brightness, listOf(Keyframe(0L, 0f), Keyframe(2000L, 25f)))
            )
        )
        val mode = VideoMode(w, h, "video/hevc", 18_000_000, 60.0, 60.0, expectAudio = true)
        val comp = edit.composition(app, mode)

        assertEquals(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL, comp.hdrMode)
        val videoEffects = comp.sequences.first().editedMediaItems.first().effects.videoEffects
        assertTrue(videoEffects.any { it is KeyframedRgbMatrix })
        assertTrue(videoEffects.any { it is KeyframedMatrixTransformation })
        assertTrue(videoEffects.any { it is Presentation })
        assertTrue(videoEffects.any { it is OverlayEffect })
    }

    @Test fun multiClipSpeedTransitionsLayersAndLongClipComposition() {
        val twoHoursMs = 2L * 3600L * 1000L
        var edit = Edit(
            source = "content://video/long_clip",
            duration = twoHoursMs,
            audio = "content://audio/bgm",
            videoGain = 90,
            audioGain = 50,
            fadeMs = 1500,
            autoLevel = true,
            duckMusic = true
        )
        edit = requireNotNull(edit.split(0, 3_600_000L))
        edit = requireNotNull(edit.setClipSpeed(0, 2f))
        edit = requireNotNull(edit.setClipTransition(1, Transition(TransitionType.DipToBlack, 800L)))
        edit = requireNotNull(
            edit.addLayer(
                Layer(
                    id = "sfx-1",
                    kind = LayerKind.Audio,
                    name = "SFX",
                    startMs = 5_000L,
                    endMs = 15_000L,
                    sourceUri = "content://audio/sfx",
                    speed = 1.5f
                )
            )
        )

        val mode = VideoMode(1920, 1080, "video/avc", 14_000_000, 60.0, 30.0, expectAudio = true)
        val comp = edit.composition(app, mode)

        assertEquals(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL, comp.hdrMode)
        // Primary video + looped music + audio layer = 3 sequences
        assertEquals(3, comp.sequences.size)

        val clip0 = comp.sequences[0].editedMediaItems[0]
        assertTrue(clip0.effects.audioProcessors.any { it is SpeedChangingAudioProcessor })
        assertTrue(clip0.effects.videoEffects.any { it is TimestampAdjustment })
        assertTrue(comp.effects.audioProcessors.any { it is ShapeAudioProcessor })
    }

    @Test fun encoderCapsGates2K120And4K60StrictlyOnHardwareAndPerformancePoints() {
        val probe = SourceProbe(3840, 2160, SourceFacts(2160, 120.0), hasAudio = true)

        // Case 1: Only software encoder claims 2K@120 and 4K@60 -> must be rejected!
        EncoderCaps.testProfiles = listOf(
            EncoderCaps.CodecProfile(
                name = "c2.android.hevc.encoder",
                mime = "video/hevc",
                hardwareAccelerated = false,
                bitrateRange = 100_000..100_000_000,
                supportsSizeAndRate = { _, _, _ -> true },
                supportsPerformancePoint = { _, _, _ -> true }
            ),
            EncoderCaps.CodecProfile(
                name = "c2.vendor.avc.hw",
                mime = "video/avc",
                hardwareAccelerated = true,
                bitrateRange = 500_000..40_000_000,
                supportsSizeAndRate = { w, h, fps -> maxOf(w, h) <= 1920 && fps <= 60.5 },
                supportsPerformancePoint = { w, h, fps -> maxOf(w, h) <= 1920 && fps <= 60 }
            )
        )

        assertFalse(EncoderCaps.supports("video/hevc", 2560, 1440, 120.0))
        assertFalse(EncoderCaps.supports("video/hevc", 3840, 2160, 60.0))
        assertTrue(EncoderCaps.supports("video/avc", 1920, 1080, 60.0))

        val gate2k = EncoderCaps.gate(probe, ExportSettings(1440, 120, true, 70))
        assertFalse(gate2k.supported)
        assertTrue(gate2k.reason!!.contains("2K (1440p) at 120 fps") && gate2k.reason!!.contains("hardware"))

        val gate4k = EncoderCaps.gate(probe, ExportSettings(2160, 60, true, 70))
        assertFalse(gate4k.supported)
        assertTrue(gate4k.reason!!.contains("4K at 60 fps") && gate4k.reason!!.contains("hardware"))

        // Case 2: Hardware HEVC supports 4K@60 (PerformancePoint misses 2K@120) -> 4K@60 allowed, 2K@120 gated
        EncoderCaps.testProfiles = listOf(
            EncoderCaps.CodecProfile(
                name = "c2.vendor.hevc.hw",
                mime = "video/hevc",
                hardwareAccelerated = true,
                bitrateRange = 500_000..80_000_000,
                supportsSizeAndRate = { w, h, fps -> maxOf(w, h) <= 3840 && fps <= 120.0 },
                supportsPerformancePoint = { w, h, fps ->
                    if (maxOf(w, h) >= 2560 && fps > 60.0) false else maxOf(w, h) <= 3840 && fps <= 60.5
                }
            )
        )
        assertTrue(EncoderCaps.gate(probe, ExportSettings(2160, 60, true, 75)).supported)
        assertFalse(EncoderCaps.gate(probe, ExportSettings(1440, 120, true, 75)).supported)

        // Case 3: Hardware HEVC covers both 2K@120 and 4K@60
        EncoderCaps.testProfiles = listOf(
            EncoderCaps.CodecProfile(
                name = "c2.flagship.hevc.hw",
                mime = "video/hevc",
                hardwareAccelerated = true,
                bitrateRange = 500_000..120_000_000,
                supportsSizeAndRate = { _, _, _ -> true },
                supportsPerformancePoint = { _, _, _ -> true }
            )
        )
        val presets = EncoderCaps.presets(probe, 30_000L)
        assertTrue(presets.first { it.label == "2K · 120 fps" }.supported)
        assertTrue(presets.first { it.label == "4K · 60 fps" }.supported)
    }

    @Test fun verifyThrowsWhenOutputFileMissing() {
        val mode = VideoMode(1080, 1920, "video/avc", 8_000_000, 30.0, 30.0, false)
        val missing = File(app.cacheDir, "does-not-exist.mp4")
        assertTrue(runCatching { mode.verify(missing, Edit("content://video/1", 5_000L)) }.isFailure)
    }
}
