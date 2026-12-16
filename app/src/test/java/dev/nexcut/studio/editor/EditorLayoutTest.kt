package dev.nexcut.studio.editor

import org.junit.Assert.assertEquals
import org.junit.Test

class EditorLayoutTest {
    @Test fun portraitAlwaysUsesTheColumn() {
        assertEquals(EditorLayout.Column, editorLayout(360f, 720f))
        assertEquals(EditorLayout.Column, editorLayout(800f, 1280f))
        assertEquals(EditorLayout.Column, editorLayout(600f, 600f))
    }

    @Test fun phoneOnItsSideSplitsLeftAndRight() {
        assertEquals(EditorLayout.Side, editorLayout(780f, 360f))
        assertEquals(EditorLayout.Side, editorLayout(640f, 320f))
        // A tall-enough landscape window that is still narrow stays side by side.
        assertEquals(EditorLayout.Side, editorLayout(700f, 600f))
    }

    @Test fun landscapeTabletGetsTheInspector() {
        assertEquals(EditorLayout.Wide, editorLayout(1280f, 800f))
        assertEquals(EditorLayout.Wide, editorLayout(960f, 600f))
    }

    @Test fun tinyLandscapeWindowsFallBackToTheColumn() {
        assertEquals(EditorLayout.Column, editorLayout(520f, 300f))
    }
}
