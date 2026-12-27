@file:Suppress("UnsafeOptInUsageError")
package dev.nexcut.studio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Typeface
import android.opengl.GLES20
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.OverlaySettings
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import androidx.media3.effect.MatrixTransformation
import androidx.media3.effect.RgbMatrix
import androidx.media3.effect.StaticOverlaySettings
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Draws a title exactly as it appears in the export. Used by the preview too. */
class TitleArt(context: Context) {
    private val heading: Typeface = ResourcesCompat.getFont(context, R.font.manrope) ?: Typeface.DEFAULT_BOLD
    private val body: Typeface = ResourcesCompat.getFont(context, R.font.inter) ?: Typeface.DEFAULT

    /** Renders [text] (first [chars] characters) for a frame of [frameWidth] × [frameHeight] pixels. */
    fun render(edit: Edit, frameWidth: Int, frameHeight: Int, chars: Int = edit.title.length): Bitmap =
        renderText(
            fullText = edit.title,
            shownChars = chars,
            style = edit.titleStyle,
            colorArgb = edit.titleColor,
            position = edit.titlePosition,
            frameWidth = frameWidth,
            frameHeight = frameHeight
        )

    fun renderText(
        fullText: String,
        shownChars: Int,
        style: TitleStyle,
        colorArgb: Int,
        position: Int,
        frameWidth: Int,
        frameHeight: Int
    ): Bitmap {
        val text = fullText.take(shownChars).ifEmpty { " " }
        val size = frameHeight * when (style) {
            TitleStyle.Bold -> 0.10f
            TitleStyle.Minimal -> 0.055f
            else -> 0.075f
        }
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            typeface = Typeface.create(
                if (style == TitleStyle.Minimal) body else heading,
                if (style == TitleStyle.Minimal) Typeface.NORMAL else Typeface.BOLD
            )
            color = if (style == TitleStyle.Boxed) contrastOn(colorArgb) else colorArgb
        }
        val align = when (position % 3) {
            0 -> Layout.Alignment.ALIGN_NORMAL
            2 -> Layout.Alignment.ALIGN_OPPOSITE
            else -> Layout.Alignment.ALIGN_CENTER
        }
        val maxWidth = (frameWidth * 0.84f).toInt().coerceAtLeast(1)
        // Lay out the full title so the box doesn't resize while a typewriter animation runs.
        val full = StaticLayout.Builder.obtain(fullText.ifEmpty { " " }, 0, fullText.length.coerceAtLeast(1), paint, maxWidth)
            .setAlignment(align).setMaxLines(4).setEllipsize(android.text.TextUtils.TruncateAt.END).build()
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, full.widthUsed())
            .setAlignment(align).setMaxLines(4).setEllipsize(android.text.TextUtils.TruncateAt.END).build()
        val pad = (size * if (style == TitleStyle.Glow) 0.9f else 0.35f).roundToInt()
        val width = full.widthUsed() + pad * 2
        val height = full.height + pad * 2
        val bitmap = createBitmap(width.coerceAtLeast(1), height.coerceAtLeast(1))
        val canvas = Canvas(bitmap)
        val box = RectF(0f, 0f, width.toFloat(), height.toFloat())
        when (style) {
            TitleStyle.Classic -> canvas.drawRoundRect(
                box, size * .25f, size * .25f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(115, 0, 0, 0) }
            )
            TitleStyle.Boxed -> canvas.drawRoundRect(
                box, size * .3f, size * .3f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colorArgb }
            )
            else -> Unit
        }
        canvas.translate(pad.toFloat(), pad.toFloat())
        when (style) {
            TitleStyle.Bold -> {
                val fill = paint.color
                paint.style = Paint.Style.STROKE; paint.strokeWidth = size * .12f
                paint.strokeJoin = Paint.Join.ROUND; paint.color = Color.argb(230, 10, 8, 16)
                layout.draw(canvas)
                paint.style = Paint.Style.FILL; paint.color = fill
            }
            TitleStyle.Glow -> {
                val fill = paint.color
                paint.maskFilter = BlurMaskFilter(size * .45f, BlurMaskFilter.Blur.NORMAL)
                layout.draw(canvas)
                paint.maskFilter = null; paint.color = Color.WHITE
                paint.setShadowLayer(size * .12f, 0f, 0f, fill)
            }
            TitleStyle.Minimal -> paint.setShadowLayer(size * .08f, 0f, size * .04f, Color.argb(160, 0, 0, 0))
            else -> Unit
        }
        layout.draw(canvas)
        return bitmap
    }

    private fun StaticLayout.widthUsed(): Int =
        ceil((0 until lineCount).maxOf { getLineWidth(it) }).toInt().coerceAtLeast(1)

    private fun contrastOn(color: Int): Int {
        val luma = 0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color)
        return if (luma > 160) Color.rgb(18, 16, 22) else Color.WHITE
    }

    companion object {
        /** Media3 frame anchors for a 3 × 3 position: (background x, y, overlay x, y). */
        fun anchors(position: Int): FloatArray {
            val col = position % 3
            val row = position / 3
            return floatArrayOf(
                floatArrayOf(-.88f, 0f, .88f)[col], floatArrayOf(.82f, 0f, -.82f)[row],
                floatArrayOf(-1f, 0f, 1f)[col], floatArrayOf(1f, 0f, -1f)[row]
            )
        }
    }
}

/** Export overlay. Re-renders only when the number of visible characters changes. */
/** [offsetMs] is where this clip starts on the timeline, so the title animation runs on timeline time. */
class TitleOverlay(
    private val art: TitleArt,
    private val edit: Edit,
    private val width: Int,
    private val height: Int,
    private val offsetMs: Long = 0
) : BitmapOverlay() {
    private var first = C.TIME_UNSET
    private var shown = -1
    private var bitmap: Bitmap? = null
    private val anchor = TitleArt.anchors(edit.titlePosition)

    private fun frameAt(us: Long): TitleFrame {
        if (first == C.TIME_UNSET) first = us
        return TitleMotion.at(edit.titleAnimation, edit.title.length, offsetMs + (us - first) / 1000)
    }

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        val chars = frameAt(presentationTimeUs).shownChars
        if (chars != shown || bitmap == null) {
            bitmap = art.render(edit, width, height, chars)
            shown = chars
        }
        return requireNotNull(bitmap)
    }

    override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings {
        val f = frameAt(presentationTimeUs)
        return StaticOverlaySettings.Builder()
            .setAlphaScale(f.alpha)
            .setScale(f.scale, f.scale)
            .setBackgroundFrameAnchor(anchor[0], (anchor[1] + f.rise * 2).coerceIn(-1f, 1f))
            .setOverlayFrameAnchor(anchor[2], anchor[3])
            .build()
    }
}

/** Renders active overlay layers (text, shape, image) and edit-level masks with blend modes & keyframes. */
class LayerArt(private val context: Context) {
    private val titleArt = TitleArt(context)
    private val imageCache = HashMap<String, Bitmap?>()

    private fun porterDuffFor(mode: BlendMode): PorterDuff.Mode = when (mode) {
        BlendMode.Normal -> PorterDuff.Mode.SRC_OVER
        BlendMode.Multiply -> PorterDuff.Mode.MULTIPLY
        BlendMode.Screen -> PorterDuff.Mode.SCREEN
        BlendMode.Overlay -> PorterDuff.Mode.OVERLAY
        BlendMode.Add -> PorterDuff.Mode.ADD
        BlendMode.Darken -> PorterDuff.Mode.DARKEN
        BlendMode.Lighten -> PorterDuff.Mode.LIGHTEN
    }

    private fun decodeImage(uri: String?): Bitmap? {
        if (uri == null) return null
        return imageCache.getOrPut(uri) {
            runCatching {
                context.contentResolver.openInputStream(uri.toUri())?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                }
            }.getOrNull()
        }
    }

    fun renderComposite(edit: Edit, frameWidth: Int, frameHeight: Int, timelineMs: Long): Bitmap {
        val w = frameWidth.coerceAtLeast(1)
        val h = frameHeight.coerceAtLeast(1)
        val bitmap = createBitmap(w, h)
        val canvas = Canvas(bitmap)

        // Draw primary edit mask matte if enabled (darkens outside masked region cleanly in preview & export).
        if (edit.mask.isActive) {
            drawMaskMatte(canvas, w, h, edit.mask)
        }

        val activeLayers = edit.layersAt(timelineMs).filter { it.kind != LayerKind.Audio && it.kind != LayerKind.Video }
        for (layer in activeLayers) {
            val tr = layer.transformAt(timelineMs)
            if (tr.opacity <= 0.005f || tr.scale <= 0.001f) continue
            val layerBitmap = renderSingleLayer(layer, w, h) ?: continue
            val masked = if (layer.mask.isActive) applyMaskToBitmap(layerBitmap, layer.mask, w.toFloat() / h) else layerBitmap
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                alpha = (tr.opacity * 255).roundToInt().coerceIn(0, 255)
                xfermode = PorterDuffXfermode(porterDuffFor(layer.blendMode))
            }
            canvas.save()
            val cx = w * (0.5f + tr.x * 0.5f)
            val cy = h * (0.5f + tr.y * 0.5f)
            canvas.translate(cx, cy)
            canvas.rotate(tr.rotationDeg)
            canvas.scale(tr.scale, tr.scale)
            canvas.drawBitmap(masked, -masked.width / 2f, -masked.height / 2f, paint)
            canvas.restore()
            if (masked !== layerBitmap) masked.recycle()
            if (layer.kind != LayerKind.Image) layerBitmap.recycle()
        }
        return bitmap
    }

    private fun renderSingleLayer(layer: Layer, frameWidth: Int, frameHeight: Int): Bitmap? = when (layer.kind) {
        LayerKind.Text -> {
            if (layer.text.isBlank()) null
            else titleArt.renderText(
                fullText = layer.text,
                shownChars = layer.text.length,
                style = layer.textStyle,
                colorArgb = layer.textColor,
                position = 4,
                frameWidth = frameWidth,
                frameHeight = frameHeight
            )
        }
        LayerKind.Shape -> {
            val sw = (minOf(frameWidth, frameHeight) * 0.36f).roundToInt().coerceAtLeast(16)
            val sh = sw
            val bmp = createBitmap(sw, sh)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = layer.shapeColor }
            val rect = RectF(0f, 0f, sw.toFloat(), sh.toFloat())
            when (layer.shapeKind) {
                ShapeKind.Rectangle -> c.drawRect(rect, p)
                ShapeKind.RoundedRect -> c.drawRoundRect(rect, sw * 0.18f, sh * 0.18f, p)
                ShapeKind.Circle -> c.drawOval(rect, p)
                ShapeKind.Pill -> {
                    val pillRect = RectF(0f, sh * 0.22f, sw.toFloat(), sh * 0.78f)
                    c.drawRoundRect(pillRect, sh * 0.28f, sh * 0.28f, p)
                }
            }
            bmp
        }
        LayerKind.Image -> decodeImage(layer.sourceUri)
        else -> null
    }

    private fun applyMaskToBitmap(src: Bitmap, mask: MaskSpec, aspect: Float): Bitmap {
        val w = src.width
        val h = src.height
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        val pixels = IntArray(w * h)
        out.getPixels(pixels, 0, w, 0, 0, w, h)
        for (py in 0 until h) {
            val ny = (py + 0.5f) / h
            for (px in 0 until w) {
                val nx = (px + 0.5f) / w
                val m = MaskMath.alphaAt(mask, nx, ny, aspect)
                val idx = py * w + px
                val argb = pixels[idx]
                val a = ((argb ushr 24) * m).roundToInt().coerceIn(0, 255)
                pixels[idx] = (a shl 24) or (argb and 0x00FFFFFF)
            }
        }
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    private fun drawMaskMatte(canvas: Canvas, width: Int, height: Int, mask: MaskSpec) {
        // Sample onto a coarse matte grid and scale up smoothly so export/preview stay fast.
        val gw = 96
        val gh = (96f * height / width).roundToInt().coerceIn(32, 160)
        val matte = createBitmap(gw, gh)
        val pixels = IntArray(gw * gh)
        val aspect = width.toFloat() / height
        for (py in 0 until gh) {
            val ny = (py + 0.5f) / gh
            for (px in 0 until gw) {
                val nx = (px + 0.5f) / gw
                val keep = MaskMath.alphaAt(mask, nx, ny, aspect)
                val darkAlpha = ((1f - keep) * 255f).roundToInt().coerceIn(0, 255)
                pixels[py * gw + px] = Color.argb(darkAlpha, 0, 0, 0)
            }
        }
        matte.setPixels(pixels, 0, gw, 0, 0, gw, gh)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(matte, null, RectF(0f, 0f, width.toFloat(), height.toFloat()), paint)
        matte.recycle()
    }
}

/** Export overlay for multi-layer compositions and frame masks. */
class LayerOverlay(
    private val art: LayerArt,
    private val edit: Edit,
    private val width: Int,
    private val height: Int,
    private val offsetMs: Long = 0L
) : BitmapOverlay() {
    private var first = C.TIME_UNSET
    private var lastBucket = Long.MIN_VALUE
    private var bitmap: Bitmap? = null

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        if (first == C.TIME_UNSET) first = presentationTimeUs
        val timelineMs = offsetMs + (presentationTimeUs - first) / 1000L
        // Quantize to ~30fps buckets when animated, or once when static.
        val bucket = if (edit.layers.any { it.keyframes.isNotEmpty() }) timelineMs / 33L else {
            // Re-render only when active layer set changes.
            var maskBits = if (edit.mask.isActive) 1L else 0L
            edit.layersAt(timelineMs).forEachIndexed { idx, layer ->
                maskBits = maskBits or (1L shl ((idx + 1).coerceAtMost(62)))
            }
            maskBits
        }
        if (bucket != lastBucket || bitmap == null) {
            bitmap = art.renderComposite(edit, width, height, timelineMs)
            lastBucket = bucket
        }
        return requireNotNull(bitmap)
    }

    override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings =
        StaticOverlaySettings.Builder().build()
}

/** Dynamic RGB color matrix shared by LivePreview and Render for keyframes and cut transitions. */
class KeyframedRgbMatrix(
    private val editProvider: () -> Edit?,
    private val timeOffsetMs: Long = 0L,
    private val fallbackMatrix: () -> FloatArray = { ColorMath.identity }
) : RgbMatrix {
    override fun getMatrix(presentationTimeUs: Long, useHdr: Boolean): FloatArray {
        val edit = editProvider() ?: return fallbackMatrix()
        val timelineMs = timeOffsetMs + (presentationTimeUs / 1000L).coerceAtLeast(0L)
        return if (ColorMath.isNeutralAt(edit, timelineMs)) ColorMath.identity
        else ColorMath.matrixAt(edit, timelineMs)
    }
}

/** Dynamic 2D transform matrix shared by LivePreview and Render for keyframes and slide/zoom transitions. */
class KeyframedMatrixTransformation(
    private val editProvider: () -> Edit?,
    private val timeOffsetMs: Long = 0L
) : MatrixTransformation {
    override fun getMatrix(presentationTimeUs: Long): Matrix {
        val matrix = Matrix()
        val edit = editProvider() ?: return matrix
        val timelineMs = timeOffsetMs + (presentationTimeUs / 1000L).coerceAtLeast(0L)
        val tr = Transform2D().evaluate(edit.keyframes, timelineMs)
        val cut = TransitionMath.evaluateTimeline(edit, timelineMs)
        val sx = (tr.scale * cut.scaleFactor).coerceAtLeast(0.01f)
        val sy = sx
        if (sx != 1f || sy != 1f) matrix.postScale(sx, sy)
        if (tr.rotationDeg != 0f) matrix.postRotate(tr.rotationDeg)
        val tx = (tr.x + cut.translateXFraction) * 2f
        val ty = -tr.y * 2f
        if (tx != 0f || ty != 0f) matrix.postTranslate(tx, ty)
        return matrix
    }
}

/** Dynamic GL shader applying root [Edit.blendMode] identically in LivePreview and Render. */
class BlendModeEffect(
    private val editProvider: () -> Edit?,
    private val dynamic: Boolean = false
) : GlEffect {
    internal fun currentMode(): BlendMode = editProvider()?.blendMode ?: BlendMode.Normal

    override fun isNoOp(inputWidth: Int, inputHeight: Int): Boolean =
        !dynamic && currentMode() == BlendMode.Normal

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram =
        BlendModeShaderProgram(useHdr, ::currentMode)

    companion object {
        internal fun modeCode(mode: BlendMode): Int = when (mode) {
            BlendMode.Normal -> 0
            BlendMode.Multiply -> 1
            BlendMode.Screen -> 2
            BlendMode.Overlay -> 3
            BlendMode.Add -> 4
            BlendMode.Darken -> 5
            BlendMode.Lighten -> 6
        }

        internal fun applyChannel(mode: BlendMode, value: Float): Float {
            val c = value.coerceIn(0f, 1f)
            return when (mode) {
                BlendMode.Normal -> c
                BlendMode.Multiply, BlendMode.Screen, BlendMode.Overlay, BlendMode.Add ->
                    BlendMath.blendChannel(mode, c, c)
                BlendMode.Darken -> BlendMath.blendChannel(BlendMode.Darken, c, c * 0.7f)
                BlendMode.Lighten -> BlendMath.blendChannel(BlendMode.Lighten, c, 1f - (1f - c) * 0.7f)
            }
        }

        internal fun applyToBitmap(mode: BlendMode, source: Bitmap): Bitmap {
            val out = source.copy(Bitmap.Config.ARGB_8888, true)
            if (mode == BlendMode.Normal) return out
            val w = out.width
            val h = out.height
            val pixels = IntArray(w * h)
            out.getPixels(pixels, 0, w, 0, 0, w, h)
            for (i in pixels.indices) {
                val argb = pixels[i]
                val a = argb ushr 24
                val r = (applyChannel(mode, ((argb ushr 16) and 0xFF) / 255f) * 255f).roundToInt().coerceIn(0, 255)
                val g = (applyChannel(mode, ((argb ushr 8) and 0xFF) / 255f) * 255f).roundToInt().coerceIn(0, 255)
                val b = (applyChannel(mode, (argb and 0xFF) / 255f) * 255f).roundToInt().coerceIn(0, 255)
                pixels[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
            out.setPixels(pixels, 0, w, 0, 0, w, h)
            return out
        }
    }
}

private class BlendModeShaderProgram(
    useHdr: Boolean,
    private val modeProvider: () -> BlendMode
) : BaseGlShaderProgram(useHdr, 1) {
    private val glProgram: GlProgram

    init {
        try {
            glProgram = GlProgram(VERTEX_SHADER, FRAGMENT_SHADER)
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }
        glProgram.setBufferAttribute("aFramePosition", GlUtil.getNormalizedCoordinateBounds(), 4)
    }

    override fun configure(inputWidth: Int, inputHeight: Int): Size = Size(inputWidth, inputHeight)

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        try {
            glProgram.use()
            glProgram.setIntUniform("uBlendMode", BlendModeEffect.modeCode(modeProvider()))
            glProgram.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
            glProgram.bindAttributesAndUniforms()
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e, presentationTimeUs)
        }
    }

    override fun release() {
        super.release()
        try {
            glProgram.delete()
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }
    }

    private companion object {
        const val VERTEX_SHADER = """
            #version 100
            attribute vec4 aFramePosition;
            varying vec2 vTexSamplingCoord;
            void main() {
              gl_Position = aFramePosition;
              vTexSamplingCoord = aFramePosition.xy * 0.5 + 0.5;
            }
        """
        const val FRAGMENT_SHADER = """
            #version 100
            precision mediump float;
            uniform sampler2D uTexSampler;
            uniform int uBlendMode;
            varying vec2 vTexSamplingCoord;

            float blendChannel(int mode, float b) {
              if (mode == 1) return b * b;
              if (mode == 2) return 1.0 - (1.0 - b) * (1.0 - b);
              if (mode == 3) return b < 0.5 ? (2.0 * b * b) : (1.0 - 2.0 * (1.0 - b) * (1.0 - b));
              if (mode == 4) return min(b + b, 1.0);
              if (mode == 5) return min(b, b * 0.7);
              if (mode == 6) return max(b, 1.0 - (1.0 - b) * 0.7);
              return b;
            }

            void main() {
              vec4 c = texture2D(uTexSampler, vTexSamplingCoord);
              vec3 rgb = clamp(c.rgb, 0.0, 1.0);
              if (uBlendMode == 0) {
                gl_FragColor = c;
              } else {
                gl_FragColor = vec4(
                  blendChannel(uBlendMode, rgb.r),
                  blendChannel(uBlendMode, rgb.g),
                  blendChannel(uBlendMode, rgb.b),
                  c.a
                );
              }
            }
        """
    }
}

class ConstantSpeedProvider(private val speed: Float) : SpeedProvider {
    override fun getSpeed(timeUs: Long): Float = speed
    override fun getNextSpeedChangeTimeUs(timeUs: Long): Long = C.TIME_UNSET
}

/** Applies [SoundShaper] (fade in/out, keyframed volume/ducking, Auto Level) to the final mix. */
class ShapeAudioProcessor(
    private val lengthMs: Long,
    private val fadeMs: Int,
    private val autoLevel: Boolean,
    private val volumeTrack: KeyframeTrack? = null,
    private val fadeInMs: Int = fadeMs,
    private val fadeOutMs: Int = fadeMs
) : BaseAudioProcessor() {
    private var shaper: SoundShaper? = null
    private var scratch = FloatArray(0)

    private fun createShaper(format: AudioProcessor.AudioFormat): SoundShaper {
        val sr = format.sampleRate.coerceAtLeast(1)
        val totalFrames = (lengthMs * sr / 1000L).coerceAtLeast(1L)
        val inFrames = fadeInMs.toLong() * sr / 1000L
        val outFrames = fadeOutMs.toLong() * sr / 1000L
        val needsEnvelope = volumeTrack != null || (fadeInMs != fadeOutMs && (inFrames > 0 || outFrames > 0))
        val envelope: ((Long) -> Float)? = if (!needsEnvelope) null else { frameIdx ->
            var gain = volumeTrack?.evaluate(frameIdx * 1000L / sr, 1f) ?: 1f
            if (inFrames > 0 && frameIdx < inFrames) {
                gain *= (frameIdx.toFloat() / inFrames).coerceIn(0f, 1f)
            }
            val remaining = (totalFrames - 1L - frameIdx).coerceAtLeast(0L)
            if (outFrames > 0 && remaining < outFrames) {
                gain *= (remaining.toFloat() / outFrames).coerceIn(0f, 1f)
            }
            gain
        }
        val symmetricFade = if (needsEnvelope) 0 else fadeInMs
        return SoundShaper(
            sampleRate = format.sampleRate,
            channels = format.channelCount,
            totalFrames = totalFrames,
            fadeMs = symmetricFade,
            autoLevel = autoLevel,
            envelopeAtFrame = envelope
        )
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (fadeInMs <= 0 && fadeOutMs <= 0 && !autoLevel && volumeTrack == null) return AudioProcessor.AudioFormat.NOT_SET
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT && inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT)
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        return inputAudioFormat
    }

    override fun onFlush() {
        shaper = createShaper(inputAudioFormat)
    }

    override fun onReset() { shaper = null }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val format = inputAudioFormat
        val float = format.encoding == C.ENCODING_PCM_FLOAT
        val bytes = if (float) 4 else 2
        val count = inputBuffer.remaining() / bytes
        if (scratch.size < count) scratch = FloatArray(count)
        val input = inputBuffer.order(ByteOrder.nativeOrder())
        for (i in 0 until count) scratch[i] = if (float) input.getFloat() else input.getShort() / 32768f
        val frames = count / format.channelCount
        (shaper ?: createShaper(format).also { shaper = it }).process(scratch, frames)
        val out = replaceOutputBuffer(count * bytes)
        for (i in 0 until count) {
            if (float) out.putFloat(scratch[i])
            else out.putShort((scratch[i] * 32767f).roundToInt().coerceIn(-32768, 32767).toShort())
        }
        out.flip()
    }
}
