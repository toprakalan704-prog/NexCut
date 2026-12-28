@file:Suppress("UnsafeOptInUsageError")
package dev.nexcut.studio

import android.content.Context
import androidx.media3.common.*
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.common.util.Clock
import androidx.media3.effect.*
import androidx.media3.transformer.*
import java.io.File
import kotlin.math.roundToInt

private fun gainProcessor(percent: Int): AudioProcessor {
    val scale = percent.coerceIn(0, 100) / 100f
    return ChannelMixingAudioProcessor().apply {
        for (ch in 1..8) {
            val diag = FloatArray(ch * ch) { idx -> if (idx % (ch + 1) == 0) scale else 0f }
            putChannelMixingMatrix(ChannelMixingMatrix(ch, ch, diag))
        }
    }
}

/** The preview uses the same matrix, see LivePreview. */
internal fun colorEffects(matrix: FloatArray?): List<Effect> =
    if (matrix == null) emptyList() else listOf(RgbMatrix { _, _ -> matrix })

fun Edit.composition(context: Context, mode: VideoMode): Composition {
    val hasTransitions = clips.any { it.transitionIn?.type != null && it.transitionIn?.type != TransitionType.None }
    val hasColorKeyframes = keyframes.any {
        it.property == KeyframeProperty.Brightness ||
            it.property == KeyframeProperty.Contrast ||
            it.property == KeyframeProperty.Saturation ||
            it.property == KeyframeProperty.Opacity
    }
    val hasTransformKeyframes = keyframes.any {
        it.property == KeyframeProperty.PositionX ||
            it.property == KeyframeProperty.PositionY ||
            it.property == KeyframeProperty.Scale ||
            it.property == KeyframeProperty.Rotation
    }
    val hasGpuShader = chromaKey.enabled ||
        mask.isActive ||
        layers.any { it.visible && it.kind == LayerKind.Effect && it.effectKind != VideoEffectKind.None } ||
        clips.any { it.transitionIn?.type == TransitionType.WipeLeft }
    val hasVisualLayers = layers.any {
        it.visible && it.kind != LayerKind.Audio && it.kind != LayerKind.Video && it.kind != LayerKind.Effect
    }

    val items = clips.mapIndexed { index, part ->
        val offsetMs = clipStart(index)
        val range = MediaItem.ClippingConfiguration.Builder()
            .setStartPositionMs(part.start).setEndPositionMs(part.end).build()
        val video = MediaItem.Builder().setUri(part.effectiveSource(this)).setClippingConfiguration(range).build()
        val clipAudio = mutableListOf<AudioProcessor>()
        val effects = mutableListOf<Effect>()

        if (part.speedCurve.isActive) {
            val speedPair = Effects.createExperimentalSpeedChangingEffect(
                SpeedCurveProvider(part.speedCurve, part.sourceLength, part.speed)
            )
            clipAudio.add(speedPair.first)
            effects.add(speedPair.second)
        } else if (part.speed != 1f) {
            val speedPair = Effects.createExperimentalSpeedChangingEffect(ConstantSpeedProvider(part.speed))
            clipAudio.add(speedPair.first)
            effects.add(speedPair.second)
        }
        // Lower frame rates drop frames evenly. Higher rates than the source are never offered.
        if (mode.outputFps < mode.sourceFps - 0.5) {
            effects.add(FrameDropEffect.createDefaultFrameDropEffect(mode.outputFps.toFloat()))
        }
        // Before scaling, so the bars around a fitted video stay black.
        if (hasColorKeyframes || hasTransitions) {
            effects.add(KeyframedRgbMatrix({ this }, offsetMs))
        } else {
            effects.addAll(colorEffects(ColorMath.matrix(this).takeUnless { ColorMath.isNeutral(this) }))
        }
        if (hasGpuShader) {
            effects.add(CutviaVideoShaderEffect({ this }, offsetMs))
        }
        if (blendMode != BlendMode.Normal) {
            effects.add(BlendModeEffect({ this }))
        }
        if (hasTransformKeyframes || hasTransitions) {
            effects.add(KeyframedMatrixTransformation({ this }, offsetMs))
        }
        effects.add(
            Presentation.createForWidthAndHeight(
                mode.width,
                mode.height,
                if (canvas.ratio != null && fillCanvas) Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP
                else Presentation.LAYOUT_SCALE_TO_FIT
            )
        )
        // Drawn after scaling so text, stickers, and overlays are sharp at the export size and match preview layout.
        val overlays = mutableListOf<TextureOverlay>()
        if (title.isNotBlank()) {
            overlays.add(TitleOverlay(TitleArt(context), this, mode.width, mode.height, offsetMs))
        }
        if (hasVisualLayers) {
            overlays.add(LayerOverlay(LayerArt(context), this, mode.width, mode.height, offsetMs))
        }
        if (overlays.isNotEmpty()) {
            effects.add(OverlayEffect(overlays))
        }
        if (videoGain != 100) {
            clipAudio.add(gainProcessor(videoGain))
        }
        EditedMediaItem.Builder(video).setEffects(Effects(clipAudio, effects)).build()
    }

    val tracks = mutableListOf(EditedMediaItemSequence.Builder(items).build())
    audio?.let { musicUri ->
        val effectiveMusicGain = if (duckMusic && videoGain > 20) (audioGain * 0.55f).roundToInt() else audioGain
        val musicAudio = if (effectiveMusicGain == 100) emptyList() else listOf(gainProcessor(effectiveMusicGain))
        val music = EditedMediaItem.Builder(MediaItem.fromUri(musicUri))
            .setRemoveVideo(true)
            .setEffects(Effects(musicAudio, emptyList()))
            .build()
        tracks.add(EditedMediaItemSequence.Builder(music).setIsLooping(true).build())
    }

    // Extra audio layers on the multi-layer timeline.
    layers.filter { it.visible && !it.muted && it.kind == LayerKind.Audio && it.sourceUri != null }.forEach { layer ->
        val uri = layer.sourceUri ?: return@forEach
        val layerAudio = mutableListOf<AudioProcessor>()
        if (layer.speed != 1f) {
            val speedPair = Effects.createExperimentalSpeedChangingEffect(ConstantSpeedProvider(layer.speed))
            layerAudio.add(speedPair.first)
        }
        val volTrack = layer.keyframes.firstOrNull { it.property == KeyframeProperty.Volume }
        if (layer.fadeInMs > 0 || layer.fadeOutMs > 0 || volTrack != null || layer.volume != 1f) {
            val baseVol = layer.volume
            val track = KeyframeTrack(
                KeyframeProperty.Volume,
                listOf(
                    Keyframe(0L, baseVol),
                    Keyframe(layer.lengthMs.coerceAtLeast(1L), baseVol)
                )
            )
            val envTrack = volTrack ?: track
            layerAudio.add(
                ShapeAudioProcessor(
                    lengthMs = layer.lengthMs,
                    fadeMs = 0,
                    autoLevel = false,
                    volumeTrack = envTrack,
                    fadeInMs = layer.fadeInMs,
                    fadeOutMs = layer.fadeOutMs
                )
            )
        }
        val item = EditedMediaItem.Builder(
            MediaItem.Builder().setUri(uri)
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(0L)
                        .setEndPositionMs(layer.lengthMs)
                        .build()
                ).build()
        )
            .setRemoveVideo(true)
            .setEffects(Effects(layerAudio, emptyList()))
            .build()
        val sequence = EditedMediaItemSequence.Builder(emptyList())
        if (layer.startMs > 0L) {
            sequence.experimentalSetForceAudioTrack(true)
            sequence.addGap(layer.startMs * 1000L)
        }
        sequence.addItem(item)
        tracks.add(sequence.build())
    }

    val masterVolumeTrack = keyframes.firstOrNull { it.property == KeyframeProperty.Volume }
    val mix = if (effectiveFadeInMs > 0 || effectiveFadeOutMs > 0 || autoLevel || masterVolumeTrack != null) {
        listOf<AudioProcessor>(
            ShapeAudioProcessor(
                lengthMs = effectiveLength,
                fadeMs = 0,
                autoLevel = autoLevel,
                volumeTrack = masterVolumeTrack,
                fadeInMs = effectiveFadeInMs,
                fadeOutMs = effectiveFadeOutMs
            )
        )
    } else emptyList()

    return Composition.Builder(tracks)
        .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
        .setEffects(Effects(mix, emptyList()))
        .build()
}

class Render(private val context: Context, val output: File, private val mode: VideoMode, done: (String?) -> Unit) {
    private val decoderFactory = DefaultDecoderFactory.Builder(context)
        .setEnableDecoderFallback(true)
        .setMediaCodecSelector(CodecFallback.selector)
        .build()

    private val transformer = Transformer.Builder(context)
        .setAssetLoaderFactory(DefaultAssetLoaderFactory(context, decoderFactory, Clock.DEFAULT, null))
        .setEncoderFactory(
            DefaultEncoderFactory.Builder(context)
                .setEnableFallback(false)
                .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(mode.bitrate).build())
                .build()
        )
        .setVideoMimeType(mode.mime)
        .setAudioMimeType(MimeTypes.AUDIO_AAC)
        .addListener(object : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) = done(null)
            override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                output.delete()
                done(exportException.errorCodeName)
            }
        }).build()

    fun start(edit: Edit) = transformer.start(edit.composition(context, mode), output.absolutePath)
    fun progress(): Int? {
        val p = ProgressHolder()
        return if (transformer.getProgress(p) == Transformer.PROGRESS_STATE_AVAILABLE) p.progress else null
    }
    fun cancel() {
        transformer.cancel()
        output.delete()
    }
}
