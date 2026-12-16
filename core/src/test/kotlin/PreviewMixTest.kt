package dev.nexcut.studio

import org.junit.Assert.*
import org.junit.Test

class PreviewMixTest {
    private val edit = Edit("content://v", 18000, 5000, 17000, "Live", "content://song", 0, 80)
    @Test fun muteOnlyOriginal() {
        val mix = Edit.decode(edit.encode()).previewMix(null)
        assertEquals("content://song", mix.music)
        assertEquals(0f, mix.originalVolume)
        assertEquals(.8f, mix.musicVolume)
        assertEquals("Live", mix.title)
        assertEquals(5000L, mix.start)
        assertEquals(17000L, mix.end)
    }
    @Test fun splitClipsReachThePreview() {
        val split = requireNotNull(edit.split(0, 4000))
        val mix = split.previewMix(null)
        assertEquals(5000L, mix.start); assertEquals(9000L, mix.end)
        assertEquals(listOf(Clip(9000, 17000)), mix.extra)
        assertNotEquals(edit.previewMix(null), mix)
        assertTrue(split.previewMix("file:///render.mp4").extra.isEmpty())
    }
    @Test fun loopsAndSeeksFromTrimmedStart() {
        val mix = edit.previewMix(null)
        assertEquals(0L, mix.correction(0, 600, 3000, true))
        assertEquals(1200L, mix.correction(10200, 200, 3000, false))
        assertNull(mix.correction(6005, 2998, 3000, false))
        assertNull(mix.correction(6000, 0, -1, true))
    }
    @Test fun noDoubleMixAfterRender() {
        val mix = edit.previewMix("file:///render.mp4")
        assertNull(mix.music)
        assertEquals("", mix.title)
        assertEquals(1f, mix.originalVolume)
        assertNull(mix.end)
    }
    @Test fun replaceAndRemoveMusic() {
        assertEquals("content://new", edit.copy(audio="content://new").previewMix(null).music)
        assertNull(edit.copy(audio=null).previewMix(null).correction(40,0,3000,true))
    }
}
