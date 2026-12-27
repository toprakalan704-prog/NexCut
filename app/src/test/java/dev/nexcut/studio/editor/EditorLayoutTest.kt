package dev.nexcut.studio.editor

import androidx.compose.ui.graphics.Color
import dev.nexcut.studio.*
import dev.nexcut.studio.ui.theme.CobaltIndigo
import dev.nexcut.studio.ui.theme.DarkCutviaColors
import dev.nexcut.studio.ui.theme.LightCutviaColors
import org.junit.Assert.*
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

    @Test fun toolLabelsAndOneUiCobaltIndigoThemeTokensAreConsistent() {
        assertEquals("Trim", toolLabel(Glyph.Edit))
        assertEquals("Canvas", toolLabel(Glyph.Ratio))
        assertEquals("Keyframes", toolLabel(Glyph.Keyframe))
        assertEquals("Mask", toolLabel(Glyph.Mask))
        assertEquals("Layers", toolLabel(Glyph.Layers))

        assertEquals(Color(0xFF4F6BFF), CobaltIndigo)
        assertEquals(CobaltIndigo, LightCutviaColors.accent)
        assertEquals(CobaltIndigo, DarkCutviaColors.accent)
        assertFalse(LightCutviaColors.isDark)
        assertTrue(DarkCutviaColors.isDark)
        assertNotEquals(LightCutviaColors.background, DarkCutviaColors.background)
        assertNotEquals(LightCutviaColors.ink, DarkCutviaColors.ink)
    }

    @Test fun timelineSnapPointsCollectCutsAndLayersExcludingDraggedLayer() {
        val edit = requireNotNull(Edit("content://video/1", 20_000L).split(0, 5_000L))
            .let { e ->
                requireNotNull(
                    e.addLayer(
                        Layer("l1", LayerKind.Text, "Title", 2_000L, 6_000L)
                    )
                )
            }
            .let { e ->
                requireNotNull(
                    e.addLayer(
                        Layer("l2", LayerKind.Shape, "Badge", 8_000L, 11_000L)
                    )
                )
            }

        val pts = TimelineSnap.snapPoints(edit, playheadMs = 3_000L, excludeLayerId = "l1")
        assertTrue(pts.any { it.timeMs == 5_000L && it.kind == SnapTargetKind.ClipCut })
        assertTrue(pts.any { it.timeMs == 8_000L && it.kind == SnapTargetKind.LayerStart })
        assertFalse(pts.any { it.timeMs == 2_000L && it.kind == SnapTargetKind.LayerStart })

        val threshold = TimelineSnap.thresholdMsForZoom(1000f, 20_000L, snapPx = 12f)
        assertTrue(threshold >= 16L)
        val snapped = TimelineSnap.snap(5_100L, pts, threshold)
        assertEquals(5_000L, snapped.timeMs)
    }
}
