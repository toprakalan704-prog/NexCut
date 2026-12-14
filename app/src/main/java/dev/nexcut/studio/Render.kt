@file:Suppress("UnsafeOptInUsageError")
package dev.nexcut.studio

import android.content.Context
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.graphics.Color
import androidx.media3.common.*
import androidx.media3.effect.*
import androidx.media3.transformer.*
import java.io.File

fun Edit.composition(): Composition {
    val range = MediaItem.ClippingConfiguration.Builder()
        .setStartPositionMs(start).setEndPositionMs(end).build()
    val video = MediaItem.Builder().setUri(source).setClippingConfiguration(range).build()
    val effects = mutableListOf<Effect>()
    if (title.isNotBlank()) {
        val caption = SpannableString(title)
        caption.setSpan(ForegroundColorSpan(Color.WHITE),0,title.length,33)
        effects.add(OverlayEffect(listOf(TextOverlay.createStaticTextOverlay(caption))))
    }
    val clip = EditedMediaItem.Builder(video).setEffects(Effects(emptyList(),effects)).build()
    val tracks = mutableListOf(EditedMediaItemSequence.Builder(clip).build())
    audio?.let {
        val music = EditedMediaItem.Builder(MediaItem.fromUri(it)).setRemoveVideo(true).build()
        tracks.add(EditedMediaItemSequence.Builder(music).setIsLooping(true).build())
    }
    return Composition.Builder(tracks).build()
}

class Render(context: Context, val output: File, done: (String?) -> Unit) {
    private val transformer = Transformer.Builder(context)
        .setVideoMimeType(MimeTypes.VIDEO_H264).setAudioMimeType(MimeTypes.AUDIO_AAC)
        .addListener(object : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) = done(null)
            override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                output.delete()
                done(exportException.errorCodeName)
            }
        }).build()

    fun start(edit: Edit) = transformer.start(edit.composition(),output.absolutePath)
    fun progress(): Int? {
        val p = ProgressHolder()
        return if (transformer.getProgress(p) == Transformer.PROGRESS_STATE_AVAILABLE) p.progress else null
    }
    fun cancel() {
        transformer.cancel()
        output.delete()
    }
}
