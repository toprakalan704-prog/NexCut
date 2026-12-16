@file:Suppress("UnsafeOptInUsageError")
package dev.nexcut.studio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.createBitmap
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.effect.BitmapOverlay
import androidx.media3.common.OverlaySettings
import androidx.media3.effect.StaticOverlaySettings
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Draws a title exactly as it appears in the export. Used by the preview too. */
class TitleArt(context: Context) {
    private val heading: Typeface = ResourcesCompat.getFont(context, R.font.spacegrotesk) ?: Typeface.DEFAULT_BOLD
    private val body: Typeface = ResourcesCompat.getFont(context, R.font.inter) ?: Typeface.DEFAULT

    /** Renders [text] (first [chars] characters) for a frame of [frameWidth] × [frameHeight] pixels. */
    fun render(edit: Edit, frameWidth: Int, frameHeight: Int, chars: Int = edit.title.length): Bitmap {
        val text = edit.title.take(chars).ifEmpty { " " }
        val style = edit.titleStyle
        val size = frameHeight * when (style) {
            TitleStyle.Bold -> 0.10f
            TitleStyle.Minimal -> 0.055f
            else -> 0.075f
        }
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            typeface = Typeface.create(if (style == TitleStyle.Minimal) body else heading,
                if (style == TitleStyle.Minimal) Typeface.NORMAL else Typeface.BOLD)
            color = if (style == TitleStyle.Boxed) contrastOn(edit.titleColor) else edit.titleColor
        }
        val align = when (edit.titlePosition % 3) {
            0 -> Layout.Alignment.ALIGN_NORMAL
            2 -> Layout.Alignment.ALIGN_OPPOSITE
            else -> Layout.Alignment.ALIGN_CENTER
        }
        val maxWidth = (frameWidth * 0.84f).toInt().coerceAtLeast(1)
        // Lay out the full title so the box doesn't resize while a typewriter animation runs.
        val full = StaticLayout.Builder.obtain(edit.title.ifEmpty { " " }, 0, edit.title.length.coerceAtLeast(1), paint, maxWidth)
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
            TitleStyle.Classic -> canvas.drawRoundRect(box, size * .25f, size * .25f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(115, 0, 0, 0) })
            TitleStyle.Boxed -> canvas.drawRoundRect(box, size * .3f, size * .3f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = edit.titleColor })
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
            return floatArrayOf(floatArrayOf(-.88f, 0f, .88f)[col], floatArrayOf(.82f, 0f, -.82f)[row],
                floatArrayOf(-1f, 0f, 1f)[col], floatArrayOf(1f, 0f, -1f)[row])
        }
    }
}

/** Export overlay. Re-renders only when the number of visible characters changes. */
/** [offsetMs] is where this clip starts on the timeline, so the title animation runs on timeline time. */
class TitleOverlay(private val art: TitleArt, private val edit: Edit, private val width: Int, private val height: Int,
                   private val offsetMs: Long = 0) : BitmapOverlay() {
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

/** Applies [SoundShaper] (fade in/out, Auto Level) to the final mix. Accepts 16-bit and float PCM. */
class ShapeAudioProcessor(private val lengthMs: Long, private val fadeMs: Int, private val autoLevel: Boolean) : BaseAudioProcessor() {
    private var shaper: SoundShaper? = null
    private var scratch = FloatArray(0)

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (fadeMs == 0 && !autoLevel) return AudioProcessor.AudioFormat.NOT_SET
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT && inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT)
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        return inputAudioFormat
    }

    override fun onFlush() {
        val format = inputAudioFormat
        shaper = SoundShaper(format.sampleRate, format.channelCount,
            lengthMs * format.sampleRate / 1000, fadeMs, autoLevel)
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
        (shaper ?: SoundShaper(format.sampleRate, format.channelCount, lengthMs * format.sampleRate / 1000, fadeMs, autoLevel)
            .also { shaper = it }).process(scratch, frames)
        val out = replaceOutputBuffer(count * bytes)
        for (i in 0 until count) {
            if (float) out.putFloat(scratch[i])
            else out.putShort((scratch[i] * 32767f).roundToInt().coerceIn(-32768, 32767).toShort())
        }
        out.flip()
    }
}
