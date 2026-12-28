@file:Suppress("UnsafeOptInUsageError")
package dev.nexcut.studio

import android.graphics.Bitmap
import android.graphics.Color
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class RenderEffectsRegressionTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val videoMode = VideoMode(1080, 1920, "video/avc", 8_000_000, 30.0, 30.0, true)

    private fun processFloatAudio(
        processor: AudioProcessor,
        sampleRate: Int,
        seconds: Int,
        amplitude: Float
    ): FloatArray {
        val format = AudioProcessor.AudioFormat(sampleRate, 1, C.ENCODING_PCM_FLOAT)
        val configured = processor.configure(format)
        assertNotEquals(AudioProcessor.AudioFormat.NOT_SET, configured)
        processor.flush()

        val totalFrames = sampleRate * seconds
        val input = ByteBuffer.allocateDirect(totalFrames * 4).order(ByteOrder.nativeOrder())
        repeat(totalFrames) { input.putFloat(amplitude) }
        input.flip()

        processor.queueInput(input)
        processor.queueEndOfStream()

        val outChunks = mutableListOf<Float>()
        while (true) {
            val out = processor.output.order(ByteOrder.nativeOrder())
            if (!out.hasRemaining()) break
            while (out.hasRemaining()) outChunks += out.getFloat()
        }
        return outChunks.toFloatArray()
    }

    private fun overlaySequenceItems(edit: Edit): List<EditedMediaItem> {
        val comp: Composition = edit.composition(app, videoMode)
        // Sequence 0 is primary video track; sequence 1 is the audio overlay layer (no edit.audio set).
        assertEquals(2, comp.sequences.size)
        return comp.sequences[1].editedMediaItems
    }

    @Test fun audioOverlayStartMsShiftsTimelineWithGapAndZeroStartHasNoGap() {
        val base = Edit("content://video/main", 10_000L)
        val offsetLayer = Layer(
            id = "sfx-offset",
            kind = LayerKind.Audio,
            name = "Boom",
            startMs = 2_500L,
            endMs = 6_500L,
            sourceUri = "content://audio/boom"
        )
        val offsetComp = base.addLayer(offsetLayer)!!.composition(app, videoMode)
        assertEquals(2, offsetComp.sequences.size)
        assertTrue("Leading gap sequence must force audio track in Media3", offsetComp.sequences[1].forceAudioTrack)
        val offsetItems = offsetComp.sequences[1].editedMediaItems
        assertEquals("Expected leading gap item + audio clip item", 2, offsetItems.size)
        assertEquals("androidx-media3-GapMediaItem", offsetItems[0].mediaItem.mediaId)
        assertEquals(2_500_000L, offsetItems[0].durationUs)
        assertEquals("content://audio/boom", offsetItems[1].mediaItem.localConfiguration?.uri.toString())
        assertEquals(0L, offsetItems[1].mediaItem.clippingConfiguration.startPositionMs)
        assertEquals(4_000L, offsetItems[1].mediaItem.clippingConfiguration.endPositionMs)

        val zeroStartLayer = offsetLayer.copy(id = "sfx-zero", startMs = 0L, endMs = 3_000L)
        val zeroItems = overlaySequenceItems(base.addLayer(zeroStartLayer)!!)
        assertEquals("startMs == 0 should not prepend a gap", 1, zeroItems.size)
        assertEquals("content://audio/boom", zeroItems[0].mediaItem.localConfiguration?.uri.toString())
    }

    @Test fun singleSidedAudioOverlayFadesAreAppliedIndependently() {
        val sampleRate = 1000
        val base = Edit("content://video/main", 10_000L)

        // fadeInMs > 0, fadeOutMs == 0: must fade in over 1.5s and remain at full volume through the end.
        val fadeInOnly = Layer(
            id = "fade-in-only",
            kind = LayerKind.Audio,
            name = "Intro",
            startMs = 0L,
            endMs = 4_000L,
            sourceUri = "content://audio/intro",
            volume = 0.8f,
            fadeInMs = 1_500,
            fadeOutMs = 0
        )
        val inProc = overlaySequenceItems(base.addLayer(fadeInOnly)!!).single().effects.audioProcessors.single()
        val inSamples = processFloatAudio(inProc, sampleRate, seconds = 4, amplitude = 1.0f)
        assertEquals(4000, inSamples.size)
        assertEquals(0.0f, inSamples[0], 1e-4f)
        assertEquals(0.4f, inSamples[750], 0.02f)
        assertEquals(0.8f, inSamples[2000], 0.01f)
        assertEquals("End must stay at target volume when fadeOutMs == 0", 0.8f, inSamples[3999], 0.01f)

        // fadeInMs == 0, fadeOutMs > 0: must start at full volume and fade out over the final 1.5s.
        val fadeOutOnly = fadeInOnly.copy(id = "fade-out-only", fadeInMs = 0, fadeOutMs = 1_500)
        val outProc = overlaySequenceItems(base.addLayer(fadeOutOnly)!!).single().effects.audioProcessors.single()
        val outSamples = processFloatAudio(outProc, sampleRate, seconds = 4, amplitude = 1.0f)
        assertEquals(4000, outSamples.size)
        assertEquals("Start must stay at target volume when fadeInMs == 0", 0.8f, outSamples[0], 0.01f)
        assertEquals(0.8f, outSamples[2000], 0.01f)
        assertEquals(0.4f, outSamples[3250], 0.02f)
        assertEquals(0.0f, outSamples[3999], 1e-4f)
    }

    @Test fun rootBlendModeWiresIntoRenderLivePreviewAndFramePixels() {
        val base = Edit("content://video/main", 10_000L)

        // Render omits BlendModeEffect for Normal and attaches it for every non-Normal BlendMode.
        val normalVideoEffects = base.composition(app, videoMode).sequences[0].editedMediaItems[0].effects.videoEffects
        assertTrue(normalVideoEffects.none { it is BlendModeEffect })

        val preview = LivePreview(app, base.source, finished = false, report = {})
        try {
            val previewBlend = preview.previewEffects.filterIsInstance<BlendModeEffect>().single()
            assertFalse("Dynamic LivePreview BlendModeEffect must stay active in pipeline", previewBlend.isNoOp(1080, 1920))

            preview.bind(base, null)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(BlendMode.Normal, previewBlend.currentMode())

            for (mode in BlendMode.entries.filter { it != BlendMode.Normal }) {
                val edited = base.copy(blendMode = mode)
                val renderEffects = edited.composition(app, videoMode).sequences[0].editedMediaItems[0].effects.videoEffects
                val renderBlend = renderEffects.filterIsInstance<BlendModeEffect>().single()
                assertEquals(mode, renderBlend.currentMode())
                assertFalse(renderBlend.isNoOp(1080, 1920))

                preview.bind(edited, null)
                shadowOf(Looper.getMainLooper()).idle()
                assertEquals(mode, previewBlend.currentMode())
            }
        } finally {
            preview.release()
        }

        // Pixel output check: every non-Normal BlendMode alters rendered midtone frame pixels vs Normal.
        val src = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.argb(255, 100, 150, 200))
        }
        val normalOut = BlendModeEffect.applyToBitmap(BlendMode.Normal, src)
        assertEquals(src.getPixel(0, 0), normalOut.getPixel(0, 0))
        normalOut.recycle()

        for (mode in BlendMode.entries.filter { it != BlendMode.Normal }) {
            val blended = BlendModeEffect.applyToBitmap(mode, src)
            val before = src.getPixel(0, 0)
            val after = blended.getPixel(0, 0)
            assertNotEquals("BlendMode.$mode must change midtone pixel output", before, after)
            assertTrue(
                "BlendMode.$mode should produce noticeable channel delta",
                abs(Color.red(after) - Color.red(before)) +
                    abs(Color.green(after) - Color.green(before)) +
                    abs(Color.blue(after) - Color.blue(before)) > 5
            )
            blended.recycle()
        }
        src.recycle()
    }

    @Test fun v2FeaturesWireIntoRenderCompositionAndLiveFilterThumbnails() {
        var edit = Edit(
            source = "content://video/a",
            duration = 10_000L,
            chromaKey = ChromaKeySpec(enabled = true),
            mask = MaskSpec(MaskShape.Split, feather = 0.06f),
            fadeInMs = 1000,
            fadeOutMs = 2000
        )
        edit = requireNotNull(edit.appendClip("content://video/b", 6_000L))
        edit = requireNotNull(edit.setClipSpeedCurve(1, SpeedCurve.forPreset(SpeedCurvePreset.Bullet)))
        edit = requireNotNull(
            edit.addLayer(
                Layer(
                    id = "fx-glow",
                    kind = LayerKind.Effect,
                    name = "Soft Glow",
                    startMs = 500L,
                    endMs = 4_000L,
                    effectKind = VideoEffectKind.SoftGlow,
                    effectIntensity = 0.7f
                )
            )
        )
        edit = requireNotNull(
            edit.addLayer(
                Layer(
                    id = "st-sparkle",
                    kind = LayerKind.Sticker,
                    name = "Sparkle",
                    startMs = 0L,
                    endMs = 3_000L,
                    stickerKind = StickerKind.Sparkle
                )
            )
        )

        val comp = edit.composition(app, videoMode)
        val items = comp.sequences[0].editedMediaItems
        assertEquals(2, items.size)
        assertEquals("content://video/a", items[0].mediaItem.localConfiguration?.uri.toString())
        assertEquals("content://video/b", items[1].mediaItem.localConfiguration?.uri.toString())
        assertTrue(items[0].effects.videoEffects.any { it is CutviaVideoShaderEffect })
        assertTrue(items[1].effects.audioProcessors.isNotEmpty())
        assertTrue("Master composition must include ShapeAudioProcessor for fades", comp.effects.audioProcessors.any { it is ShapeAudioProcessor })

        // Verify SpeedCurveProvider produces multiple speed transitions over the source clip.
        val provider = SpeedCurveProvider(SpeedCurve.forPreset(SpeedCurvePreset.Montage), 10_000L)
        val firstChange = provider.getNextSpeedChangeTimeUs(0L)
        assertTrue("SpeedCurveProvider must step across segments", firstChange > 0L && firstChange < 10_000_000L)

        // Verify FilterThumbnails transforms pixels for non-None looks.
        val sample = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.argb(255, 80, 140, 200))
        }
        val warmThumb = FilterThumbnails.renderLook(sample, Look.Warm)
        assertNotEquals(sample.getPixel(0, 0), warmThumb.getPixel(0, 0))
        warmThumb.recycle()
        sample.recycle()
    }
}
