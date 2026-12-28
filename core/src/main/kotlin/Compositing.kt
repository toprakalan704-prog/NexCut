package dev.nexcut.studio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

/** Compositing blend modes shared across layer math, preview, and export. */
enum class BlendMode { Normal, Multiply, Screen, Overlay, Add, Darken, Lighten }

object BlendMath {
    fun blendChannel(mode: BlendMode, base: Float, top: Float): Float {
        val b = base.coerceIn(0f, 1f)
        val s = top.coerceIn(0f, 1f)
        return when (mode) {
            BlendMode.Normal -> s
            BlendMode.Multiply -> b * s
            BlendMode.Screen -> 1f - (1f - b) * (1f - s)
            BlendMode.Overlay -> if (b < 0.5f) 2f * b * s else 1f - 2f * (1f - b) * (1f - s)
            BlendMode.Add -> (b + s).coerceAtMost(1f)
            BlendMode.Darken -> min(b, s)
            BlendMode.Lighten -> max(b, s)
        }
    }

    /** Composites [topR, topG, topB, topAlpha] over opaque [baseR, baseG, baseB]. */
    fun blendRgb(
        mode: BlendMode,
        baseR: Float, baseG: Float, baseB: Float,
        topR: Float, topG: Float, topB: Float,
        topAlpha: Float
    ): FloatArray {
        val a = topAlpha.coerceIn(0f, 1f)
        val inv = 1f - a
        val mr = blendChannel(mode, baseR, topR)
        val mg = blendChannel(mode, baseG, topG)
        val mb = blendChannel(mode, baseB, topB)
        return floatArrayOf(
            (baseR.coerceIn(0f, 1f) * inv + mr * a).coerceIn(0f, 1f),
            (baseG.coerceIn(0f, 1f) * inv + mg * a).coerceIn(0f, 1f),
            (baseB.coerceIn(0f, 1f) * inv + mb * a).coerceIn(0f, 1f)
        )
    }
}

/** Geometric mask shapes evaluated identically in normalized [0..1] frame coordinates. */
enum class MaskShape { None, Rectangle, Circle, LinearGradient, Split, Vignette }

data class MaskSpec(
    val shape: MaskShape = MaskShape.None,
    val centerX: Float = 0.5f,
    val centerY: Float = 0.5f,
    val width: Float = 0.7f,
    val height: Float = 0.7f,
    val cornerRadius: Float = 0.08f,
    val feather: Float = 0.05f,
    val rotationDeg: Float = 0f,
    val inverted: Boolean = false
) {
    init {
        require(centerX.isFinite() && centerY.isFinite()) { "Mask center must be finite" }
        require(width.isFinite() && width > 0f && height.isFinite() && height > 0f) { "Mask dimensions must be positive" }
        require(cornerRadius.isFinite() && cornerRadius >= 0f) { "Corner radius must be non-negative" }
        require(feather.isFinite() && feather >= 0f) { "Feather must be non-negative" }
        require(rotationDeg.isFinite()) { "Mask rotation must be finite" }
    }

    val isActive: Boolean get() = shape != MaskShape.None
}

object MaskMath {
    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        if (edge1 <= edge0) return if (x < edge0) 0f else 1f
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /** Returns mask opacity in [0, 1] at normalized frame coordinates ([normX], [normY]). */
    fun alphaAt(mask: MaskSpec, normX: Float, normY: Float, aspectRatio: Float = 1f): Float {
        if (mask.shape == MaskShape.None) return 1f
        val aspect = aspectRatio.coerceAtLeast(0.05f)
        val dx = (normX - mask.centerX) * aspect
        val dy = normY - mask.centerY
        val rad = Math.toRadians((-mask.rotationDeg).toDouble())
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        val rx = dx * c - dy * s
        val ry = dx * s + dy * c

        val halfW = (mask.width * aspect) * 0.5f
        val halfH = mask.height * 0.5f
        val feather = mask.feather.coerceAtLeast(1e-4f)

        val inside = when (mask.shape) {
            MaskShape.None -> 1f
            MaskShape.Rectangle -> {
                val r = mask.cornerRadius.coerceAtMost(min(halfW, halfH))
                val qx = abs(rx) - (halfW - r)
                val qy = abs(ry) - (halfH - r)
                val outDist = hypot(max(qx, 0f), max(qy, 0f))
                val inDist = min(max(qx, qy), 0f)
                val sdf = outDist + inDist - r
                1f - smoothstep(-feather * 0.5f, feather * 0.5f, sdf)
            }
            MaskShape.Circle -> {
                val nx = rx / halfW.coerceAtLeast(1e-4f)
                val ny = ry / halfH.coerceAtLeast(1e-4f)
                val dist = sqrt(nx * nx + ny * ny) - 1f
                val scaledFeather = feather / min(halfW, halfH).coerceAtLeast(1e-4f)
                1f - smoothstep(-scaledFeather * 0.5f, scaledFeather * 0.5f, dist)
            }
            MaskShape.LinearGradient -> {
                // Smooth transition across the local Y axis centered at 0.
                1f - smoothstep(-feather, feather, ry)
            }
            MaskShape.Split -> {
                // Filmstrip / mirror split band centered on local Y axis.
                1f - smoothstep(halfH - feather * 0.5f, halfH + feather * 0.5f, abs(ry))
            }
            MaskShape.Vignette -> {
                val nx = rx / halfW.coerceAtLeast(1e-4f)
                val ny = ry / halfH.coerceAtLeast(1e-4f)
                val dist = sqrt(nx * nx + ny * ny)
                val inner = (1f - feather * 2f).coerceIn(0f, 0.95f)
                1f - smoothstep(inner, 1f + feather, dist)
            }
        }
        return (if (mask.inverted) 1f - inside else inside).coerceIn(0f, 1f)
    }
}

/** Cut transitions between adjacent clips. */
enum class TransitionType { None, CrossFade, DipToBlack, SlideLeft, SlideRight, WipeLeft, ZoomIn }

data class Transition(val type: TransitionType = TransitionType.None, val durationMs: Long = 500L) {
    init {
        require(durationMs in 0L..5000L) { "Transition duration must be 0..5000 ms" }
    }
}

data class TransitionState(
    val active: Boolean,
    val progress: Float,
    val incomingAlpha: Float,
    val outgoingAlpha: Float,
    val brightnessScale: Float,
    val translateXFraction: Float,
    val scaleFactor: Float,
    val wipeFraction: Float
) {
    companion object {
        val Neutral = TransitionState(
            active = false, progress = 1f, incomingAlpha = 1f, outgoingAlpha = 0f,
            brightnessScale = 1f, translateXFraction = 0f, scaleFactor = 1f, wipeFraction = 1f
        )
    }
}

object TransitionMath {
    /** Clamps a cut transition so it never exceeds half of either adjacent clip. */
    fun effectiveDurationMs(prevClipLengthMs: Long, nextClipLengthMs: Long, transition: Transition?): Long {
        if (transition == null || transition.type == TransitionType.None || transition.durationMs <= 0L) return 0L
        if (prevClipLengthMs <= 0L || nextClipLengthMs <= 0L) return 0L
        return minOf(transition.durationMs, prevClipLengthMs / 2, nextClipLengthMs / 2).coerceAtLeast(0L)
    }

    /** Evaluates the visual state at [timelineMs] across the entire [edit]. */
    fun evaluateTimeline(edit: Edit, timelineMs: Long): TransitionState {
        val clips = edit.clips
        if (clips.size < 2) return TransitionState.Neutral
        val at = timelineMs.coerceIn(0L, edit.length)
        var cursor = 0L
        for (i in clips.indices) {
            val clip = clips[i]
            val start = cursor
            val end = cursor + clip.length
            // Check incoming transition on clip i (from clip i-1 -> clip i).
            if (i > 0) {
                val eff = effectiveDurationMs(clips[i - 1].length, clip.length, clip.transitionIn)
                if (eff > 0L) {
                    val half = eff / 2.0
                    val windowStart = (start - half).roundToLong()
                    val windowEnd = (start + half).roundToLong()
                    if (at in windowStart..windowEnd && windowEnd > windowStart) {
                        val raw = ((at - windowStart).toFloat() / (windowEnd - windowStart)).coerceIn(0f, 1f)
                        val p = Easing.evaluate(raw, EasingType.EaseInOut)
                        val type = clip.transitionIn!!.type
                        return when (type) {
                            TransitionType.None -> TransitionState.Neutral
                            TransitionType.CrossFade -> TransitionState(true, p, p, 1f - p, 1f, 0f, 1f, 1f)
                            TransitionType.DipToBlack -> {
                                // Brightness dips from 1 -> 0 at raw=0.5 (the cut), then rises 0 -> 1.
                                val dip = abs(raw - 0.5f) * 2f
                                val easedDip = Easing.evaluate(dip, EasingType.EaseInOut)
                                TransitionState(true, p, if (raw >= 0.5f) 1f else 0f, if (raw < 0.5f) 1f else 0f, easedDip, 0f, 1f, 1f)
                            }
                            TransitionType.SlideLeft -> {
                                val shift = if (raw < 0.5f) -raw * 2f else (1f - raw) * 2f
                                TransitionState(true, p, 1f, 1f, 1f, shift, 1f, 1f)
                            }
                            TransitionType.SlideRight -> {
                                val shift = if (raw < 0.5f) raw * 2f else -(1f - raw) * 2f
                                TransitionState(true, p, 1f, 1f, 1f, shift, 1f, 1f)
                            }
                            TransitionType.WipeLeft -> TransitionState(true, p, 1f, 1f, 1f, 0f, 1f, p)
                            TransitionType.ZoomIn -> {
                                val zoom = if (raw < 0.5f) 1f + 0.35f * (raw * 2f) else 1.35f - 0.35f * ((raw - 0.5f) * 2f)
                                val fade = 1f - 0.25f * sin(PI * raw).toFloat()
                                TransitionState(true, p, 1f, 1f, fade, 0f, zoom, 1f)
                            }
                        }
                    }
                }
            }
            cursor = end
        }
        return TransitionState.Neutral
    }
}

const val MAX_LAYERS = 24

enum class LayerKind { Video, Image, Text, Audio, Shape, Sticker, Effect }

enum class ShapeKind { Rectangle, RoundedRect, Circle, Pill }

/**
 * Multi-layer timeline item supporting video, image, text, sticker, timed effect, audio, and vector shape
 * overlays with independent timing, z-order, transforms, keyframes, masks, chroma key, blend modes, and audio fades.
 */
data class Layer(
    val id: String,
    val kind: LayerKind,
    val name: String,
    val startMs: Long,
    val endMs: Long,
    val zIndex: Int = 0,
    val sourceUri: String? = null,
    val text: String = "",
    val textColor: Int = titleColors[0],
    val textStyle: TitleStyle = TitleStyle.Classic,
    val shapeKind: ShapeKind = ShapeKind.RoundedRect,
    val shapeColor: Int = titleColors[0],
    val blendMode: BlendMode = BlendMode.Normal,
    val mask: MaskSpec = MaskSpec(),
    val transform: Transform2D = Transform2D(),
    val keyframes: List<KeyframeTrack> = emptyList(),
    val volume: Float = 1f,
    val muted: Boolean = false,
    val visible: Boolean = true,
    val speed: Float = 1f,
    val fadeInMs: Int = 0,
    val fadeOutMs: Int = 0,
    val textAnimation: TitleAnimation = TitleAnimation.None,
    val stickerKind: StickerKind = StickerKind.Sparkle,
    val effectKind: VideoEffectKind = VideoEffectKind.None,
    val effectIntensity: Float = 0.65f,
    val chromaKey: ChromaKeySpec = ChromaKeySpec()
) {
    init {
        require(id.isNotBlank() && id.none { it.isISOControl() }) { "Layer id must be non-blank" }
        require(name.length <= 80 && name.none { it.isISOControl() }) { "Invalid layer name" }
        require(startMs >= 0 && endMs > startMs) { "Layer range must be positive" }
        require(sourceUri?.startsWith("content://") != false) { "Layer source must be a content:// URI" }
        require(text.length <= 200) { "Layer text too long" }
        require(volume.isFinite() && volume in 0f..2f) { "Layer volume must be 0..2" }
        require(speed.isFinite() && speed in MIN_SPEED..MAX_SPEED) { "Layer speed out of range" }
        require(fadeInMs in 0..10_000 && fadeOutMs in 0..10_000) { "Layer audio fades must be 0..10000 ms" }
        require(effectIntensity.isFinite() && effectIntensity in 0f..1f) { "Effect intensity must be 0..1" }
    }

    val lengthMs: Long get() = endMs - startMs

    fun activeAt(timelineMs: Long): Boolean = visible && timelineMs in startMs until endMs

    fun transformAt(timelineMs: Long): Transform2D =
        transform.evaluate(keyframes, (timelineMs - startMs).coerceAtLeast(0L))

    fun volumeAt(timelineMs: Long): Float {
        if (muted || timelineMs !in startMs until endMs) return 0f
        val local = timelineMs - startMs
        val volTrack = keyframes.firstOrNull { it.property == KeyframeProperty.Volume }
        var v = volTrack?.evaluate(local, volume) ?: volume
        if (fadeInMs > 0 && local < fadeInMs) {
            v *= (local.toFloat() / fadeInMs).coerceIn(0f, 1f)
        }
        val remaining = endMs - timelineMs
        if (fadeOutMs > 0 && remaining < fadeOutMs) {
            v *= (remaining.toFloat() / fadeOutMs).coerceIn(0f, 1f)
        }
        return v.coerceIn(0f, 2f)
    }
}
