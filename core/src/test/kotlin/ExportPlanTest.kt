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

    @Test fun verticalScalingPreservesOrientationAndEvenDimensions() {
        val vertical = SourceProbe(1080, 1920, SourceFacts(1080, 60.0), true)
        assertEquals(480 to 854, vertical.outputSize(480))
        assertEquals(720 to 1280, vertical.outputSize(720))
        assertEquals(1080 to 1920, vertical.outputSize(1080))
        assertEquals(1440 to 2560, vertical.outputSize(1440))
        assertEquals(2160 to 3840, vertical.outputSize(2160))

        val oddVertical = SourceProbe(1081, 1921, SourceFacts(1081, 30.0), false)
        for (size in ExportPlan.sizes) {
            val (w, h) = oddVertical.outputSize(size)
            assertTrue("Width $w must be even", w % 2 == 0)
            assertTrue("Height $h must be even", h % 2 == 0)
            assertTrue("Vertical height $h must exceed width $w", h > w)
        }
    }

    @Test fun twoK120AndFourK60PlansScaleAndValidateFps() {
        val twoK120 = SourceProbe(2560, 1440, SourceFacts(1440, 120.0), true)
        assertEquals(2560 to 1440, twoK120.outputSize(1440))
        val twoKSettings = ExportSettings(1440, 120, true, 80)
        assertEquals(120.0, ExportPlan.outputFps(twoKSettings, twoK120.facts), 0.0)
        assertTrue(ExportPlan.fpsAllowedBySource(120, twoK120.facts))
        assertTrue(ExportPlan.summary(twoKSettings, twoK120.facts, 2560, 1440, 10_000).startsWith("2560×1440 · 120 fps · MP4 · HEVC"))

        val fourK60 = SourceProbe(3840, 2160, SourceFacts(2160, 60.0), true)
        assertEquals(3840 to 2160, fourK60.outputSize(2160))
        assertEquals("4K", ExportPlan.sizeLabel(2160))
        val fourKSettings = ExportSettings(2160, 60, true, 80)
        assertEquals(60.0, ExportPlan.outputFps(fourKSettings, fourK60.facts), 0.0)
        assertTrue(ExportPlan.fpsAllowedBySource(60, fourK60.facts))
        assertFalse(ExportPlan.fpsAllowedBySource(120, fourK60.facts))
        assertTrue(ExportPlan.summary(fourKSettings, fourK60.facts, 3840, 2160, 10_000).startsWith("3840×2160 · 60 fps · MP4 · HEVC"))
    }

    @Test fun gateProducesPlainLanguageReasonsFor2K120And4K60() {
        val probe = SourceProbe(3840, 2160, SourceFacts(2160, 120.0), true)
        assertTrue(ExportPlan.requiresHardwareAcceleration(1440, 120.0))
        assertTrue(ExportPlan.requiresHardwareAcceleration(2160, 60.0))
        assertFalse(ExportPlan.requiresHardwareAcceleration(1080, 60.0))

        // Software-only device (requireHardware == true fails)
        val noHighHw: (String, Int, Int, Double, Int?, Boolean) -> Boolean = { _, _, _, _, _, requireHw -> !requireHw }

        val gate2k120 = ExportPlan.gate(ExportSettings(1440, 120, true, 70), probe, noHighHw)
        assertFalse(gate2k120.supported)
        assertTrue(gate2k120.reason!!.contains("2K (1440p) at 120 fps") && gate2k120.reason.contains("hardware encoder"))

        val gate4k60 = ExportPlan.gate(ExportSettings(2160, 60, false, 70), probe, noHighHw)
        assertFalse(gate4k60.supported)
        assertTrue(gate4k60.reason!!.contains("4K at 60 fps") && gate4k60.reason.contains("hardware encoder"))

        // Bitrate exceeds encoder range
        val lowBitrateCaps: (String, Int, Int, Double, Int?, Boolean) -> Boolean = { _, _, _, _, bitrate, _ ->
            bitrate == null || bitrate <= 30_000_000
        }
        val gateBitrate = ExportPlan.gate(ExportSettings(2160, 60, false, 100), probe, lowBitrateCaps)
        assertFalse(gateBitrate.supported)
        assertTrue(gateBitrate.reason!!.contains("bitrate"))

        // Presets flag recommended and gated entries cleanly
        val presets = ExportPlan.presets(probe, 60_000L, noHighHw)
        assertEquals(5, presets.size)
        assertTrue(presets.first { it.label == "1080p · 60 fps" }.recommended)
        assertFalse(presets.first { it.label == "2K · 120 fps" }.supported)
        assertFalse(presets.first { it.label == "4K · 60 fps" }.supported)
    }

    @Test fun recommendFallsBackToHevcAndLongClipsDoNotOverflow() {
        val hevcOnly: (Int, Double, Boolean) -> Boolean = { _, _, hevc -> hevc }
        assertEquals(ExportSettings(1080, null, true, 60), ExportPlan.recommend(phone30, hevcOnly))

        // 2-hour 4K@60 export estimate stays positive and realistic without Int overflow
        val rate = ExportPlan.bitrate(2160, 60.0, true, 80)
        val twoHoursMs = 2L * 3600L * 1000L
        val bytes = ExportPlan.estimateBytes(rate, twoHoursMs)
        assertTrue("Expected positive multi-GB size, got $bytes", bytes > 10_000_000_000L)
        assertTrue(ExportPlan.formatBytes(bytes).endsWith("GB"))
    }
}
