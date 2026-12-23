package dev.nexcut.studio

import org.junit.Assert.*
import org.junit.Test

class LookTest {
    private val clip = Edit("content://video/1", 30000)
    private fun gray(e: Edit, v: Float) = ColorMath.apply(ColorMath.matrix(e), v, v, v)

    @Test fun neutralEditChangesNothingAndKeepsTheOldFormat() {
        assertTrue(ColorMath.isNeutral(clip))
        assertArrayEquals(ColorMath.identity, ColorMath.matrix(clip), 1e-5f)
        assertTrue(clip.encode().startsWith("1\n"))
    }

    @Test fun newFieldsRoundTripWithAndWithoutCuts() {
        val styled = clip.copy(canvas = Canvas.Tall, fillCanvas = false, look = Look.Warm, brightness = -20, contrast = 35, saturation = 100, title = "İ\n%")
        assertEquals(styled, Edit.decode(styled.encode()))
        val cut = requireNotNull(styled.split(0, 9000))
        assertEquals(cut, Edit.decode(cut.encode()))
        for (e in listOf(clip.copy(fillCanvas = false), clip.copy(look = Look.Mono), clip.copy(contrast = 1)))
            assertEquals(e, Edit.decode(e.encode()))
    }

    @Test fun damagedNewFieldsAreRefused() {
        val raw = clip.copy(canvas = Canvas.Square).encode()
        for (bad in listOf(raw + "\n", raw.replace("Square", "Circle"), raw.dropLast(1) + "900", raw.replaceFirst("6", "5")))
            assertTrue(bad, runCatching { Edit.decode(bad) }.isFailure)
        assertTrue(runCatching { clip.copy(brightness = 101) }.isFailure)
    }

    @Test fun monoIsGrayAndGrayStaysGray() {
        val mono = ColorMath.apply(ColorMath.matrix(clip.copy(look = Look.Mono)), .8f, .2f, .5f)
        assertEquals(mono[0], mono[1], 1e-5f); assertEquals(mono[1], mono[2], 1e-5f)
        for (s in listOf(-100, 50, 100)) gray(clip.copy(saturation = s), .4f).forEach { assertEquals(.4f, it, 1e-4f) }
    }

    @Test fun slidersMoveTheRightWay() {
        assertTrue(gray(clip.copy(brightness = 40), .4f)[0] > .4f)
        assertTrue(gray(clip.copy(brightness = -40), .4f)[0] < .4f)
        val c = clip.copy(contrast = 60)
        assertTrue(gray(c, .8f)[0] > .8f && gray(c, .2f)[0] < .2f)
        assertEquals(.5f, gray(c, .5f)[0], 1e-4f)
        val warm = gray(clip.copy(look = Look.Warm), .5f); assertTrue(warm[0] > warm[2])
        val cool = gray(clip.copy(look = Look.Cool), .5f); assertTrue(cool[2] > cool[0])
    }

    @Test fun moveAndDuplicateKeepEveryFrame() {
        val e = requireNotNull(requireNotNull(clip.split(0, 10000)).split(1, 20000))
        val moved = requireNotNull(e.moveClip(0, 1))
        assertEquals(listOf(10000L, 0L, 20000L), moved.clips.map { it.start })
        assertEquals(e.length, moved.length)
        assertEquals(e, moved.moveClip(1, -1))
        assertNull(e.moveClip(0, -1)); assertNull(e.moveClip(2, 1)); assertNull(e.moveClip(0, 0))
        val twice = requireNotNull(e.duplicateClip(1))
        assertEquals(e.length + e.clips[1].length, twice.length)
        assertEquals(twice.clips[1], twice.clips[2])
        assertNull((1 until MAX_CLIPS).fold(clip) { x, _ -> x.duplicateClip(0)!! }.duplicateClip(0))
    }

    @Test fun relinkNeedsALongEnoughVideo() {
        val e = clip.copy(start = 5000, end = 20000, audio = "content://music")
        assertEquals("content://new", e.relink("content://new", 21000)?.source)
        assertEquals(e.clips, e.relink("content://new", 20000)?.clips)
        assertNull(e.relink("content://new", 19999)); assertNull(e.relink("content://music", 30000))
    }

    @Test fun everyExportSizeHasASensibleRate() {
        val rates = ExportPlan.sizes.map { ExportPlan.bitrate(it, 30.0, false, 60) }
        assertEquals(rates.sorted(), rates)
        assertEquals("1440p", ExportPlan.sizeLabel(1440))
    }
}
