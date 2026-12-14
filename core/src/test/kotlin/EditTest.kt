package dev.nexcut.studio

import org.junit.Test
import org.junit.Assert.*

class EditTest {
    private val clip = Edit("content://video/%0A",30000)
    @Test fun roundTrip() {
        for (edit in listOf(clip, clip.copy(title="🎬 %0A\nİ",audio="content://music")))
            assertEquals(edit, Edit.decode(edit.encode()))
    }
    @Test fun trim() {
        assertEquals(11000L,clip.copy(start=1000,end=12000).length)
        assertEquals(30000L,clip.length)
    }
    @Test fun invalidRanges() {
        for ((a,b) in listOf(-1L to 1L, 4L to 4L, 5L to 4L, 0L to 30001L))
            assertTrue(runCatching { clip.copy(start=a,end=b) }.isFailure)
    }
    @Test fun invalidSource() {
        assertTrue(runCatching { clip.copy(audio="https://example.org") }.isFailure)
    }
    @Test fun badDraft() {
        for (raw in listOf("",clip.encode().replaceFirst("1","2"),clip.encode()+"\n"))
            assertTrue(runCatching { Edit.decode(raw) }.isFailure)
    }
}
