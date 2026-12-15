package dev.nexcut.studio

import org.junit.Assert.*
import org.junit.Test

class EditorTimeTest {
    private val base = Edit("content://source", 268590, audio = "content://mix", videoGain = 0)
    @Test fun timeAndSeeking() {
        assertEquals("0:42", clockTime(42999))
        assertEquals("4:28", clockTime(base.duration))
        assertEquals("60:01", clockTime(3601000))
        assertEquals(0L, timelinePosition(-1f,120f,1000))
        assertEquals(500L, timelinePosition(60f,120f,1000))
        assertEquals(999L, timelinePosition(120f,120f,1000))
    }
    @Test fun oldAndNamedProjects() {
        val legacy = "1\ncontent://clip\n9000\n0\n9000\nTitle\n"
        assertEquals(legacy, Edit.decode(legacy).encode())
        val named = base.copy(projectName = "İzmir 100%", title = "Test")
        assertEquals(named, Edit.decode(named.encode()))
        assertEquals(base, Edit.decode(base.encode()))
        assertTrue(runCatching { named.copy(projectName = "A\nB") }.isFailure)
    }
    @Test fun undoRetainsMusicAndStopsAtProjectBoundary() {
        val history = EditHistory()
        val trimmed = base.copy(start = 1000)
        history.push(base, trimmed)
        assertEquals(base, history.undo())
        history.push(base, trimmed)
        history.push(trimmed, trimmed.copy(source = "content://other"))
        assertFalse(history.available)
        repeat(60) { history.push(base, trimmed) }
        repeat(40) { assertNotNull(history.undo()) }
        assertNull(history.undo())
    }
}
