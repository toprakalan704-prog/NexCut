package dev.nexcut.studio

import kotlin.math.abs

/** Curve shape between two adjacent keyframes. */
enum class EasingType { Linear, EaseIn, EaseOut, EaseInOut, CubicBezier }

/**
 * Cubic Bezier easing curve defined by control points P1([x1], [y1]) and P2([x2], [y2])
 * between P0(0, 0) and P3(1, 1). [x1] and [x2] must stay in [0, 1] so X remains monotonic.
 */
data class CubicBezierCurve(val x1: Float, val y1: Float, val x2: Float, val y2: Float) {
    init {
        require(x1 in 0f..1f && x2 in 0f..1f) { "Bezier x control points must be in 0..1" }
        require(y1.isFinite() && y2.isFinite()) { "Bezier y control points must be finite" }
    }

    private fun sampleX(u: Double): Double {
        val inv = 1.0 - u
        return 3.0 * inv * inv * u * x1 + 3.0 * inv * u * u * x2 + u * u * u
    }

    private fun sampleXDerivative(u: Double): Double {
        val inv = 1.0 - u
        return 3.0 * inv * inv * x1 + 6.0 * inv * u * (x2 - x1) + 3.0 * u * u * (1.0 - x2)
    }

    private fun sampleY(u: Double): Double {
        val inv = 1.0 - u
        return 3.0 * inv * inv * u * y1 + 3.0 * inv * u * u * y2 + u * u * u
    }

    /** Evaluates Y at normalized time [t] in [0, 1]. */
    fun sample(t: Float): Float {
        if (t <= 0f) return 0f
        if (t >= 1f) return 1f
        val target = t.toDouble()
        var lo = 0.0
        var hi = 1.0
        var u = target
        // Newton-Raphson with bracketed bisection fallback guarantees convergence.
        for (i in 0 until 8) {
            val err = sampleX(u) - target
            if (abs(err) < 1e-6) return sampleY(u).toFloat()
            if (err < 0) lo = u else hi = u
            val d = sampleXDerivative(u)
            if (abs(d) < 1e-6) break
            val next = u - err / d
            u = if (next in lo..hi) next else 0.5 * (lo + hi)
        }
        repeat(16) {
            val mid = 0.5 * (lo + hi)
            val err = sampleX(mid) - target
            if (abs(err) < 1e-6) return sampleY(mid).toFloat()
            if (err < 0) lo = mid else hi = mid
            u = mid
        }
        return sampleY(u).toFloat()
    }

    companion object {
        val Linear = CubicBezierCurve(0f, 0f, 1f, 1f)
        val EaseIn = CubicBezierCurve(0.42f, 0f, 1f, 1f)
        val EaseOut = CubicBezierCurve(0f, 0f, 0.58f, 1f)
        val EaseInOut = CubicBezierCurve(0.42f, 0f, 0.58f, 1f)
        val SnapFast = CubicBezierCurve(0.16f, 1f, 0.30f, 1f)
        val SmoothAccel = CubicBezierCurve(0.70f, 0f, 0.84f, 0f)
        val Overshoot = CubicBezierCurve(0.34f, 1.45f, 0.64f, 1f)
        val Anticipate = CubicBezierCurve(0.36f, -0.40f, 0.66f, 1f)

        val presets: List<Pair<String, CubicBezierCurve>> = listOf(
            "Linear" to Linear,
            "Ease In" to EaseIn,
            "Ease Out" to EaseOut,
            "Smooth S" to EaseInOut,
            "Snap" to SnapFast,
            "Overshoot" to Overshoot,
            "Anticipate" to Anticipate
        )
    }
}

object Easing {
    fun evaluate(t: Float, type: EasingType, bezier: CubicBezierCurve? = null): Float {
        val u = t.coerceIn(0f, 1f)
        return when (type) {
            EasingType.Linear -> u
            EasingType.EaseIn -> u * u * u
            EasingType.EaseOut -> {
                val inv = 1f - u
                1f - inv * inv * inv
            }
            EasingType.EaseInOut -> if (u < 0.5f) {
                4f * u * u * u
            } else {
                val f = -2f * u + 2f
                1f - (f * f * f) / 2f
            }
            EasingType.CubicBezier -> (bezier ?: CubicBezierCurve.EaseInOut).sample(u)
        }
    }
}

/** Animatable properties on clips and layers. */
enum class KeyframeProperty {
    PositionX,
    PositionY,
    Scale,
    Rotation,
    Opacity,
    Volume,
    Brightness,
    Contrast,
    Saturation
}

/** A single keyframe at [timeMs] (in local or timeline ms) with outgoing curve [easing]. */
data class Keyframe(
    val timeMs: Long,
    val value: Float,
    val easing: EasingType = EasingType.Linear,
    val bezier: CubicBezierCurve? = null
) {
    init {
        require(timeMs >= 0) { "Keyframe time must be non-negative" }
        require(value.isFinite()) { "Keyframe value must be finite" }
        if (easing == EasingType.CubicBezier) requireNotNull(bezier) { "CubicBezier easing requires a curve" }
    }
}

/** Sorted, unique-timestamp track of keyframes for one [property]. */
data class KeyframeTrack(val property: KeyframeProperty, val keyframes: List<Keyframe>) {
    init {
        require(keyframes.zipWithNext().all { (a, b) -> a.timeMs < b.timeMs }) {
            "Keyframes must have strictly increasing timestamps"
        }
    }

    fun evaluate(timeMs: Long, defaultValue: Float): Float {
        if (keyframes.isEmpty()) return defaultValue
        if (timeMs <= keyframes.first().timeMs) return keyframes.first().value
        if (timeMs >= keyframes.last().timeMs) return keyframes.last().value
        for (i in 0 until keyframes.lastIndex) {
            val a = keyframes[i]
            val b = keyframes[i + 1]
            if (timeMs in a.timeMs..b.timeMs) {
                val span = (b.timeMs - a.timeMs).toFloat()
                if (span <= 0f) return b.value
                val rawT = (timeMs - a.timeMs) / span
                val eased = Easing.evaluate(rawT, a.easing, a.bezier)
                return a.value + (b.value - a.value) * eased
            }
        }
        return keyframes.last().value
    }

    fun withKeyframe(keyframe: Keyframe): KeyframeTrack {
        val next = (keyframes.filterNot { it.timeMs == keyframe.timeMs } + keyframe).sortedBy { it.timeMs }
        return copy(keyframes = next)
    }

    fun withoutKeyframe(timeMs: Long): KeyframeTrack =
        copy(keyframes = keyframes.filterNot { it.timeMs == timeMs })

    companion object {
        fun normalized(property: KeyframeProperty, keyframes: List<Keyframe>): KeyframeTrack {
            val deduped = LinkedHashMap<Long, Keyframe>()
            keyframes.sortedBy { it.timeMs }.forEach { deduped[it.timeMs] = it }
            return KeyframeTrack(property, deduped.values.toList())
        }
    }
}

/**
 * 2D transform shared by preview and export.
 * [x] and [y] are normalized offsets relative to frame width/height (-1..1 centered at 0).
 */
data class Transform2D(
    val x: Float = 0f,
    val y: Float = 0f,
    val scale: Float = 1f,
    val rotationDeg: Float = 0f,
    val opacity: Float = 1f
) {
    init {
        require(x.isFinite() && y.isFinite()) { "Position must be finite" }
        require(scale.isFinite() && scale >= 0f) { "Scale must be non-negative" }
        require(rotationDeg.isFinite()) { "Rotation must be finite" }
        require(opacity.isFinite() && opacity in 0f..1f) { "Opacity must be in 0..1" }
    }

    val isIdentity: Boolean get() = x == 0f && y == 0f && scale == 1f && rotationDeg == 0f && opacity == 1f

    fun evaluate(tracks: List<KeyframeTrack>, timeMs: Long): Transform2D {
        if (tracks.isEmpty()) return this
        var nx = x
        var ny = y
        var ns = scale
        var nr = rotationDeg
        var no = opacity
        for (track in tracks) {
            when (track.property) {
                KeyframeProperty.PositionX -> nx = track.evaluate(timeMs, nx)
                KeyframeProperty.PositionY -> ny = track.evaluate(timeMs, ny)
                KeyframeProperty.Scale -> ns = track.evaluate(timeMs, ns).coerceAtLeast(0f)
                KeyframeProperty.Rotation -> nr = track.evaluate(timeMs, nr)
                KeyframeProperty.Opacity -> no = track.evaluate(timeMs, no).coerceIn(0f, 1f)
                else -> Unit
            }
        }
        return Transform2D(nx, ny, ns, nr, no)
    }
}
