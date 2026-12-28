package dev.nexcut.studio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToLong

/** Preset velocity ramp profiles for clip speed curves. */
enum class SpeedCurvePreset(val label: String) {
    None("Normal"),
    Montage("Montage"),
    Hero("Hero"),
    Bullet("Bullet"),
    JumpCut("Jump Cut"),
    FlashIn("Flash In"),
    FlashOut("Flash Out"),
    Custom("Custom")
}

/** Control point along a clip's normalized source span [0..1] -> speed multiplier [MIN_SPEED..MAX_SPEED]. */
data class SpeedPoint(val position: Float, val speed: Float) {
    init {
        require(position.isFinite() && position in 0f..1f) { "Speed point position must be in 0..1" }
        require(speed.isFinite() && speed in MIN_SPEED..MAX_SPEED) { "Speed point multiplier out of range" }
    }
}

/** One constant-speed slice produced when compiling a [SpeedCurve] for Media3 or FFmpeg. */
data class SpeedSegment(
    val sourceStartMs: Long,
    val sourceEndMs: Long,
    val speed: Float
) {
    val sourceLengthMs: Long get() = (sourceEndMs - sourceStartMs).coerceAtLeast(0L)
    val outputLengthMs: Long get() = (sourceLengthMs / speed.toDouble()).roundToLong().coerceAtLeast(1L)
}

/**
 * Dynamic speed curve evaluated smoothly in preview playback, timeline math, and video/audio export.
 * When [preset] is [SpeedCurvePreset.None] or [points] has fewer than 2 points, the clip runs at constant speed.
 */
data class SpeedCurve(
    val preset: SpeedCurvePreset = SpeedCurvePreset.None,
    val points: List<SpeedPoint> = emptyList()
) {
    init {
        require(points.size <= 16) { "At most 16 speed curve points are supported" }
        require(points.zipWithNext().all { (a, b) -> a.position < b.position }) {
            "Speed curve points must have strictly increasing positions"
        }
    }

    val isActive: Boolean get() = preset != SpeedCurvePreset.None && points.size >= 2

    /** Smoothly evaluates the speed multiplier at normalized source position [normSource] in [0, 1]. */
    fun speedAt(normSource: Float, fallbackSpeed: Float = 1f): Float {
        if (!isActive) return fallbackSpeed.coerceIn(MIN_SPEED, MAX_SPEED)
        val u = normSource.coerceIn(0f, 1f)
        if (u <= points.first().position) return points.first().speed
        if (u >= points.last().position) return points.last().speed
        for (i in 0 until points.lastIndex) {
            val a = points[i]
            val b = points[i + 1]
            if (u in a.position..b.position) {
                val span = b.position - a.position
                if (span <= 1e-5f) return b.speed
                val localT = ((u - a.position) / span).coerceIn(0f, 1f)
                // Cosine ease between adjacent velocity nodes keeps ramps smooth without overshoot.
                val eased = (1.0 - cos(localT * PI)) * 0.5
                return (a.speed + (b.speed - a.speed) * eased).toFloat().coerceIn(MIN_SPEED, MAX_SPEED)
            }
        }
        return points.last().speed
    }

    /** Integrates output duration in milliseconds over [sourceLengthMs] using midpoint quadrature. */
    fun effectiveLengthMs(sourceLengthMs: Long, fallbackSpeed: Float = 1f): Long {
        if (sourceLengthMs <= 0L) return 1L
        if (!isActive) {
            return if (fallbackSpeed == 1f) sourceLengthMs
            else (sourceLengthMs / fallbackSpeed.toDouble()).roundToLong().coerceAtLeast(1L)
        }
        val steps = 64
        val sliceSource = sourceLengthMs.toDouble() / steps
        var outputMs = 0.0
        for (i in 0 until steps) {
            val midU = (i + 0.5f) / steps
            val spd = speedAt(midU, fallbackSpeed).toDouble().coerceAtLeast(MIN_SPEED.toDouble())
            outputMs += sliceSource / spd
        }
        return outputMs.roundToLong().coerceAtLeast(1L)
    }

    /** Maps a timeline offset inside the clip to the corresponding source offset in milliseconds. */
    fun sourceOffsetMs(timelineOffsetMs: Long, sourceLengthMs: Long, fallbackSpeed: Float = 1f): Long {
        if (sourceLengthMs <= 0L || timelineOffsetMs <= 0L) return 0L
        if (!isActive) {
            val raw = if (fallbackSpeed == 1f) timelineOffsetMs
            else (timelineOffsetMs * fallbackSpeed.toDouble()).roundToLong()
            return raw.coerceIn(0L, sourceLengthMs)
        }
        val steps = 64
        val sliceSource = sourceLengthMs.toDouble() / steps
        var accOut = 0.0
        for (i in 0 until steps) {
            val midU = (i + 0.5f) / steps
            val spd = speedAt(midU, fallbackSpeed).toDouble().coerceAtLeast(MIN_SPEED.toDouble())
            val sliceOut = sliceSource / spd
            if (accOut + sliceOut >= timelineOffsetMs) {
                val frac = ((timelineOffsetMs - accOut) / sliceOut).coerceIn(0.0, 1.0)
                return ((i + frac) * sliceSource).roundToLong().coerceIn(0L, sourceLengthMs)
            }
            accOut += sliceOut
        }
        return sourceLengthMs
    }

    /** Compiles the curve into piecewise constant-speed segments covering [0, sourceLengthMs]. */
    fun segments(sourceLengthMs: Long, fallbackSpeed: Float = 1f, count: Int = 16): List<SpeedSegment> {
        if (sourceLengthMs <= 0L) return emptyList()
        if (!isActive) return listOf(SpeedSegment(0L, sourceLengthMs, fallbackSpeed.coerceIn(MIN_SPEED, MAX_SPEED)))
        val n = count.coerceIn(4, 32)
        val out = ArrayList<SpeedSegment>(n)
        for (i in 0 until n) {
            val s0 = sourceLengthMs * i / n
            val s1 = sourceLengthMs * (i + 1) / n
            if (s1 <= s0) continue
            val midU = (i + 0.5f) / n
            out.add(SpeedSegment(s0, s1, speedAt(midU, fallbackSpeed)))
        }
        return out
    }

    companion object {
        val Normal = SpeedCurve(SpeedCurvePreset.None, emptyList())

        fun forPreset(preset: SpeedCurvePreset): SpeedCurve = when (preset) {
            SpeedCurvePreset.None -> Normal
            SpeedCurvePreset.Montage -> SpeedCurve(
                preset,
                listOf(
                    SpeedPoint(0f, 1.0f),
                    SpeedPoint(0.22f, 2.8f),
                    SpeedPoint(0.48f, 0.45f),
                    SpeedPoint(0.76f, 2.4f),
                    SpeedPoint(1f, 1.0f)
                )
            )
            SpeedCurvePreset.Hero -> SpeedCurve(
                preset,
                listOf(
                    SpeedPoint(0f, 1.6f),
                    SpeedPoint(0.32f, 2.6f),
                    SpeedPoint(0.50f, 0.35f),
                    SpeedPoint(0.72f, 0.45f),
                    SpeedPoint(1f, 2.0f)
                )
            )
            SpeedCurvePreset.Bullet -> SpeedCurve(
                preset,
                listOf(
                    SpeedPoint(0f, 3.2f),
                    SpeedPoint(0.25f, 3.0f),
                    SpeedPoint(0.45f, 0.35f),
                    SpeedPoint(0.70f, 0.40f),
                    SpeedPoint(1f, 2.8f)
                )
            )
            SpeedCurvePreset.JumpCut -> SpeedCurve(
                preset,
                listOf(
                    SpeedPoint(0f, 1.0f),
                    SpeedPoint(0.30f, 3.2f),
                    SpeedPoint(0.52f, 0.75f),
                    SpeedPoint(0.78f, 3.2f),
                    SpeedPoint(1f, 1.0f)
                )
            )
            SpeedCurvePreset.FlashIn -> SpeedCurve(
                preset,
                listOf(
                    SpeedPoint(0f, 3.5f),
                    SpeedPoint(0.35f, 1.15f),
                    SpeedPoint(1f, 0.9f)
                )
            )
            SpeedCurvePreset.FlashOut -> SpeedCurve(
                preset,
                listOf(
                    SpeedPoint(0f, 0.9f),
                    SpeedPoint(0.65f, 1.15f),
                    SpeedPoint(1f, 3.5f)
                )
            )
            SpeedCurvePreset.Custom -> SpeedCurve(
                SpeedCurvePreset.Custom,
                listOf(
                    SpeedPoint(0f, 1.0f),
                    SpeedPoint(0.33f, 1.8f),
                    SpeedPoint(0.66f, 0.55f),
                    SpeedPoint(1f, 1.0f)
                )
            )
        }
    }
}
