package dev.nexcut.studio

import org.junit.Assert.*
import org.junit.Test

class SnapTest {
    @Test fun collectsSnapPointsAndSnapsWithinThreshold() {
        val layer = Layer("l1", LayerKind.Shape, "Box", startMs = 2_500L, endMs = 7_500L)
        val edit = requireNotNull(Edit("content://v", 15_000L).split(0, 5_000L)).addLayer(layer)!!
        val points = TimelineSnap.snapPoints(edit, playheadMs = 6_200L, markersMs = listOf(9_000L))

        assertEquals(5_000L, TimelineSnap.snap(5_080L, points, 120L).timeMs)
        assertEquals(SnapTargetKind.ClipCut, TimelineSnap.snap(5_080L, points, 120L).snappedTo?.kind)

        assertEquals(2_500L, TimelineSnap.snap(2_420L, points, 120L).timeMs)
        assertEquals(SnapTargetKind.LayerStart, TimelineSnap.snap(2_420L, points, 120L).snappedTo?.kind)

        assertEquals(9_000L, TimelineSnap.snap(8_950L, points, 120L).timeMs)
        assertEquals(SnapTargetKind.Marker, TimelineSnap.snap(8_950L, points, 120L).snappedTo?.kind)

        // Outside threshold: keeps exact candidate
        assertEquals(4_000L, TimelineSnap.snap(4_000L, points, 120L).timeMs)
        assertNull(TimelineSnap.snap(4_000L, points, 120L).snappedTo)

        // Excluded layer edges don't self-snap
        val withoutL1 = TimelineSnap.snapPoints(edit, excludeLayerId = "l1")
        assertNull(TimelineSnap.snap(2_500L, withoutL1, 100L).snappedTo)
    }

    @Test fun frameAlignmentZoomThresholdAndPreciseTrim() {
        assertEquals(0L, TimelineSnap.frameAlignedMs(0L, 60.0))
        assertEquals(167L, TimelineSnap.frameAlignedMs(165L, 30.0)) // 5 frames at 30fps = 166.67 -> 167ms
        assertEquals(1000L, TimelineSnap.frameAlignedMs(1002L, 60.0))

        val zoomedOut = TimelineSnap.thresholdMsForZoom(timelineWidthPx = 1000f, totalDurationMs = 100_000L, snapPx = 12f)
        val zoomedIn = TimelineSnap.thresholdMsForZoom(timelineWidthPx = 6000f, totalDurationMs = 100_000L, snapPx = 12f)
        assertTrue(zoomedOut > zoomedIn)

        val clip = Clip(1000L, 9000L, speed = 1.5f, transitionIn = Transition(TransitionType.CrossFade, 400L))
        val points = listOf(SnapPoint(2_000L, SnapTargetKind.Playhead))
        val trimmed = TimelineSnap.preciseTrimRange(
            clip = clip,
            minLengthMs = 500L,
            maxDurationMs = 10_000L,
            requestedStart = 1_960L,
            requestedEnd = 12_000L,
            snapPoints = points,
            snapThresholdMs = 80L
        )
        assertEquals(2_000L, trimmed.start)
        assertEquals(10_000L, trimmed.end)
        assertEquals(1.5f, trimmed.speed, 0f)
        assertEquals(TransitionType.CrossFade, trimmed.transitionIn?.type)
    }
}
