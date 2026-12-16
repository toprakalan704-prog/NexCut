package dev.nexcut.studio.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

// Guards the merge of the 0.2.0 settings action with the preview scrub callbacks:
// both must coexist, and callers that only pass the original eleven actions keep working.
class EditorActionsTest {
    private fun actions(seek: (Long) -> Unit) =
        EditorActions({}, {}, {}, {}, {}, {}, seek, {}, {}, {}, {})

    @Test fun scrubCallbacksFallBackToSeek() {
        val seen = mutableListOf<Long>()
        val a = actions { seen += it }
        a.scrubStart()
        a.scrub(1200)
        a.scrubEnd(1500)
        a.settings()
        assertEquals(listOf(1200L, 1500L), seen)
    }

    @Test fun settingsAndScrubAreIndependent() {
        val events = mutableListOf<String>()
        val a = actions { events += "seek $it" }.copy(
            settings = { events += "settings" },
            scrubStart = { events += "start" },
            scrub = { events += "scrub $it" },
            scrubEnd = { events += "end $it" },
        )
        a.settings(); a.scrubStart(); a.scrub(10); a.scrubEnd(20); a.seek(30)
        assertEquals(listOf("settings", "start", "scrub 10", "end 20", "seek 30"), events)
    }

    @Test fun redoAndSplitDefaultToNothingAndStaySeparateFromUndo() {
        val events = mutableListOf<String>()
        val plain = EditorActions({}, {}, { events += "undo" }, {}, {}, {}, {}, {}, {}, {}, {})
        plain.redo(); plain.split()
        assertTrue(events.isEmpty())
        val wired = plain.copy(redo = { events += "redo" }, split = { events += "split" })
        wired.undo(); wired.redo(); wired.split()
        assertEquals(listOf("undo", "redo", "split"), events)
    }
}
