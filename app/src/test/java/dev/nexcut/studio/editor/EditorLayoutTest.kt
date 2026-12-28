package dev.nexcut.studio.editor

import androidx.compose.ui.graphics.Color
import dev.nexcut.studio.*
import dev.nexcut.studio.ui.theme.DarkCutviaColors
import dev.nexcut.studio.ui.theme.LightCutviaColors
import dev.nexcut.studio.ui.theme.SignalCoral
import dev.nexcut.studio.ui.theme.SignalVermilionLight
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
        assertEquals(EditorLayout.Side, editorLayout(700f, 600f))
    }

    @Test fun landscapeTabletGetsTheInspector() {
        assertEquals(EditorLayout.Wide, editorLayout(1280f, 800f))
        assertEquals(EditorLayout.Wide, editorLayout(960f, 600f))
    }

    @Test fun tinyLandscapeWindowsFallBackToTheColumn() {
        assertEquals(EditorLayout.Column, editorLayout(520f, 300f))
    }

    @Test fun toolLabelsAndObsidianSignalThemeTokensAreConsistent() {
        assertEquals("Trim", toolLabel(Glyph.Edit))
        assertEquals("Canvas", toolLabel(Glyph.Ratio))
        assertEquals("Keyframes", toolLabel(Glyph.Keyframe))
        assertEquals("Mask", toolLabel(Glyph.Mask))
        assertEquals("Overlay", toolLabel(Glyph.Layers))
        assertEquals("Filters", toolLabel(Glyph.Adjust))
        assertEquals("Stickers", toolLabel(Glyph.Sticker))
        assertEquals("Effects", toolLabel(Glyph.Effects))
        assertEquals("Chroma", toolLabel(Glyph.Chroma))
        assertEquals("Blend", toolLabel(Glyph.Blend))

        assertEquals(Color(0xFFFF5E4D), SignalCoral)
        assertEquals(SignalCoral, DarkCutviaColors.accent)
        assertEquals(SignalVermilionLight, LightCutviaColors.accent)
        assertFalse(LightCutviaColors.isDark)
        assertTrue(DarkCutviaColors.isDark)
        // Distinct semantic track colors instead of one plain accent everywhere.
        assertNotEquals(DarkCutviaColors.accent, DarkCutviaColors.trackAudio)
        assertNotEquals(DarkCutviaColors.trackAudio, DarkCutviaColors.trackText)
        assertNotEquals(DarkCutviaColors.trackText, DarkCutviaColors.trackFx)
        assertNotEquals(DarkCutviaColors.trackFx, DarkCutviaColors.trackKeyframe)
        assertNotEquals(LightCutviaColors.background, DarkCutviaColors.background)
        assertNotEquals(LightCutviaColors.ink, DarkCutviaColors.ink)
    }

    @Test fun timelineSnapPointsCollectCutsLayersAndBeatMarkers() {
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
            .copy(beatMarkersMs = listOf(1_250L, 3_750L))

        val pts = TimelineSnap.snapPoints(edit, playheadMs = 3_000L, excludeLayerId = "l1")
        assertTrue(pts.any { it.timeMs == 5_000L && it.kind == SnapTargetKind.ClipCut })
        assertTrue(pts.any { it.timeMs == 8_000L && it.kind == SnapTargetKind.LayerStart })
        assertTrue(pts.any { it.timeMs == 1_250L && it.kind == SnapTargetKind.Marker })
        assertFalse(pts.any { it.timeMs == 2_000L && it.kind == SnapTargetKind.LayerStart })

        val threshold = TimelineSnap.thresholdMsForZoom(1000f, 20_000L, snapPx = 12f)
        assertTrue(threshold >= 16L)
        assertEquals(5_000L, TimelineSnap.snap(5_100L, pts, threshold).timeMs)
        assertEquals(3_750L, TimelineSnap.snap(3_820L, pts, threshold).timeMs)
    }
}
