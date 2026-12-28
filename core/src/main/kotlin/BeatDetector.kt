package dev.nexcut.studio

import kotlin.math.max
import kotlin.math.roundToLong

/**
 * Local, deterministic beat/onset detector operating directly on decoded waveform peak envelopes.
 * Produces timeline timestamps (in milliseconds) that render as beat diamonds and feed [TimelineSnap].
 */
object BeatDetector {
    /**
     * Detects musical beats / sharp energy onsets from normalized [peaks] (0..1) spanning [durationMs].
     * [sensitivity] in [0..1] trades off sparse strong downbeats (0.2) vs dense percussion hits (0.85).
     */
    fun detect(
        peaks: FloatArray,
        durationMs: Long,
        sensitivity: Float = 0.55f,
        minGapMs: Long = 260L,
        maxBeats: Int = 256
    ): List<Long> {
        if (peaks.size < 8 || durationMs <= 0L) return emptyList()
        val peakMax = peaks.maxOrNull()?.takeIf { it > 1e-4f } ?: return emptyList()
        val sens = sensitivity.coerceIn(0.05f, 0.95f)
        val norm = FloatArray(peaks.size) { (peaks[it] / peakMax).coerceIn(0f, 1f) }

        // Half-wave rectified first-order energy flux (positive onset rises).
        val flux = FloatArray(peaks.size)
        for (i in 1 until peaks.size) {
            val prev = norm[i - 1]
            val curr = norm[i]
            flux[i] = max(0f, curr * curr - prev * prev)
        }

        // Local adaptive threshold window (~16 bins around each bin).
        val window = (peaks.size / 64).coerceIn(6, 24)
        val multiplier = 2.15f - sens * 1.15f // 2.1x at low sens, 1.05x at high sens
        val globalFloor = 0.025f * (1.25f - sens)
        val candidates = ArrayList<Pair<Long, Float>>()

        for (i in 1 until flux.lastIndex) {
            val v = flux[i]
            if (v <= globalFloor || v < flux[i - 1] || v < flux[i + 1]) continue
            val lo = (i - window).coerceAtLeast(0)
            val hi = (i + window).coerceAtMost(flux.lastIndex)
            var sum = 0f
            for (k in lo..hi) sum += flux[k]
            val localMean = sum / (hi - lo + 1)
            if (v > localMean * multiplier && norm[i] > 0.18f) {
                val timeMs = (i.toDouble() * durationMs / peaks.size).roundToLong().coerceIn(0L, durationMs)
                candidates.add(timeMs to v)
            }
        }

        if (candidates.isEmpty()) return emptyList()

        // Greedy non-maximum suppression within minGapMs keeping the strongest onset in each window.
        val picked = ArrayList<Pair<Long, Float>>()
        for (cand in candidates) {
            val prev = picked.lastOrNull()
            if (prev != null && cand.first - prev.first < minGapMs) {
                if (cand.second > prev.second) picked[picked.lastIndex] = cand
            } else {
                picked.add(cand)
            }
        }

        return if (picked.size <= maxBeats) {
            picked.map { it.first }
        } else {
            picked.sortedByDescending { it.second }.take(maxBeats).map { it.first }.sorted()
        }
    }

    /** Inserts or removes a beat marker near [timeMs] (within [toleranceMs]) for one-tap manual marking. */
    fun toggleMarker(existing: List<Long>, timeMs: Long, toleranceMs: Long = 140L): List<Long> {
        val clamped = timeMs.coerceAtLeast(0L)
        val near = existing.firstOrNull { kotlin.math.abs(it - clamped) <= toleranceMs }
        return if (near != null) {
            existing.filterNot { it == near }
        } else {
            (existing + clamped).distinct().sorted().take(256)
        }
    }
}
