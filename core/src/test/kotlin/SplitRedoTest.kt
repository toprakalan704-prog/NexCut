package dev.nexcut.studio

import org.junit.Assert.*
import org.junit.Test

class SplitRedoTest {
    private val base = Edit("content://source", 60000, start = 2000, end = 32000, title = "Hello",
        audio = "content://mix", videoGain = 80, audioGain = 40, projectName = "Trip", fadeMs = 1500,
        autoLevel = true, titleColor = titleColors[2], titlePosition = 7, titleStyle = TitleStyle.Glow,
        titleAnimation = TitleAnimation.Fade)

    @Test fun singleClipEditKeepsOldMeaning() {
        assertEquals(listOf(Clip(2000, 32000)), base.clips)
        assertEquals(30000L, base.length)
        assertEquals(0, base.clipAt(0)); assertEquals(0, base.clipAt(30000))
        assertEquals(2000L, base.sourceTime(0)); assertEquals(32000L, base.sourceTime(30000))
        assertTrue(base.cuts.isEmpty())
    }

    @Test fun splitMakesCorrectInAndOutPoints() {
        val split = requireNotNull(base.split(0, 10000))
        assertEquals(listOf(Clip(2000, 12000), Clip(12000, 32000)), split.clips)
        assertEquals(base.length, split.length)
        assertEquals(listOf(10000L), split.cuts)
        assertEquals(0, split.clipAt(9999)); assertEquals(1, split.clipAt(10000))
        assertEquals(1, split.clipStart(1).let { split.clipAt(it) })
        // Every timeline position still shows the same source frame.
        for (t in 0..30000L step 250) assertEquals(base.sourceTime(t), split.sourceTime(t))
    }

    @Test fun splitKeepsTitleAudioLevelsAndEffects() {
        val split = requireNotNull(base.split(0, 10000))
        assertEquals(base, split.withClips(listOf(Clip(2000, 32000))))
        assertEquals(base.copy(start = 2000, end = 12000, extraClips = listOf(Clip(12000, 32000))), split)
    }

    @Test fun splitInsideALaterClipAndKeepsOtherClipsTrimmed() {
        val trimmed = requireNotNull(requireNotNull(base.split(0, 10000)).trimClip(1, 20000, 40000))
        assertEquals(listOf(Clip(2000, 12000), Clip(20000, 40000)), trimmed.clips)
        assertEquals(30000L, trimmed.length)
        assertEquals(20000L, trimmed.sourceTime(10000))
        val again = requireNotNull(trimmed.split(1, 15000))
        assertEquals(listOf(Clip(2000, 12000), Clip(20000, 25000), Clip(25000, 40000)), again.clips)
        assertEquals(listOf(10000L, 15000L), again.cuts)
        assertEquals(trimmed.length, again.length)
    }

    @Test fun refusesSplitAtEdgesOutsideClipOrBadIndex() {
        assertNull(base.split(0, 0))
        assertNull(base.split(0, 30000))
        assertNull(base.split(0, MIN_CLIP_MS - 1))
        assertNull(base.split(0, 30000 - MIN_CLIP_MS + 1))
        assertNotNull(base.split(0, MIN_CLIP_MS))
        assertNotNull(base.split(0, 30000 - MIN_CLIP_MS))
        assertNull(base.split(0, -5)); assertNull(base.split(0, 45000))
        assertNull(base.split(1, 10000)); assertNull(base.split(-1, 10000))
        val two = requireNotNull(base.split(0, 10000))
        assertNull(two.split(0, 10000))   // at the cut, the first clip's out point
        assertNull(two.split(1, 10000))   // at the cut, the second clip's in point
        assertNull(two.split(0, 20000))   // playhead is in the other clip
        assertNull(two.split(1, 5000))
    }

    @Test fun clipLimitAndTrimValidation() {
        var edit = Edit("content://source", 100000)
        while (edit.clips.size < MAX_CLIPS) edit = requireNotNull(edit.split(edit.clips.lastIndex, edit.clipStart(edit.clips.lastIndex) + 500))
        assertNull(edit.split(edit.clips.lastIndex, edit.clipStart(edit.clips.lastIndex) + 500))
        assertEquals(100000L, edit.length)
        assertTrue(runCatching { edit.copy(extraClips = edit.extraClips + Clip(0, 10)) }.isFailure)
        assertNull(base.trimClip(0, 5000, 5000)); assertNull(base.trimClip(0, -1, 50))
        assertNull(base.trimClip(0, 0, 60001)); assertNull(base.trimClip(2, 0, 10))
        assertTrue(runCatching { base.copy(extraClips = listOf(Clip(50000, 61000))) }.isFailure)
    }

    @Test fun draftsWithClipsRoundTripAndOldDraftsStillLoad() {
        val split = requireNotNull(requireNotNull(base.split(0, 10000)).split(1, 20000))
        val raw = split.encode()
        assertEquals("5", raw.lineSequence().first())
        assertEquals("12000-22000,22000-32000", raw.lines().last())
        assertEquals(split, Edit.decode(raw))
        val plain = Edit("content://a", 9000, title = "x")
        val unsplit = requireNotNull(plain.split(0, 4000)).withClips(listOf(Clip(0, 9000)))
        assertEquals(plain.encode(), unsplit.encode())   // unsplit edits keep their old format
        // Fixtures written by earlier builds (formats 1 to 4).
        val v1 = Edit.decode("1\ncontent://clip\n9000\n0\n9000\nTitle\n")
        assertEquals(listOf(Clip(0, 9000)), v1.clips)
        val v2 = Edit.decode("2\ncontent://clip\n9000\n500\n8000\n\ncontent://song\n70\n20")
        assertEquals(7500L, v2.length); assertEquals(70, v2.videoGain)
        val v3 = Edit.decode("3\ncontent://clip\n9000\n0\n9000\nHi\n\n100\n35\nMy 100%25")
        assertEquals("My 100%", v3.projectName)
        val v4 = Edit.decode("4\ncontent://clip\n9000\n0\n9000\nHi\n\n100\n35\n\n1500\n1\n${titleColors[1]}\n2\nBold\nPop")
        assertEquals(TitleAnimation.Pop, v4.titleAnimation); assertTrue(v4.extraClips.isEmpty())
        for (bad in listOf("5\ncontent://clip\n9000\n0\n9000\n\n\n100\n35\n\n0\n0\n${titleColors[0]}\n4\nClassic\nNone\n",
            "5\ncontent://clip\n9000\n0\n9000\n\n\n100\n35\n\n0\n0\n${titleColors[0]}\n4\nClassic\nNone\n5-3",
            "5\ncontent://clip\n9000\n0\n9000\n\n\n100\n35\n\n0\n0\n${titleColors[0]}\n4\nClassic\nNone\n1-9999"))
            assertTrue(bad, runCatching { Edit.decode(bad) }.isFailure)
    }

    @Test fun splitThenUndoAndRedo() {
        val history = EditHistory()
        var current = base
        fun change(next: Edit) { history.push(current, next); current = next }
        change(requireNotNull(current.split(0, 10000)))
        assertTrue(history.available); assertFalse(history.canRedo)
        current = requireNotNull(history.undo(current))
        assertEquals(base, current); assertTrue(history.canRedo); assertFalse(history.available)
        current = requireNotNull(history.redo(current))
        assertEquals(2, current.clips.size); assertFalse(history.canRedo); assertTrue(history.available)
        assertNull(history.redo(current))
        assertEquals(base, history.undo(current))
    }

    @Test fun newEditClearsRedo() {
        val history = EditHistory()
        val a = base; val b = base.copy(title = "B"); val c = base.copy(title = "C")
        history.push(a, b)
        assertEquals(a, history.undo(b))
        assertTrue(history.canRedo)
        history.push(a, c)
        assertFalse(history.canRedo)
        assertNull(history.redo(c))
        history.push(a, a)   // no change: redo and undo stay as they were
        assertTrue(history.available)
    }

    @Test fun redoChainsAndRespectsLimitAndProjectBoundary() {
        val history = EditHistory()
        val states = (0..50).map { base.copy(title = "S$it") }
        for (i in 1..50) history.push(states[i - 1], states[i])
        var current = states[50]
        var undone = 0
        while (true) { current = history.undo(current) ?: break; undone++ }
        assertEquals(EditHistory.LIMIT, undone)
        assertEquals(states[10], current)
        repeat(EditHistory.LIMIT) { current = requireNotNull(history.redo(current)) }
        assertEquals(states[50], current)
        assertNull(history.redo(current))
        history.undo(current)
        history.push(current, current.copy(source = "content://other"))
        assertFalse(history.available); assertFalse(history.canRedo)
    }
}
