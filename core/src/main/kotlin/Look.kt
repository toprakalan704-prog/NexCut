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
enum class Look { None, Vivid, Warm, Cool, Mono, Fade }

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

    fun matrix(edit: Edit): FloatArray {
        val look = when (edit.look) {
            Look.None -> identity
            Look.Vivid -> times(contrast(1.12f), saturation(1.35f))
            Look.Warm -> times(gain(1.10f, 1.01f, 0.86f), saturation(1.05f))
            Look.Cool -> times(gain(0.88f, 1.0f, 1.12f), saturation(1.02f))
            Look.Mono -> saturation(0f)
            Look.Fade -> times(contrast(0.80f), saturation(0.80f))
        }
        val exposure = 2f.pow(edit.brightness / 100f)
        return times(contrast(1f + edit.contrast / 200f),
            times(gain(exposure, exposure, exposure), times(saturation(1f + edit.saturation / 100f), look)))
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
