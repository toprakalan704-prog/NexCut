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
import android.graphics.Path as AndroidPath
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
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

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
            TitleStyle.Editorial -> 0.068f
            else -> 0.075f
        }
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            typeface = Typeface.create(
                if (style == TitleStyle.Minimal) body else heading,
                if (style == TitleStyle.Minimal) Typeface.NORMAL else Typeface.BOLD
            )
            if (style == TitleStyle.Editorial) letterSpacing = 0.04f
            color = if (style == TitleStyle.Boxed) contrastOn(colorArgb) else colorArgb
        }
        val align = when (position % 3) {
            0 -> Layout.Alignment.ALIGN_NORMAL
            2 -> Layout.Alignment.ALIGN_OPPOSITE
            else -> Layout.Alignment.ALIGN_CENTER
        }
        val maxWidth = (frameWidth * 0.84f).toInt().coerceAtLeast(1)
        val full = StaticLayout.Builder.obtain(fullText.ifEmpty { " " }, 0, fullText.length.coerceAtLeast(1), paint, maxWidth)
            .setAlignment(align).setMaxLines(4).setEllipsize(android.text.TextUtils.TruncateAt.END).build()
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, full.widthUsed())
            .setAlignment(align).setMaxLines(4).setEllipsize(android.text.TextUtils.TruncateAt.END).build()
        val pad = (size * if (style == TitleStyle.Glow || style == TitleStyle.Neon) 0.9f else 0.38f).roundToInt()
        val extraLeft = if (style == TitleStyle.Editorial) (size * 0.35f).roundToInt() else 0
        val width = full.widthUsed() + pad * 2 + extraLeft
        val height = full.height + pad * 2
        val bitmap = createBitmap(width.coerceAtLeast(1), height.coerceAtLeast(1))
        val canvas = Canvas(bitmap)
        val box = RectF(0f, 0f, width.toFloat(), height.toFloat())
        when (style) {
            TitleStyle.Classic -> canvas.drawRoundRect(
                box, size * .25f, size * .25f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(128, 9, 10, 14) }
            )
            TitleStyle.Boxed -> canvas.drawRoundRect(
                box, size * .3f, size * .3f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colorArgb }
            )
            TitleStyle.Editorial -> {
                canvas.drawRoundRect(
                    box, size * .18f, size * .18f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(185, 11, 13, 19) }
                )
                val accentBar = RectF(pad * 0.4f, pad * 0.55f, pad * 0.4f + size * 0.14f, height - pad * 0.55f)
                canvas.drawRoundRect(
                    accentBar, size * 0.07f, size * 0.07f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colorArgb }
                )
                paint.color = Color.WHITE
            }
            else -> Unit
        }
        canvas.translate((pad + extraLeft).toFloat(), pad.toFloat())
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
            TitleStyle.Neon -> {
                val fill = paint.color
                paint.style = Paint.Style.STROKE; paint.strokeWidth = size * 0.16f
                paint.strokeJoin = Paint.Join.ROUND
                paint.maskFilter = BlurMaskFilter(size * 0.35f, BlurMaskFilter.Blur.NORMAL)
                layout.draw(canvas)
                paint.maskFilter = null
                paint.style = Paint.Style.STROKE; paint.strokeWidth = size * 0.07f; paint.color = fill
                layout.draw(canvas)
                paint.style = Paint.Style.FILL; paint.color = Color.WHITE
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

/** Applies ColorMath directly to a small frame bitmap to build live filter preview thumbnails. */
object FilterThumbnails {
    fun renderLook(source: Bitmap, look: Look): Bitmap {
        val out = source.copy(Bitmap.Config.ARGB_8888, true)
        if (look == Look.None) return out
        val m = ColorMath.matrix(look, 0f, 0f, 0f, 1f)
        val w = out.width
        val h = out.height
        val pixels = IntArray(w * h)
        out.getPixels(pixels, 0, w, 0, 0, w, h)
        for (i in pixels.indices) {
            val argb = pixels[i]
            val a = argb ushr 24
            val r = ((argb ushr 16) and 0xFF) / 255f
            val g = ((argb ushr 8) and 0xFF) / 255f
            val b = (argb and 0xFF) / 255f
            val rgb = ColorMath.apply(m, r, g, b)
            val nr = (rgb[0].coerceIn(0f, 1f) * 255f).roundToInt()
            val ng = (rgb[1].coerceIn(0f, 1f) * 255f).roundToInt()
            val nb = (rgb[2].coerceIn(0f, 1f) * 255f).roundToInt()
            pixels[i] = (a shl 24) or (nr shl 16) or (ng shl 8) or nb
        }
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }
}

/** Renders active overlay layers (text with motion, stickers, shapes, keyed/masked images) identically in preview & export. */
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

        val activeLayers = edit.layersAt(timelineMs).filter {
            it.kind != LayerKind.Audio && it.kind != LayerKind.Video && it.kind != LayerKind.Effect
        }
        for (layer in activeLayers) {
            val tr = layer.transformAt(timelineMs)
            if (tr.opacity <= 0.005f || tr.scale <= 0.001f) continue
            val localMs = (timelineMs - layer.startMs).coerceAtLeast(0L)
            val textAnim = if (layer.kind == LayerKind.Text) {
                TitleMotion.at(layer.textAnimation, layer.text.length, localMs)
            } else null
            val layerBitmap = renderSingleLayer(layer, w, h, textAnim?.shownChars ?: layer.text.length) ?: continue
            var processed = layerBitmap
            if (layer.chromaKey.enabled) {
                processed = applyChromaKeyToBitmap(processed, layer.chromaKey)
            }
            if (layer.mask.isActive) {
                val masked = applyMaskToBitmap(processed, layer.mask, w.toFloat() / h)
                if (processed !== layerBitmap) processed.recycle()
                processed = masked
            }
            val finalAlpha = (tr.opacity * (textAnim?.alpha ?: 1f)).coerceIn(0f, 1f)
            val finalScale = (tr.scale * (textAnim?.scale ?: 1f)).coerceAtLeast(0.01f)
            val finalRisePx = -(textAnim?.rise ?: 0f) * h
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                alpha = (finalAlpha * 255).roundToInt().coerceIn(0, 255)
                xfermode = PorterDuffXfermode(porterDuffFor(layer.blendMode))
            }
            canvas.save()
            val cx = w * (0.5f + tr.x * 0.5f)
            val cy = h * (0.5f + tr.y * 0.5f) + finalRisePx
            canvas.translate(cx, cy)
            canvas.rotate(tr.rotationDeg)
            canvas.scale(finalScale, finalScale)
            canvas.drawBitmap(processed, -processed.width / 2f, -processed.height / 2f, paint)
            canvas.restore()
            if (processed !== layerBitmap) processed.recycle()
            if (layer.kind != LayerKind.Image) layerBitmap.recycle()
        }
        return bitmap
    }

    private fun renderSingleLayer(layer: Layer, frameWidth: Int, frameHeight: Int, shownChars: Int): Bitmap? = when (layer.kind) {
        LayerKind.Text -> {
            if (layer.text.isBlank()) null
            else titleArt.renderText(
                fullText = layer.text,
                shownChars = shownChars,
                style = layer.textStyle,
                colorArgb = layer.textColor,
                position = 4,
                frameWidth = frameWidth,
                frameHeight = frameHeight
            )
        }
        LayerKind.Shape -> {
            val sw = (minOf(frameWidth, frameHeight) * 0.36f).roundToInt().coerceAtLeast(16)
            val bmp = createBitmap(sw, sw)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = layer.shapeColor }
            val rect = RectF(0f, 0f, sw.toFloat(), sw.toFloat())
            when (layer.shapeKind) {
                ShapeKind.Rectangle -> c.drawRect(rect, p)
                ShapeKind.RoundedRect -> c.drawRoundRect(rect, sw * 0.18f, sw * 0.18f, p)
                ShapeKind.Circle -> c.drawOval(rect, p)
                ShapeKind.Pill -> {
                    val pillRect = RectF(0f, sw * 0.22f, sw.toFloat(), sw * 0.78f)
                    c.drawRoundRect(pillRect, sw * 0.28f, sw * 0.28f, p)
                }
            }
            bmp
        }
        LayerKind.Sticker -> renderSticker(layer.stickerKind, layer.shapeColor, minOf(frameWidth, frameHeight))
        LayerKind.Image -> decodeImage(layer.sourceUri)
        else -> null
    }

    private fun renderSticker(kind: StickerKind, tint: Int, refSize: Int): Bitmap {
        val sz = (refSize * 0.28f).roundToInt().coerceIn(32, 320)
        val bmp = createBitmap(sz, sz)
        val c = Canvas(bmp)
        val cx = sz / 2f
        val cy = sz / 2f
        val r = sz * 0.40f
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tint; style = Paint.Style.FILL }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = tint
            style = Paint.Style.STROKE
            strokeWidth = sz * 0.065f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        when (kind) {
            StickerKind.Sparkle -> {
                val p = AndroidPath().apply {
                    moveTo(cx, cy - r)
                    quadTo(cx, cy, cx + r, cy)
                    quadTo(cx, cy, cx, cy + r)
                    quadTo(cx, cy, cx - r, cy)
                    quadTo(cx, cy, cx, cy - r)
                    close()
                }
                c.drawPath(p, fill)
                c.drawCircle(cx + r * 0.72f, cy - r * 0.72f, sz * 0.055f, fill)
            }
            StickerKind.StarBurst -> {
                val p = AndroidPath()
                val pts = 10
                for (i in 0 until pts * 2) {
                    val rad = if (i % 2 == 0) r else r * 0.48f
                    val ang = i * PI / pts - PI / 2
                    val x = cx + (rad * cos(ang)).toFloat()
                    val y = cy + (rad * sin(ang)).toFloat()
                    if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
                }
                p.close()
                c.drawPath(p, fill)
            }
            StickerKind.Arrow -> {
                val p = AndroidPath().apply {
                    moveTo(cx - r, cy)
                    lineTo(cx + r * 0.7f, cy)
                    moveTo(cx + r * 0.15f, cy - r * 0.55f)
                    lineTo(cx + r * 0.78f, cy)
                    lineTo(cx + r * 0.15f, cy + r * 0.55f)
                }
                c.drawPath(p, stroke)
            }
            StickerKind.Heart -> {
                val p = AndroidPath().apply {
                    moveTo(cx, cy + r * 0.75f)
                    cubicTo(cx - r * 1.15f, cy + r * 0.05f, cx - r * 0.85f, cy - r * 0.95f, cx, cy - r * 0.25f)
                    cubicTo(cx + r * 0.85f, cy - r * 0.95f, cx + r * 1.15f, cy + r * 0.05f, cx, cy + r * 0.75f)
                    close()
                }
                c.drawPath(p, fill)
            }
            StickerKind.FocusFrame -> {
                val d = r * 0.85f
                val arm = r * 0.42f
                val p = AndroidPath().apply {
                    moveTo(cx - d, cy - d + arm); lineTo(cx - d, cy - d); lineTo(cx - d + arm, cy - d)
                    moveTo(cx + d - arm, cy - d); lineTo(cx + d, cy - d); lineTo(cx + d, cy - d + arm)
                    moveTo(cx + d, cy + d - arm); lineTo(cx + d, cy + d); lineTo(cx + d - arm, cy + d)
                    moveTo(cx - d + arm, cy + d); lineTo(cx - d, cy + d); lineTo(cx - d, cy + d - arm)
                }
                c.drawPath(p, stroke)
            }
            StickerKind.PlayBadge -> {
                c.drawCircle(cx, cy, r, fill)
                val tri = AndroidPath().apply {
                    moveTo(cx - r * 0.28f, cy - r * 0.44f)
                    lineTo(cx + r * 0.48f, cy)
                    lineTo(cx - r * 0.28f, cy + r * 0.44f)
                    close()
                }
                c.drawPath(tri, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(9, 10, 14) })
            }
            StickerKind.CheckBadge -> {
                c.drawCircle(cx, cy, r, fill)
                val tick = AndroidPath().apply {
                    moveTo(cx - r * 0.42f, cy + r * 0.02f)
                    lineTo(cx - r * 0.08f, cy + r * 0.36f)
                    lineTo(cx + r * 0.46f, cy - r * 0.32f)
                }
                c.drawPath(
                    tick,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.rgb(9, 10, 14)
                        style = Paint.Style.STROKE
                        strokeWidth = sz * 0.08f
                        strokeCap = Paint.Cap.ROUND
                        strokeJoin = Paint.Join.ROUND
                    }
                )
            }
            StickerKind.WaveLine -> {
                val p = AndroidPath().apply {
                    moveTo(cx - r, cy)
                    quadTo(cx - r * 0.5f, cy - r * 0.65f, cx, cy)
                    quadTo(cx + r * 0.5f, cy + r * 0.65f, cx + r, cy)
                }
                c.drawPath(p, stroke)
            }
        }
        return bmp
    }

    private fun applyChromaKeyToBitmap(src: Bitmap, spec: ChromaKeySpec): Bitmap {
        val w = src.width
        val h = src.height
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        val pixels = IntArray(w * h)
        out.getPixels(pixels, 0, w, 0, 0, w, h)
        for (i in pixels.indices) {
            val argb = pixels[i]
            val a0 = (argb ushr 24) / 255f
            val r = ((argb ushr 16) and 0xFF) / 255f
            val g = ((argb ushr 8) and 0xFF) / 255f
            val b = (argb and 0xFF) / 255f
            val res = ChromaKeyMath.evaluate(spec, r, g, b)
            val na = (a0 * res[3] * 255f).roundToInt().coerceIn(0, 255)
            val nr = (res[0] * 255f).roundToInt().coerceIn(0, 255)
            val ng = (res[1] * 255f).roundToInt().coerceIn(0, 255)
            val nb = (res[2] * 255f).roundToInt().coerceIn(0, 255)
            pixels[i] = (na shl 24) or (nr shl 16) or (ng shl 8) or nb
        }
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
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
}

/** Export overlay for multi-layer compositions (text, stickers, shapes, keyed/masked images). */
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
        val hasMotion = edit.layers.any {
            it.keyframes.isNotEmpty() || (it.kind == LayerKind.Text && it.textAnimation != TitleAnimation.None)
        }
        val bucket = if (hasMotion) timelineMs / 33L else {
            var maskBits = 0L
            edit.layersAt(timelineMs).forEachIndexed { idx, _ ->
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

/**
 * Unified GPU shader effect executing Chroma Key, Smoothstep Frame Masks (Rectangle/Circle/Linear/Split/Vignette),
 * Timed Effect Tracks (RGB Split, Soft Glow, Vignette, Film Grain, Scanlines, Warm Pulse), and Wipe Transitions
 * identically in both [LivePreview] and [Render].
 */
class CutviaVideoShaderEffect(
    private val editProvider: () -> Edit?,
    private val timeOffsetMs: Long = 0L,
    private val dynamic: Boolean = false
) : GlEffect {
    private fun needsShader(edit: Edit?): Boolean {
        if (edit == null) return false
        return edit.chromaKey.enabled ||
            edit.mask.isActive ||
            edit.layers.any { it.visible && it.kind == LayerKind.Effect && it.effectKind != VideoEffectKind.None } ||
            edit.clips.any { it.transitionIn?.type == TransitionType.WipeLeft }
    }

    override fun isNoOp(inputWidth: Int, inputHeight: Int): Boolean =
        !dynamic && !needsShader(editProvider())

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram =
        CutviaVideoShaderProgram(useHdr, editProvider, timeOffsetMs)

    companion object {
        internal fun activeEffectAt(edit: Edit, timelineMs: Long): Pair<VideoEffectKind, Float> {
            val layer = edit.layersAt(timelineMs)
                .lastOrNull { it.kind == LayerKind.Effect && it.effectKind != VideoEffectKind.None }
            return if (layer != null) layer.effectKind to layer.effectIntensity else VideoEffectKind.None to 0f
        }

        internal fun maskCode(shape: MaskShape): Int = when (shape) {
            MaskShape.None -> 0
            MaskShape.Rectangle -> 1
            MaskShape.Circle -> 2
            MaskShape.LinearGradient -> 3
            MaskShape.Split -> 4
            MaskShape.Vignette -> 5
        }

        internal fun effectCode(kind: VideoEffectKind): Int = when (kind) {
            VideoEffectKind.None -> 0
            VideoEffectKind.ChromaticSplit -> 1
            VideoEffectKind.SoftGlow -> 2
            VideoEffectKind.Vignette -> 3
            VideoEffectKind.FilmGrain -> 4
            VideoEffectKind.Scanlines -> 5
            VideoEffectKind.WarmPulse -> 6
        }
    }
}

private class CutviaVideoShaderProgram(
    useHdr: Boolean,
    private val editProvider: () -> Edit?,
    private val timeOffsetMs: Long
) : BaseGlShaderProgram(useHdr, 1) {
    private val glProgram: GlProgram
    private var frameW = 1
    private var frameH = 1

    init {
        try {
            glProgram = GlProgram(VERTEX_SHADER, FRAGMENT_SHADER)
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }
        glProgram.setBufferAttribute("aFramePosition", GlUtil.getNormalizedCoordinateBounds(), 4)
    }

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        frameW = inputWidth.coerceAtLeast(1)
        frameH = inputHeight.coerceAtLeast(1)
        return Size(frameW, frameH)
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        try {
            val edit = editProvider()
            val timelineMs = timeOffsetMs + (presentationTimeUs / 1000L).coerceAtLeast(0L)
            val aspect = frameW.toFloat() / frameH.toFloat()
            val ck = edit?.chromaKey ?: ChromaKeySpec()
            val mask = edit?.mask ?: MaskSpec()
            val (fxKind, fxAmt) = edit?.let { CutviaVideoShaderEffect.activeEffectAt(it, timelineMs) }
                ?: (VideoEffectKind.None to 0f)
            val tr = edit?.let { TransitionMath.evaluateTimeline(it, timelineMs) } ?: TransitionState.Neutral

            glProgram.use()
            glProgram.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
            glProgram.setFloatUniform("uAspect", aspect)
            glProgram.setFloatUniform("uTimeSec", timelineMs / 1000f)

            glProgram.setIntUniform("uChromaEnabled", if (ck.enabled) 1 else 0)
            glProgram.setFloatsUniform("uKeyColor", floatArrayOf(ck.keyR, ck.keyG, ck.keyB))
            glProgram.setFloatsUniform("uChromaParams", floatArrayOf(ck.similarity, ck.smoothness, ck.spill))

            glProgram.setIntUniform("uMaskShape", CutviaVideoShaderEffect.maskCode(mask.shape))
            glProgram.setFloatsUniform("uMaskCenter", floatArrayOf(mask.centerX, mask.centerY))
            glProgram.setFloatsUniform("uMaskSize", floatArrayOf(mask.width, mask.height))
            glProgram.setFloatsUniform(
                "uMaskParams",
                floatArrayOf(
                    mask.cornerRadius,
                    mask.feather,
                    Math.toRadians((-mask.rotationDeg).toDouble()).toFloat(),
                    if (mask.inverted) 1f else 0f
                )
            )

            glProgram.setIntUniform("uEffectKind", CutviaVideoShaderEffect.effectCode(fxKind))
            glProgram.setFloatUniform("uEffectIntensity", fxAmt)
            glProgram.setFloatUniform("uWipeFraction", tr.wipeFraction)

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
            uniform float uAspect;
            uniform float uTimeSec;
            uniform int uChromaEnabled;
            uniform vec3 uKeyColor;
            uniform vec3 uChromaParams;
            uniform int uMaskShape;
            uniform vec2 uMaskCenter;
            uniform vec2 uMaskSize;
            uniform vec4 uMaskParams;
            uniform int uEffectKind;
            uniform float uEffectIntensity;
            uniform float uWipeFraction;
            varying vec2 vTexSamplingCoord;

            vec2 toCbCr(vec3 c) {
              return vec2(
                -0.168736 * c.r - 0.331264 * c.g + 0.5 * c.b,
                 0.5 * c.r - 0.418688 * c.g - 0.081312 * c.b
              );
            }

            float maskAlpha(vec2 uv) {
              if (uMaskShape == 0) return 1.0;
              vec2 d = vec2((uv.x - uMaskCenter.x) * max(uAspect, 0.05), (1.0 - uv.y) - uMaskCenter.y);
              float ca = cos(uMaskParams.z);
              float sa = sin(uMaskParams.z);
              vec2 r = vec2(d.x * ca - d.y * sa, d.x * sa + d.y * ca);
              float halfW = max(uMaskSize.x * max(uAspect, 0.05) * 0.5, 0.001);
              float halfH = max(uMaskSize.y * 0.5, 0.001);
              float f = max(uMaskParams.y, 0.0005);
              float inside = 1.0;
              if (uMaskShape == 1) {
                float cr = min(uMaskParams.x, min(halfW, halfH));
                vec2 q = abs(r) - vec2(halfW - cr, halfH - cr);
                float sdf = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - cr;
                inside = 1.0 - smoothstep(-f * 0.5, f * 0.5, sdf);
              } else if (uMaskShape == 2) {
                vec2 n = vec2(r.x / halfW, r.y / halfH);
                float dist = length(n) - 1.0;
                float sf = f / max(min(halfW, halfH), 0.001);
                inside = 1.0 - smoothstep(-sf * 0.5, sf * 0.5, dist);
              } else if (uMaskShape == 3) {
                inside = 1.0 - smoothstep(-f, f, r.y);
              } else if (uMaskShape == 4) {
                inside = 1.0 - smoothstep(halfH - f * 0.5, halfH + f * 0.5, abs(r.y));
              } else if (uMaskShape == 5) {
                vec2 n = vec2(r.x / halfW, r.y / halfH);
                float dist = length(n);
                float inner = clamp(1.0 - f * 2.0, 0.0, 0.95);
                inside = 1.0 - smoothstep(inner, 1.0 + f, dist);
              }
              return uMaskParams.w > 0.5 ? (1.0 - inside) : inside;
            }

            void main() {
              vec2 uv = vTexSamplingCoord;
              vec4 base = texture2D(uTexSampler, uv);
              vec3 rgb = base.rgb;

              if (uEffectKind == 1) {
                float shift = 0.012 * uEffectIntensity;
                float rCh = texture2D(uTexSampler, clamp(uv + vec2(shift, 0.0), 0.0, 1.0)).r;
                float bCh = texture2D(uTexSampler, clamp(uv - vec2(shift, 0.0), 0.0, 1.0)).b;
                rgb = vec3(rCh, rgb.g, bCh);
              } else if (uEffectKind == 2) {
                float o = 0.006 * uEffectIntensity;
                vec3 blur = (
                  texture2D(uTexSampler, clamp(uv + vec2(o, 0.0), 0.0, 1.0)).rgb +
                  texture2D(uTexSampler, clamp(uv - vec2(o, 0.0), 0.0, 1.0)).rgb +
                  texture2D(uTexSampler, clamp(uv + vec2(0.0, o), 0.0, 1.0)).rgb +
                  texture2D(uTexSampler, clamp(uv - vec2(0.0, o), 0.0, 1.0)).rgb
                ) * 0.25;
                vec3 bright = max(blur - vec3(0.45), vec3(0.0));
                rgb = clamp(rgb + bright * (0.9 * uEffectIntensity), 0.0, 1.0);
              } else if (uEffectKind == 3) {
                float dist = length((uv - 0.5) * vec2(1.15, 1.0));
                float vig = 1.0 - smoothstep(0.32, 0.85, dist) * (0.85 * uEffectIntensity);
                rgb *= vig;
              } else if (uEffectKind == 4) {
                float n = fract(sin(dot(uv * 320.0 + uTimeSec * 19.0, vec2(12.9898, 78.233))) * 43758.5453);
                rgb = clamp(rgb + (n - 0.5) * (0.18 * uEffectIntensity), 0.0, 1.0);
              } else if (uEffectKind == 5) {
                float line = 0.5 + 0.5 * sin(uv.y * 420.0 + uTimeSec * 4.0);
                rgb *= mix(1.0, 0.72 + 0.28 * line, uEffectIntensity);
              } else if (uEffectKind == 6) {
                float pulse = 0.5 + 0.5 * sin(uTimeSec * 4.5);
                vec3 warm = vec3(1.12, 1.01, 0.86);
                rgb = clamp(rgb * mix(vec3(1.0), warm, pulse * uEffectIntensity), 0.0, 1.0);
              }

              float alphaMask = 1.0;
              if (uChromaEnabled == 1) {
                float dist = length(toCbCr(rgb) - toCbCr(uKeyColor));
                float lo = uChromaParams.x * 0.55;
                float hi = lo + max(uChromaParams.y, 0.015);
                float a = smoothstep(lo, hi, dist);
                float spillAmt = (1.0 - smoothstep(lo, hi + 0.16, dist)) * uChromaParams.z;
                if (uKeyColor.g >= uKeyColor.r && uKeyColor.g >= uKeyColor.b) {
                  float lim = max(rgb.r, rgb.b);
                  if (rgb.g > lim) rgb.g -= (rgb.g - lim) * spillAmt;
                } else if (uKeyColor.b >= uKeyColor.r && uKeyColor.b >= uKeyColor.g) {
                  float lim = max(rgb.r, rgb.g);
                  if (rgb.b > lim) rgb.b -= (rgb.b - lim) * spillAmt;
                } else {
                  float lim = max(rgb.g, rgb.b);
                  if (rgb.r > lim) rgb.r -= (rgb.r - lim) * spillAmt;
                }
                alphaMask *= a;
              }

              alphaMask *= maskAlpha(uv);

              if (uWipeFraction < 0.999) {
                float wipe = 1.0 - smoothstep(uWipeFraction - 0.02, uWipeFraction + 0.02, uv.x);
                alphaMask *= wipe;
              }

              gl_FragColor = vec4(rgb * alphaMask, base.a);
            }
        """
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

/** Piecewise speed-curve provider for Media3 Transformer export matching [SpeedCurve] preview playback. */
class SpeedCurveProvider(
    curve: SpeedCurve,
    sourceLengthMs: Long,
    fallbackSpeed: Float = 1f
) : SpeedProvider {
    private val segments: List<SpeedSegment> = curve.segments(sourceLengthMs, fallbackSpeed, count = 20)

    override fun getSpeed(timeUs: Long): Float {
        if (segments.isEmpty()) return 1f
        val ms = (timeUs / 1000L).coerceAtLeast(0L)
        val seg = segments.firstOrNull { ms < it.sourceEndMs } ?: segments.last()
        return seg.speed
    }

    override fun getNextSpeedChangeTimeUs(timeUs: Long): Long {
        if (segments.size < 2) return C.TIME_UNSET
        val ms = (timeUs / 1000L).coerceAtLeast(0L)
        for (i in 0 until segments.lastIndex) {
            val boundaryMs = segments[i].sourceEndMs
            if (boundaryMs > ms) return boundaryMs * 1000L
        }
        return C.TIME_UNSET
    }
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
