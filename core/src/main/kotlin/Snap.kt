package dev.nexcut.studio

import kotlin.math.abs
import kotlin.math.roundToLong

enum class SnapTargetKind { TimelineStart, TimelineEnd, Playhead, ClipCut, LayerStart, LayerEnd, Marker }

data class SnapPoint(val timeMs: Long, val kind: SnapTargetKind, val label: String = "")

data class SnapResult(val timeMs: Long, val snappedTo: SnapPoint?)

/** Pure timeline snapping and frame-precise trim math. */
object TimelineSnap {
    /**
     * Collects all active snap points on [edit], ordered consistently.
     * Excludes [excludeLayerId] so a layer doesn't snap to its own dragged edge.
     */
    fun snapPoints(
        edit: Edit,
        playheadMs: Long? = null,
        markersMs: List<Long> = emptyList(),
        excludeLayerId: String? = null
    ): List<SnapPoint> = buildList {
        add(SnapPoint(0L, SnapTargetKind.TimelineStart, "Start"))
        add(SnapPoint(edit.length, SnapTargetKind.TimelineEnd, "End"))
        playheadMs?.takeIf { it >= 0L }?.let { add(SnapPoint(it, SnapTargetKind.Playhead, "Playhead")) }
        edit.cuts.forEachIndexed { idx, cut ->
            add(SnapPoint(cut, SnapTargetKind.ClipCut, "Cut ${idx + 1}"))
        }
        edit.layers.forEach { layer ->
            if (layer.id != excludeLayerId) {
                add(SnapPoint(layer.startMs, SnapTargetKind.LayerStart, layer.name))
                add(SnapPoint(layer.endMs, SnapTargetKind.LayerEnd, layer.name))
            }
        }
        val allMarkers = (edit.beatMarkersMs + markersMs).filter { it >= 0L }.distinct().sorted()
        allMarkers.forEachIndexed { idx, marker ->
            add(SnapPoint(marker, SnapTargetKind.Marker, "Beat ${idx + 1}"))
        }
    }

    /** Snaps [candidateMs] to the closest point in [points] within [thresholdMs]. */
    fun snap(candidateMs: Long, points: List<SnapPoint>, thresholdMs: Long): SnapResult {
        if (thresholdMs <= 0L || points.isEmpty()) return SnapResult(candidateMs, null)
        var best: SnapPoint? = null
        var bestDist = Long.MAX_VALUE
        for (p in points) {
            val dist = abs(p.timeMs - candidateMs)
            if (dist <= thresholdMs && dist < bestDist) {
                bestDist = dist
                best = p
            }
        }
        return if (best != null) SnapResult(best.timeMs, best) else SnapResult(candidateMs, null)
    }

    /** Converts a pixel snap radius at the current timeline zoom into milliseconds. */
    fun thresholdMsForZoom(timelineWidthPx: Float, totalDurationMs: Long, snapPx: Float = 12f): Long {
        if (timelineWidthPx <= 0f || totalDurationMs <= 0L || snapPx <= 0f) return 0L
        return ((snapPx / timelineWidthPx) * totalDurationMs).roundToLong().coerceIn(16L, 2500L)
    }

    /** Aligns [timeMs] to the nearest frame boundary for [fps]. */
    fun frameAlignedMs(timeMs: Long, fps: Double): Long {
        if (fps <= 0.0 || !fps.isFinite() || timeMs <= 0L) return timeMs.coerceAtLeast(0L)
        val frameMs = 1000.0 / fps
        return ((timeMs / frameMs).roundToLong() * frameMs).roundToLong().coerceAtLeast(0L)
    }

    /**
     * Computes a valid trimmed [Clip] from [requestedStart]..[requestedEnd], applying optional snapping
     * while strictly preserving [minLengthMs] and [maxDurationMs] bounds as well as speed & transition.
     */
    fun preciseTrimRange(
        clip: Clip,
        minLengthMs: Long,
        maxDurationMs: Long,
        requestedStart: Long,
        requestedEnd: Long,
        snapPoints: List<SnapPoint> = emptyList(),
        snapThresholdMs: Long = 0L
    ): Clip {
        val minLen = minLengthMs.coerceIn(1L, maxDurationMs)
        val snappedStart = snap(requestedStart, snapPoints, snapThresholdMs).timeMs
        val snappedEnd = snap(requestedEnd, snapPoints, snapThresholdMs).timeMs
        val start = snappedStart.coerceIn(0L, maxDurationMs - minLen)
        val end = snappedEnd.coerceIn(start + minLen, maxDurationMs)
        return clip.copy(start = start, end = end)
    }
}
