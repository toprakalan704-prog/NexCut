package dev.nexcut.studio

import kotlin.math.pow

/** Shape of the exported frame. [Original] keeps the shape of the source video. */
enum class Canvas(val label: String, val w: Int, val h: Int) {
    Original("Original", 0, 0), Tall("9:16", 9, 16), Wide("16:9", 16, 9), Square("1:1", 1, 1),
    Portrait("4:5", 4, 5), Cinema("21:9", 21, 9);

    /** Width divided by height, or null when the source decides. */
    val ratio: Float? get() = if (h == 0) null else w.toFloat() / h
}

/** One-tap color looks. Each is a starting point the sliders work on top of. */
enum class Look(val label: String) {
    None("Original"),
    Vivid("Vivid"),
    Warm("Warm"),
    Cool("Cool"),
    Cinema("Cinema"),
    TealOrange("Teal & Orange"),
    Emerald("Emerald"),
    Sunset("Sunset"),
    Mono("Noir"),
    Fade("Fade")
}

/**
 * Color math shared by the live preview and the export, so both show the same picture.
 * Result: 4 × 4 matrix in column-major order, for (r, g, b, 1).
 */
object ColorMath {
    private const val R = 0.2126f
    private const val G = 0.7152f
    private const val B = 0.0722f

    val identity = floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f)

    fun isNeutral(edit: Edit) = edit.look == Look.None && edit.brightness == 0 && edit.contrast == 0 && edit.saturation == 0

    fun isNeutralAt(edit: Edit, timelineMs: Long): Boolean {
        if (!isNeutral(edit)) return false
        if (edit.keyframes.any {
                it.property == KeyframeProperty.Brightness ||
                    it.property == KeyframeProperty.Contrast ||
                    it.property == KeyframeProperty.Saturation ||
                    it.property == KeyframeProperty.Opacity
            }) return false
        val tr = TransitionMath.evaluateTimeline(edit, timelineMs)
        return !tr.active || (tr.brightnessScale == 1f && tr.incomingAlpha == 1f)
    }

    fun matrix(edit: Edit): FloatArray =
        matrix(edit.look, edit.brightness.toFloat(), edit.contrast.toFloat(), edit.saturation.toFloat(), 1f)

    /** Evaluates color matrix at [timelineMs], including keyframed grading, opacity, and cut transitions. */
    fun matrixAt(edit: Edit, timelineMs: Long): FloatArray {
        var b = edit.brightness.toFloat()
        var c = edit.contrast.toFloat()
        var s = edit.saturation.toFloat()
        var opacity = 1f
        for (track in edit.keyframes) {
            when (track.property) {
                KeyframeProperty.Brightness -> b = track.evaluate(timelineMs, b).coerceIn(-100f, 100f)
                KeyframeProperty.Contrast -> c = track.evaluate(timelineMs, c).coerceIn(-100f, 100f)
                KeyframeProperty.Saturation -> s = track.evaluate(timelineMs, s).coerceIn(-100f, 100f)
                KeyframeProperty.Opacity -> opacity = track.evaluate(timelineMs, opacity).coerceIn(0f, 1f)
                else -> Unit
            }
        }
        val tr = TransitionMath.evaluateTimeline(edit, timelineMs)
        val fadeScale = (opacity * tr.brightnessScale * if (tr.active && tr.outgoingAlpha < 1f && tr.incomingAlpha < 1f) {
            maxOf(tr.incomingAlpha, tr.outgoingAlpha)
        } else 1f).coerceIn(0f, 1f)
        return matrix(edit.look, b, c, s, fadeScale)
    }

    fun matrix(look: Look, brightness: Float, contrast: Float, saturation: Float, scaleRgb: Float = 1f): FloatArray {
        val lookMat = when (look) {
            Look.None -> identity
            Look.Vivid -> times(contrast(1.12f), saturation(1.35f))
            Look.Warm -> times(gain(1.10f, 1.01f, 0.86f), saturation(1.05f))
            Look.Cool -> times(gain(0.88f, 1.0f, 1.12f), saturation(1.02f))
            Look.Cinema -> times(contrast(1.18f), times(gain(1.03f, 0.99f, 0.94f), saturation(0.92f)))
            Look.TealOrange -> times(contrast(1.14f), times(gain(1.12f, 0.98f, 1.08f), saturation(1.18f)))
            Look.Emerald -> times(contrast(1.08f), times(gain(0.90f, 1.08f, 0.98f), saturation(1.10f)))
            Look.Sunset -> times(contrast(1.06f), times(gain(1.16f, 0.96f, 0.84f), saturation(1.22f)))
            Look.Mono -> saturation(0f)
            Look.Fade -> times(contrast(0.80f), saturation(0.80f))
        }
        val exposure = 2f.pow(brightness / 100f)
        val base = times(
            contrast(1f + contrast / 200f),
            times(gain(exposure, exposure, exposure), times(saturation(1f + saturation / 100f), lookMat))
        )
        return if (scaleRgb == 1f) base else times(gain(scaleRgb, scaleRgb, scaleRgb), base)
    }

    /** Applies [m] to one color; used by tests and anywhere a single swatch is needed. */
    fun apply(m: FloatArray, r: Float, g: Float, b: Float) = FloatArray(3) { row ->
        m[row] * r + m[4 + row] * g + m[8 + row] * b + m[12 + row]
    }

    private fun gain(r: Float, g: Float, b: Float) =
        floatArrayOf(r, 0f, 0f, 0f, 0f, g, 0f, 0f, 0f, 0f, b, 0f, 0f, 0f, 0f, 1f)

    private fun contrast(c: Float): FloatArray {
        val shift = (1 - c) * 0.5f
        return floatArrayOf(c, 0f, 0f, 0f, 0f, c, 0f, 0f, 0f, 0f, c, 0f, shift, shift, shift, 1f)
    }

    /** Luminance-preserving: gray stays gray at any amount. */
    private fun saturation(s: Float): FloatArray {
        val i = 1 - s
        return floatArrayOf(i * R + s, i * R, i * R, 0f, i * G, i * G + s, i * G, 0f, i * B, i * B, i * B + s, 0f, 0f, 0f, 0f, 1f)
    }

    /** a × b: b happens first. */
    private fun times(a: FloatArray, b: FloatArray) = FloatArray(16) { i ->
        val col = i / 4; val row = i % 4
        (0..3).sumOf { k -> (a[k * 4 + row] * b[col * 4 + k]).toDouble() }.toFloat()
    }
}
