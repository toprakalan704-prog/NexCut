package dev.nexcut.studio

import org.junit.Assert.*
import org.junit.Test

class RemoveClipTest {
    private val three = requireNotNull(requireNotNull(
        Edit("content://source", 60000, start = 0, end = 30000, title = "Hi").split(0, 10000)).split(1, 20000))

    @Test fun removesOnlyTheChosenClip() {
        assertEquals(listOf(Clip(0, 10000), Clip(10000, 20000), Clip(20000, 30000)), three.clips)
        val middle = requireNotNull(three.removeClip(1))
        assertEquals(listOf(Clip(0, 10000), Clip(20000, 30000)), middle.clips)
        assertEquals(20000L, middle.length)
        assertEquals("Hi", middle.title)
        // The first clip can go too; the next clip becomes the first.
        assertEquals(listOf(Clip(10000, 20000), Clip(20000, 30000)), requireNotNull(three.removeClip(0)).clips)
    }

    @Test fun keepsTheLastClipAndRejectsBadIndexes() {
        val one = requireNotNull(three.removeClip(0)?.removeClip(0))
        assertNull(one.removeClip(0))
        assertNull(three.removeClip(3))
        assertNull(three.removeClip(-1))
    }

    @Test fun survivesSaveAndLoad() {
        val removed = requireNotNull(three.removeClip(1))
        assertEquals(removed, Edit.decode(removed.encode()))
    }
}
