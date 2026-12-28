package dev.nexcut.studio

import org.junit.Assert.*
import org.junit.Test

class CutviaV2CoreTest {
    @Test fun speedCurveIntegratesDurationMapsSourceAndSplitsSegments() {
        val montage = SpeedCurve.forPreset(SpeedCurvePreset.Montage)
        assertTrue(montage.isActive)
        val sourceLen = 10_000L
        val effLen = montage.effectiveLengthMs(sourceLen)
        assertTrue("Effective length should be positive", effLen in 1_000L..30_000L)
        // Monotonic inverse mapping across timeline.
        var prev = 0L
        for (step in 0..10) {
            val t = effLen * step / 10
            val src = montage.sourceOffsetMs(t, sourceLen)
            assertTrue("Source offset must be non-decreasing", src >= prev)
            prev = src
        }
        assertEquals(sourceLen, montage.sourceOffsetMs(effLen, sourceLen))
        val segs = montage.segments(sourceLen, count = 16)
        assertEquals(16, segs.size)
        assertEquals(0L, segs.first().sourceStartMs)
        assertEquals(sourceLen, segs.last().sourceEndMs)
    }

    @Test fun chromaKeyRemovesGreenScreenAndPreservesSubject() {
        val ck = ChromaKeySpec(enabled = true, keyColorArgb = ChromaKeySpec.GREEN_SCREEN, similarity = 0.30f, smoothness = 0.08f, spill = 0.5f)
        val keyedBg = ChromaKeyMath.evaluate(ck, 0.0f, 0.72f, 0.24f)
        assertTrue("Pure green screen pixel must become transparent", keyedBg[3] < 0.05f)

        val subject = ChromaKeyMath.evaluate(ck, 0.85f, 0.45f, 0.35f)
        assertTrue("Warm skin/coral subject must remain opaque", subject[3] > 0.95f)
    }

    @Test fun beatDetectorFindsPeriodicOnsetsAndManualToggleWorks() {
        val peaks = FloatArray(512) { idx ->
            if (idx % 32 == 0 || idx % 32 == 1) 0.95f else 0.08f
        }
        val beats = BeatDetector.detect(peaks, durationMs = 16_000L, sensitivity = 0.6f)
        assertTrue("Should detect multiple rhythmic beats, got ${beats.size}", beats.size >= 8)
        assertTrue(beats.zipWithNext().all { (a, b) -> b - a >= 260L })

        val added = BeatDetector.toggleMarker(emptyList(), 1_500L)
        assertEquals(listOf(1_500L), added)
        val removed = BeatDetector.toggleMarker(added, 1_540L)
        assertTrue(removed.isEmpty())
    }

    @Test fun editV8RoundTripsMultiClipSpeedCurveChromaEffectsStickersFadesAndBeats() {
        var edit = Edit(
            source = "content://video/a",
            duration = 12_000L,
            canvas = Canvas.Tall,
            look = Look.TealOrange,
            title = "Opening",
            titleStyle = TitleStyle.Editorial,
            titleAnimation = TitleAnimation.Bounce,
            chromaKey = ChromaKeySpec(enabled = true, keyColorArgb = ChromaKeySpec.BLUE_SCREEN, similarity = 0.35f, smoothness = 0.12f, spill = 0.4f),
            fadeInMs = 1200,
            fadeOutMs = 2400,
            beatMarkersMs = listOf(500L, 1500L, 2500L)
        )
        edit = requireNotNull(edit.appendClip("content://video/b", 8_000L))
        edit = requireNotNull(edit.setClipSpeedCurve(1, SpeedCurve.forPreset(SpeedCurvePreset.Hero)))
        edit = requireNotNull(
            edit.addLayer(
                Layer(
                    id = "st-1",
                    kind = LayerKind.Sticker,
                    name = "Sparkle",
                    startMs = 500L,
                    endMs = 4000L,
                    stickerKind = StickerKind.Sparkle,
                    shapeColor = titleColors[1]
                )
            )
        )
        edit = requireNotNull(
            edit.addLayer(
                Layer(
                    id = "fx-1",
                    kind = LayerKind.Effect,
                    name = "RGB Split",
                    startMs = 1000L,
                    endMs = 5000L,
                    effectKind = VideoEffectKind.ChromaticSplit,
                    effectIntensity = 0.8f
                )
            )
        )
        edit = requireNotNull(edit.splitLayer("fx-1", 3000L, "fx-2"))

        val encoded = edit.encode()
        assertTrue("Expected v8 format", encoded.startsWith("8\n"))
        val decoded = Edit.decode(encoded)
        assertEquals(edit, decoded)
        assertEquals(2, decoded.clips.size)
        assertEquals("content://video/b", decoded.clips[1].effectiveSource(decoded))
        assertEquals(SpeedCurvePreset.Hero, decoded.clips[1].speedCurve.preset)
        assertEquals(1200, decoded.effectiveFadeInMs)
        assertEquals(2400, decoded.effectiveFadeOutMs)
        assertEquals(listOf(500L, 1500L, 2500L), decoded.beatMarkersMs)
        assertEquals(3, decoded.layers.size)
        assertFalse(decoded.permitsOutput("content://video/b"))
    }
}
