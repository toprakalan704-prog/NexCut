package dev.nexcut.studio

import org.junit.Assert.*
import org.junit.Test

class CompositingTest {
    @Test fun blendModesProduceExpectedChannels() {
        assertEquals(0.8f, BlendMath.blendChannel(BlendMode.Normal, 0.2f, 0.8f), 1e-5f)
        assertEquals(0.25f, BlendMath.blendChannel(BlendMode.Multiply, 0.5f, 0.5f), 1e-5f)
        assertEquals(0.75f, BlendMath.blendChannel(BlendMode.Screen, 0.5f, 0.5f), 1e-5f)
        assertEquals(0.2f, BlendMath.blendChannel(BlendMode.Darken, 0.2f, 0.8f), 1e-5f)
        assertEquals(0.8f, BlendMath.blendChannel(BlendMode.Lighten, 0.2f, 0.8f), 1e-5f)
        assertEquals(1f, BlendMath.blendChannel(BlendMode.Add, 0.7f, 0.6f), 1e-5f)
        assertEquals(0.5f, BlendMath.blendChannel(BlendMode.Overlay, 0.5f, 0.5f), 1e-5f)

        val composited = BlendMath.blendRgb(BlendMode.Multiply, 1f, 0.5f, 0.25f, 0.5f, 0.5f, 0.5f, 0.5f)
        assertEquals(0.75f, composited[0], 1e-5f)
    }

    @Test fun masksEvaluateGeometryFeatherAndInversion() {
        val rect = MaskSpec(MaskShape.Rectangle, centerX = 0.5f, centerY = 0.5f, width = 0.5f, height = 0.5f, feather = 0.02f)
        assertEquals(1f, MaskMath.alphaAt(rect, 0.5f, 0.5f), 1e-4f)
        assertEquals(0f, MaskMath.alphaAt(rect, 0.05f, 0.05f), 1e-4f)

        val inverted = rect.copy(inverted = true)
        assertEquals(0f, MaskMath.alphaAt(inverted, 0.5f, 0.5f), 1e-4f)
        assertEquals(1f, MaskMath.alphaAt(inverted, 0.05f, 0.05f), 1e-4f)

        val circle = MaskSpec(MaskShape.Circle, centerX = 0.5f, centerY = 0.5f, width = 0.4f, height = 0.4f, feather = 0.01f)
        assertEquals(1f, MaskMath.alphaAt(circle, 0.5f, 0.5f), 1e-4f)
        assertEquals(0f, MaskMath.alphaAt(circle, 0.9f, 0.9f), 1e-4f)

        val grad = MaskSpec(MaskShape.LinearGradient, centerX = 0.5f, centerY = 0.5f, feather = 0.2f)
        assertTrue(MaskMath.alphaAt(grad, 0.5f, 0.2f) > 0.95f)
        assertEquals(0.5f, MaskMath.alphaAt(grad, 0.5f, 0.5f), 1e-4f)
        assertTrue(MaskMath.alphaAt(grad, 0.5f, 0.8f) < 0.05f)

        val vignette = MaskSpec(MaskShape.Vignette, feather = 0.2f)
        assertEquals(1f, MaskMath.alphaAt(vignette, 0.5f, 0.5f), 1e-4f)
        assertTrue(MaskMath.alphaAt(vignette, 0.02f, 0.02f) < 0.2f)
    }

    @Test fun transitionsClampDurationAndEvaluateAcrossCut() {
        assertEquals(200L, TransitionMath.effectiveDurationMs(400L, 1000L, Transition(TransitionType.DipToBlack, 1000L)))
        val split = requireNotNull(Edit("content://v", 20_000L).split(0, 10_000L))
            .setClipTransition(1, Transition(TransitionType.DipToBlack, 1000L))!!

        val midCut = TransitionMath.evaluateTimeline(split, 10_000L)
        assertTrue(midCut.active)
        assertEquals(0f, midCut.brightnessScale, 1e-4f)

        val outside = TransitionMath.evaluateTimeline(split, 2_000L)
        assertFalse(outside.active)
        assertEquals(1f, outside.brightnessScale, 1e-5f)

        val slide = split.setClipTransition(1, Transition(TransitionType.SlideLeft, 1000L))!!
        val beforeCut = TransitionMath.evaluateTimeline(slide, 9_750L)
        assertTrue(beforeCut.active && beforeCut.translateXFraction < 0f)
    }

    @Test fun speedChangesTimelineLengthSplitAndSourceMapping() {
        val base = Edit("content://v", 20_000L)
        val fast = requireNotNull(base.setClipSpeed(0, 2f))
        assertEquals(10_000L, fast.length)
        assertEquals(10_000L, fast.sourceTime(5_000L))
        assertEquals(20_000L, fast.sourceTime(10_000L))

        val split = requireNotNull(fast.split(0, 5_000L))
        assertEquals(listOf(Clip(0L, 10_000L, 2f), Clip(10_000L, 20_000L, 2f)), split.clips)
        assertEquals(10_000L, split.length)
    }

    @Test fun multiLayerTimelineOperationsAndV7SerializationRoundTrip() {
        val textLayer = Layer(
            id = "layer-1",
            kind = LayerKind.Text,
            name = "Caption | 100%;=",
            startMs = 500L,
            endMs = 4_500L,
            zIndex = 2,
            text = "Hello\nWorld: 50%",
            blendMode = BlendMode.Screen,
            mask = MaskSpec(MaskShape.Circle, feather = 0.1f),
            transform = Transform2D(x = 0.1f, y = -0.2f, scale = 1.25f, rotationDeg = 15f, opacity = 0.9f),
            keyframes = listOf(
                KeyframeTrack(
                    KeyframeProperty.Opacity,
                    listOf(
                        Keyframe(0L, 0f, EasingType.CubicBezier, CubicBezierCurve(0.25f, 0.1f, 0.25f, 1f)),
                        Keyframe(1000L, 1f)
                    )
                )
            )
        )
        val audioLayer = Layer(
            id = "sfx-1",
            kind = LayerKind.Audio,
            name = "Whoosh",
            startMs = 1_000L,
            endMs = 6_000L,
            zIndex = 1,
            sourceUri = "content://sfx/1",
            volume = 0.8f,
            fadeInMs = 500,
            fadeOutMs = 500
        )

        var edit = Edit("content://video/1", 10_000L, mask = MaskSpec(MaskShape.Vignette), blendMode = BlendMode.Overlay, duckMusic = true)
        edit = requireNotNull(edit.split(0, 4_000L))
        edit = requireNotNull(edit.setClipSpeed(1, 1.5f))
        edit = requireNotNull(edit.setClipTransition(1, Transition(TransitionType.CrossFade, 600L)))
        edit = requireNotNull(edit.addLayer(textLayer))
        edit = requireNotNull(edit.addLayer(audioLayer))
        edit = edit.withKeyframe(KeyframeProperty.Scale, Keyframe(0L, 1f, EasingType.EaseOut))
            .withKeyframe(KeyframeProperty.Scale, Keyframe(2000L, 1.2f))

        assertEquals(listOf(audioLayer, textLayer), edit.layersAt(1500L))
        assertEquals(0.4f, audioLayer.volumeAt(1250L), 1e-4f)
        assertFalse(edit.permitsOutput("content://sfx/1"))
        assertNull(edit.relink("content://sfx/1", 20_000L))

        val encoded = edit.encode()
        assertTrue(encoded.startsWith("7\n"))
        assertEquals(edit, Edit.decode(encoded))

        val moved = requireNotNull(edit.moveLayer("layer-1", 2_000L))
        assertEquals(6_000L, moved.layers.first { it.id == "layer-1" }.endMs)
        val trimmed = requireNotNull(moved.trimLayer("layer-1", 2_500L, 12_000L))
        assertEquals(12_000L, trimmed.effectiveLength)
        assertEquals(1, requireNotNull(trimmed.removeLayer("layer-1")).layers.size)
    }
}
