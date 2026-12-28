package dev.nexcut.studio

import kotlin.math.hypot
import kotlin.math.max

/**
 * Chroma key (green/blue/custom color screen removal) settings evaluated identically on GPU (GLSL)
 * and CPU (Bitmap overlays + unit tests), and matched by Windows FFmpeg `chromakey` + `despill`.
 */
data class ChromaKeySpec(
    val enabled: Boolean = false,
    val keyColorArgb: Int = GREEN_SCREEN,
    val similarity: Float = 0.28f,
    val smoothness: Float = 0.10f,
    val spill: Float = 0.35f
) {
    init {
        require(similarity.isFinite() && similarity in 0.01f..0.95f) { "Similarity must be in 0.01..0.95" }
        require(smoothness.isFinite() && smoothness in 0f..0.5f) { "Smoothness must be in 0..0.5" }
        require(spill.isFinite() && spill in 0f..1f) { "Spill suppression must be in 0..1" }
    }

    val keyR: Float get() = ((keyColorArgb ushr 16) and 0xFF) / 255f
    val keyG: Float get() = ((keyColorArgb ushr 8) and 0xFF) / 255f
    val keyB: Float get() = (keyColorArgb and 0xFF) / 255f

    companion object {
        const val GREEN_SCREEN: Int = 0xFF00B140.toInt()
        const val BLUE_SCREEN: Int = 0xFF0047BB.toInt()
        const val MAGENTA_SCREEN: Int = 0xFFD926A9.toInt()
        const val DARK_BG: Int = 0xFF0A0A0E.toInt()

        val presets = listOf(
            "Green" to GREEN_SCREEN,
            "Blue" to BLUE_SCREEN,
            "Magenta" to MAGENTA_SCREEN,
            "Black" to DARK_BG
        )
    }
}

object ChromaKeyMath {
    private fun toCb(r: Float, g: Float, b: Float): Float = -0.168736f * r - 0.331264f * g + 0.5f * b
    private fun toCr(r: Float, g: Float, b: Float): Float = 0.5f * r - 0.418688f * g - 0.081312f * b

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        if (edge1 <= edge0) return if (x < edge0) 0f else 1f
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /**
     * Evaluates chroma-key alpha and spill-suppressed RGB for normalized input pixel ([r], [g], [b]) in [0, 1].
     * Returns floatArrayOf(outR, outG, outB, outAlpha).
     */
    fun evaluate(spec: ChromaKeySpec, r: Float, g: Float, b: Float): FloatArray {
        if (!spec.enabled) return floatArrayOf(r, g, b, 1f)
        val cb = toCb(r, g, b)
        val cr = toCr(r, g, b)
        val keyCb = toCb(spec.keyR, spec.keyG, spec.keyB)
        val keyCr = toCr(spec.keyR, spec.keyG, spec.keyB)
        val dist = hypot(cb - keyCb, cr - keyCr)
        val lo = spec.similarity * 0.55f
        val hi = lo + spec.smoothness.coerceAtLeast(0.015f)
        val alpha = smoothstep(lo, hi, dist)

        // Spill suppression pulls the dominant key channel toward the average of the other two channels near edges.
        var outR = r
        var outG = g
        var outB = b
        if (spec.spill > 0f) {
            val spillAmt = ((1f - smoothstep(lo, hi + 0.16f, dist)) * spec.spill).coerceIn(0f, 1f)
            if (spec.keyG >= spec.keyR && spec.keyG >= spec.keyB) {
                val limit = max(r, b)
                if (outG > limit) outG -= (outG - limit) * spillAmt
            } else if (spec.keyB >= spec.keyR && spec.keyB >= spec.keyG) {
                val limit = max(r, g)
                if (outB > limit) outB -= (outB - limit) * spillAmt
            } else {
                val limit = max(g, b)
                if (outR > limit) outR -= (outR - limit) * spillAmt
            }
        }
        return floatArrayOf(outR.coerceIn(0f, 1f), outG.coerceIn(0f, 1f), outB.coerceIn(0f, 1f), alpha.coerceIn(0f, 1f))
    }
}

/** Original vector stickers drawn natively in preview and export (no copied third-party artwork). */
enum class StickerKind(val label: String) {
    Sparkle("Sparkle"),
    StarBurst("Burst"),
    Arrow("Arrow"),
    Heart("Heart"),
    FocusFrame("Focus"),
    PlayBadge("Play"),
    CheckBadge("Check"),
    WaveLine("Wave")
}

/** Timed GPU visual effects placed on Effect tracks, evaluated identically in preview and export. */
enum class VideoEffectKind(val label: String) {
    None("None"),
    ChromaticSplit("RGB Split"),
    SoftGlow("Soft Glow"),
    Vignette("Vignette"),
    FilmGrain("Film Grain"),
    Scanlines("Scanlines"),
    WarmPulse("Warm Pulse")
}
