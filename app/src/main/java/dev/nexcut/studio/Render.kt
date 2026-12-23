@file:Suppress("UnsafeOptInUsageError")
package dev.nexcut.studio

import android.content.Context
import androidx.media3.common.*
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.effect.*
import androidx.media3.transformer.*
import java.io.File

private fun gainProcessor(percent: Int): AudioProcessor {
    val scale = percent.coerceIn(0, 100) / 100f
    return ChannelMixingAudioProcessor().apply {
        for (ch in 1..8) {
            val diag = FloatArray(ch * ch) { idx -> if (idx % (ch + 1) == 0) scale else 0f }
            putChannelMixingMatrix(ChannelMixingMatrix(ch, ch, diag))
        }
    }
}

/** Used by both the preview player and the export. */
internal fun colorEffects(matrix: FloatArray?): List<Effect> =
    if (matrix == null) emptyList() else listOf(RgbMatrix { _, _ -> matrix })

/** Shapes the preview like the export: crops to fill the canvas, or fits the whole video with black bars. */
internal fun canvasEffects(ratio: Float?, fill: Boolean): List<Effect> =
    if (ratio == null) emptyList() else listOf(Presentation.createForAspectRatio(ratio,
        if (fill) Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP else Presentation.LAYOUT_SCALE_TO_FIT))

fun Edit.composition(context: Context, mode: VideoMode): Composition {
    // One item per clip, played back to back. Every clip gets the same effects; the title keeps timeline time.
    val items = clips.mapIndexed { index, part ->
        val range = MediaItem.ClippingConfiguration.Builder()
            .setStartPositionMs(part.start).setEndPositionMs(part.end).build()
        val video = MediaItem.Builder().setUri(source).setClippingConfiguration(range).build()
        val effects = mutableListOf<Effect>()
        // Lower frame rates drop frames evenly. Higher rates than the source are never offered.
        if (mode.outputFps < mode.sourceFps - 0.5) effects.add(FrameDropEffect.createDefaultFrameDropEffect(mode.outputFps.toFloat()))
        // Before scaling, so the bars around a fitted video stay black.
        effects.addAll(colorEffects(ColorMath.matrix(this).takeUnless { ColorMath.isNeutral(this) }))
        effects.add(Presentation.createForWidthAndHeight(mode.width, mode.height,
            if (canvas.ratio != null && fillCanvas) Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP else Presentation.LAYOUT_SCALE_TO_FIT))
        // Drawn after scaling so text is sharp at the export size and matches the preview layout.
        if (title.isNotBlank()) effects.add(OverlayEffect(listOf(
            TitleOverlay(TitleArt(context), this, mode.width, mode.height, clipStart(index)))))
        val clipAudio = if (videoGain == 100) emptyList() else listOf(gainProcessor(videoGain))
        EditedMediaItem.Builder(video).setEffects(Effects(clipAudio,effects)).build()
    }
    val tracks = mutableListOf(EditedMediaItemSequence.Builder(items).build())
    audio?.let {
        val musicAudio = if (audioGain == 100) emptyList() else listOf(gainProcessor(audioGain))
        val music = EditedMediaItem.Builder(MediaItem.fromUri(it))
            .setRemoveVideo(true)
            .setEffects(Effects(musicAudio, emptyList()))
            .build()
        tracks.add(EditedMediaItemSequence.Builder(music).setIsLooping(true).build())
    }
    val mix = if (fadeMs > 0 || autoLevel) listOf<AudioProcessor>(ShapeAudioProcessor(length, fadeMs, autoLevel)) else emptyList()
    return Composition.Builder(tracks)
        .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
        .setEffects(Effects(mix, emptyList()))
        .build()
}

class Render(private val context: Context, val output: File, private val mode: VideoMode, done: (String?) -> Unit) {
    private val transformer = Transformer.Builder(context)
        .setEncoderFactory(DefaultEncoderFactory.Builder(context)
            .setEnableFallback(false)
            .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(mode.bitrate).build()).build())
        .setVideoMimeType(mode.mime).setAudioMimeType(MimeTypes.AUDIO_AAC)
        .addListener(object : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) = done(null)
            override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                output.delete()
                done(exportException.errorCodeName)
            }
        }).build()

    fun start(edit: Edit) = transformer.start(edit.composition(context, mode),output.absolutePath)
    fun progress(): Int? {
        val p = ProgressHolder()
        return if (transformer.getProgress(p) == Transformer.PROGRESS_STATE_AVAILABLE) p.progress else null
    }
    fun cancel() {
        transformer.cancel()
        output.delete()
    }
}
