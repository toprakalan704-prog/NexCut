package dev.nexcut.studio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportPlanTest {
    private val phone30 = SourceFacts(1080, 29.97)

    @Test fun estimateIsBitrateTimesDuration() {
        // 10 Mbps video + 192 kbps audio for 60 s = 76.44 MB
        assertEquals(76_440_000L, ExportPlan.estimateBytes(10_000_000, 60_000))
        assertEquals("76 MB", ExportPlan.formatBytes(76_440_000L))
        assertEquals("2.5 MB", ExportPlan.formatBytes(2_500_000L))
        assertEquals("1.2 GB", ExportPlan.formatBytes(1_200_000_000L))
    }

    @Test fun bitrateGrowsWithQualitySizeAndFpsAndShrinksForHevc() {
        val base = ExportPlan.bitrate(1080, 30.0, false, 50)
        assertTrue(ExportPlan.bitrate(1080, 30.0, false, 90) > base)
        assertTrue(ExportPlan.bitrate(2160, 30.0, false, 50) > base)
        assertTrue(ExportPlan.bitrate(1080, 60.0, false, 50) > base)
        assertTrue(ExportPlan.bitrate(1080, 30.0, true, 50) < base)
        assertEquals(6_000_000, ExportPlan.bitrate(1080, 30.0, false, 0))
        assertEquals(24_000_000, ExportPlan.bitrate(1080, 30.0, false, 100))
    }

    @Test fun frameRatesNeverExceedSource() {
        assertTrue(ExportPlan.fpsAllowedBySource(30, phone30))
        assertFalse(ExportPlan.fpsAllowedBySource(60, phone30))
        assertEquals(24.0, ExportPlan.outputFps(ExportSettings(1080, 24, false, 50), phone30), 0.0)
        assertEquals(29.97, ExportPlan.outputFps(ExportSettings(1080, null, false, 50), phone30), 0.0)
        assertTrue(ExportPlan.needsOriginalChoice(SourceFacts(1080, 25.0)))
        assertFalse(ExportPlan.needsOriginalChoice(phone30))
    }

    @Test fun summaryMatchesSelection() {
        val s = ExportSettings(720, 24, true, 50)
        assertEquals("1280×720 · 24 fps · MP4 · HEVC · up to ${ExportPlan.formatBytes(ExportPlan.estimateBytes(ExportPlan.bitrate(720, 24.0, true, 50), 30_000))}",
            ExportPlan.summary(s, phone30, 1280, 720, 30_000))
    }

    @Test fun recommendationRespectsSourceAndDevice() {
        val any = { _: Int, _: Double, _: Boolean -> true }
        assertEquals(ExportSettings(1080, null, false, 60), ExportPlan.recommend(phone30, any))
        // 4K 120 fps source: capped at 1080p and 60 fps.
        assertEquals(ExportSettings(1080, 60, false, 60), ExportPlan.recommend(SourceFacts(2160, 120.0), any))
        // 720p source isn't upscaled.
        assertEquals(720, ExportPlan.recommend(SourceFacts(720, 30.0), any)?.size)
        // A weak encoder that only does 720p at 30 fps.
        val weak = { size: Int, fps: Double, _: Boolean -> size <= 720 && fps <= 30.5 }
        assertEquals(ExportSettings(720, 30, false, 60), ExportPlan.recommend(SourceFacts(1080, 60.0), weak))
        assertNull(ExportPlan.recommend(phone30) { _, _, _ -> false })
    }
}
