@file:Suppress("UnsafeOptInUsageError")
package dev.nexcut.studio

import android.content.Context
import android.os.SystemClock
import android.view.Choreographer
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.mediacodec.MediaCodecDecoderException
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.ConcatenatingMediaSource2
import java.io.File
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Tracks hardware/platform video decoders that threw a runtime MediaCodec error in this session
 * (for example buggy vendor or emulator decoders) so both [LivePreview] and [Render] seamlessly
 * fall back to the next available decoder without penalizing healthy hardware decoders.
 */
internal object CodecFallback {
    private val failed = CopyOnWriteArraySet<String>()

    fun markFailed(codecName: String?) {
        if (!codecName.isNullOrBlank()) failed.add(codecName)
    }

    val selector = MediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
        val all = MediaCodecSelector.DEFAULT.getDecoderInfos(mimeType, requiresSecureDecoder, requiresTunnelingDecoder)
        if (failed.isEmpty()) all else all.filterNot { it.name in failed }.ifEmpty { all }
    }
}

/**
 * One preview shows one video file, [source]. Opening another file in the same player keeps the color tags of the
 * first one: after a BT.601 full range video, normal phone videos (BT.709 limited) looked washed out.
 * [finished] is for watching the exported file: no effects at all, so its colors and shape are the file's own.
 * [broken] is asked to put a new preview in place of this one after a drawing error; false when it won't.
 */
internal class LivePreview(
    private val context: Context,
    private val source: String?,
    private val finished: Boolean,
    private val report: (String?) -> Unit,
    private val broken: () -> Boolean = { false }
) {
    private val mediaAttributes = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build()
    @Volatile private var color = plainColor
    @Volatile private var activeEdit: Edit? = null
    private var lastClipSpeed = 1f
    private var userPreviewSpeed = 1f
    internal val previewEffects: List<Effect> = if (finished) emptyList() else listOf(
        KeyframedRgbMatrix({ activeEdit }, fallbackMatrix = { color }),
        CutviaVideoShaderEffect({ activeEdit }, dynamic = true),
        KeyframedMatrixTransformation({ activeEdit }),
        BlendModeEffect({ activeEdit }, dynamic = true)
    )

    // Only the video player handles audio focus; the music player follows it.
    private val renderersFactory = DefaultRenderersFactory(context)
        .setEnableDecoderFallback(true)
        .setMediaCodecSelector(CodecFallback.selector)

    val video = ExoPlayer.Builder(context, renderersFactory).build().apply {
        setAudioAttributes(mediaAttributes, true)
        // Fixed effect chain registered once: swapping effects mid-frame can trigger GL errors.
        // LivePreview evaluates keyframes, color looks, blend modes, and cut transitions dynamically per frame.
        if (previewEffects.isNotEmpty()) {
            setVideoEffects(previewEffects)
        }
    }
    private val song = ExoPlayer.Builder(context).build().apply {
        setAudioAttributes(mediaAttributes, false)
        repeatMode = Player.REPEAT_MODE_ONE
        trackSelectionParameters = trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true).build()
    }
    private var current: PreviewMix? = null
    // Music of the edit even when the monitor shows the rendered file (whose audio already has the mix).
    private var music: String? = null
    private var musicVolume = 0f
    private var rendered = false
    private var hasDrawnFrame = false
    var scrubbing = false
        private set
    private var lastRealignAt = 0L
    private val scrubSeeks = LatestSeek()
    private val choreographer = Choreographer.getInstance()
    private val scrubFrame = Choreographer.FrameCallback {
        scrubSeeks.take()?.let { video.seekTo(it) }
    }

    init {
        video.addListener(object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) = sync(true)
            override fun onIsPlayingChanged(isPlaying: Boolean) = sync(true)
            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                // Scrub seeks are followed by the throttled tick instead of one music seek per event.
                if (!scrubbing) sync(true)
            }
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY && !video.playWhenReady && !scrubbing && !hasDrawnFrame) {
                    redraw()
                }
            }
            override fun onRenderedFirstFrame() {
                hasDrawnFrame = true
                frameDrawn()
            }
            // The drawing area keeps one size (see FixedSurface), so this only comes when it is made anew,
            // for example after returning to the app. A paused video has to draw its frame again then.
            override fun onSurfaceSizeChanged(width: Int, height: Int) {
                if (width > 0 && height > 0 && video.playbackState == Player.STATE_READY && !video.playWhenReady && !scrubbing) redraw()
            }
            override fun onPlayerError(error: PlaybackException) {
                song.pause()
                val drawing = error.errorCode == PlaybackException.ERROR_CODE_VIDEO_FRAME_PROCESSOR_INIT_FAILED ||
                    error.errorCode == PlaybackException.ERROR_CODE_VIDEO_FRAME_PROCESSING_FAILED
                val decoderFailed = error.errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED ||
                    error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
                    error.cause is MediaCodecDecoderException
                val missing = error.errorCode == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ||
                    error.errorCode == PlaybackException.ERROR_CODE_IO_NO_PERMISSION
                if (decoderFailed) {
                    val codecName = (error.cause as? MediaCodecDecoderException)?.codecInfo?.name
                    CodecFallback.markFailed(codecName)
                    if (broken()) return
                }
                if (missing) {
                    report("Source video is missing or access expired. Choose it again.")
                } else if (!drawing) {
                    report("Can't play this video. Check access or choose it again.")
                } else if (!broken()) {
                    report("The preview stopped. Close and open the project to start it again.")
                }
            }
        })
        song.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY && !song.playWhenReady) sync(false)
            }
            override fun onPlayerError(error: PlaybackException) {
                report("Can't play this music. Replace it with a readable local audio file.")
            }
        })
    }

    fun bind(edit: Edit?, rendered: File?) {
        // Meant for the preview that is about to take over from this one.
        if (edit != null && (edit.source != source || (rendered != null) != finished)) return
        val live = edit?.previewMix(null)
        val next = edit?.previewMix(rendered?.toURI()?.toString())
        activeEdit = if (rendered == null) edit else null
        applyLook(edit.takeIf { rendered == null })
        // Opening the same project again is also a way out of an error.
        if (video.playerError != null && next != null) recover()
        val old = current
        val clipSpeedChanged = edit?.clips?.any { it.speed != 1f || it.speedCurve.isActive } == true
        if (old == next && music == live?.music && musicVolume == (live?.musicVolume ?: 0f) && !clipSpeedChanged) return
        current = next
        val changedMusic = music != live?.music
        music = live?.music
        musicVolume = live?.musicVolume ?: 0f
        this.rendered = rendered != null
        if (next == null) {
            pause()
            video.clearMediaItems()
            song.clearMediaItems()
            report(null)
            return
        }
        val changedVideo = old?.uri != next.uri || old.start != next.start || old.end != next.end || old.extra != next.extra
        if (changedMusic || old?.uri != next.uri) report(null)
        if (changedMusic) {
            song.pause()
            song.clearMediaItems()
            music?.let {
                song.setMediaItem(MediaItem.fromUri(it))
                song.prepare()
            }
        }
        video.volume = next.originalVolume
        val effectiveMusicVol = if (edit.duckMusic && edit.videoGain > 20) next.musicVolume * 0.55f else next.musicVolume
        song.volume = if (this.rendered && !scrubbing) 0f else effectiveMusicVol
        if (changedVideo) {
            pause()
            hasDrawnFrame = false
            // Same video with new cuts (split, trim, undo, redo): stay at the playhead.
            val keep = if (old?.uri == next.uri) video.currentPosition.coerceAtLeast(0) else 0L
            val item = MediaItem.Builder().setUri(next.uri)
            val end = next.end
            if (end != null) item.setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(next.start).setEndPositionMs(end).build()
            )
            if (next.extra.isEmpty() || end == null) {
                val clipLen = ((end ?: Long.MAX_VALUE) - next.start - 1).coerceAtLeast(0)
                video.setMediaItem(item.build(), keep.coerceAtMost(clipLen))
            } else {
                // One window for all clips, so positions, seeking and music sync use timeline time.
                val clips = edit.clips
                val sourceFactory = ConcatenatingMediaSource2.Builder().useDefaultMediaSourceFactory(context)
                clips.forEach { clip ->
                    sourceFactory.add(
                        MediaItem.Builder().setUri(clip.effectiveSource(edit)).setClippingConfiguration(
                            MediaItem.ClippingConfiguration.Builder()
                                .setStartPositionMs(clip.start).setEndPositionMs(clip.end).build()
                        ).build(),
                        clip.length
                    )
                }
                video.setMediaSource(sourceFactory.build(), keep.coerceAtMost((clips.sumOf { it.length } - 1).coerceAtLeast(0)))
            }
            video.prepare()
        }
        applyClipSpeed()
        if (changedVideo || changedMusic) sync(true)
    }

    /**
     * Width divided by height as the video is seen, or null while unknown. Read from the file's format, because the
     * player never reports a video size when it has effects (Media3 1.8).
     */
    val aspect: Float?
        get() = video.videoFormat?.let {
            PreviewFit.aspect(it.width, it.height, it.pixelWidthHeightRatio, it.rotationDegrees)
        }

    private var wanted = plainColor
    private var lastShaderSig = 0
    private val turns = DrawTurns()
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private val nextTurn = Runnable { frameDrawn() }

    private fun shaderSignature(edit: Edit?): Int {
        if (edit == null) return 0
        var h = edit.blendMode.hashCode()
        h = 31 * h + edit.mask.hashCode()
        h = 31 * h + edit.chromaKey.hashCode()
        h = 31 * h + edit.layers.filter { it.kind == LayerKind.Effect }.hashCode()
        return h
    }

    /** The same colors as the export, so the preview shows the picture that will be saved. */
    private fun applyLook(edit: Edit?) {
        wanted = edit?.takeUnless { ColorMath.isNeutral(it) }?.let(ColorMath::matrix) ?: plainColor
        giveLook()
    }

    /**
     * Playing video shows new colors with its next frame. A paused or ended one has to draw its frame again, one
     * change at a time. Changes that arrive meanwhile are not queued: only the newest is drawn.
     */
    private fun giveLook() {
        val currentSig = shaderSignature(activeEdit)
        val shaderChanged = currentSig != lastShaderSig
        val hasDynamicEffects = activeEdit?.let { it.keyframes.isNotEmpty() || it.clips.any { c -> c.transitionIn != null } } == true
        if (finished || (!hasDynamicEffects && !shaderChanged && wanted.contentEquals(color))) return
        if (video.isPlaying || video.mediaItemCount == 0 || video.playbackState == Player.STATE_IDLE) {
            color = wanted
            lastShaderSig = currentSig
            return
        }
        if (!turns.start()) return
        color = wanted
        lastShaderSig = currentSig
        redraw()
        // The player reports the frame. The time is only a way out in case it never does.
        main.removeCallbacks(nextTurn)
        main.postDelayed(nextTurn, 1500)
    }

    private fun frameDrawn() {
        main.removeCallbacks(nextTurn)
        turns.drawn()
        giveLook()
    }

    private fun recover() {
        report(null)
        turns.drawn()
        video.prepare()
    }

    private var nudged = false

    /** The player ignores a seek to where it already is, so this moves one millisecond away, and back the next time. */
    private fun redraw() {
        val at = video.currentPosition
        val back = nudged || video.duration in 1..at + 1
        nudged = !back
        video.seekTo((if (back) at - 1 else at + 1).coerceAtLeast(0))
    }

    private fun applyClipSpeed() {
        val edit = activeEdit ?: return
        val pos = video.currentPosition.coerceAtLeast(0L)
        val clipIdx = edit.clipAt(pos)
        val clip = edit.clips[clipIdx]
        val localOffset = (pos - edit.clipStart(clipIdx)).coerceAtLeast(0L)
        val normSource = if (clip.sourceLength > 0L) {
            clip.speedCurve.sourceOffsetMs(localOffset, clip.sourceLength, clip.speed).toFloat() / clip.sourceLength
        } else 0f
        val clipSpeed = clip.speedCurve.speedAt(normSource, clip.speed)
        val currentSpeed = video.playbackParameters.speed
        if (lastClipSpeed == 1f && clipSpeed == 1f) {
            userPreviewSpeed = currentSpeed
        } else if (kotlin.math.abs(lastClipSpeed - clipSpeed) > 0.02f) {
            val base = if (lastClipSpeed > 0f) (currentSpeed / lastClipSpeed) else userPreviewSpeed
            userPreviewSpeed = base.coerceIn(0.25f, 4f)
            val nextSpeed = (userPreviewSpeed * clipSpeed).coerceIn(0.25f, 8f)
            video.setPlaybackSpeed(nextSpeed)
            lastClipSpeed = clipSpeed
        }
        // Apply live master audio fade-in / fade-out envelope so fades match export during preview playback.
        val mix = current ?: return
        if (!rendered) {
            val totalLen = edit.effectiveLength.coerceAtLeast(1L)
            var env = 1f
            val fIn = edit.effectiveFadeInMs
            val fOut = edit.effectiveFadeOutMs
            if (fIn > 0 && pos < fIn) env *= (pos.toFloat() / fIn).coerceIn(0f, 1f)
            val rem = (totalLen - pos).coerceAtLeast(0L)
            if (fOut > 0 && rem < fOut) env *= (rem.toFloat() / fOut).coerceIn(0f, 1f)
            val volTrack = edit.keyframes.firstOrNull { it.property == KeyframeProperty.Volume }
            if (volTrack != null) env *= volTrack.evaluate(pos, 1f).coerceIn(0f, 2f)
            video.volume = (mix.originalVolume * env).coerceIn(0f, 1f)
        }
    }

    private fun songHasMusic() = song.mediaItemCount > 0

    /** Called periodically by the editor: follows playback drift and the finger while scrubbing. */
    fun tick() {
        applyClipSpeed()
        sync(false)
    }

    fun sync(force: Boolean) {
        val mix = current ?: return
        if (music == null || song.playerError != null || !songHasMusic()) return
        val videoPosition = video.currentPosition
        val duration = song.duration
        val target = PreviewSync.musicTarget(videoPosition, duration)
        val now = SystemClock.uptimeMillis()
        val drift = if (target == null) 0L else PreviewSync.loopDistance(target, song.currentPosition, duration)
        val action = PreviewSync.decide(
            hasMusic = true, videoPlaying = video.isPlaying, videoWantsPlay = video.playWhenReady,
            scrubbing = scrubbing, rendered = rendered, force = force, driftMs = drift,
            sinceRealignMs = now - lastRealignAt
        )
        val edit = activeEdit
        val effectiveVol = if (edit != null && edit.duckMusic && edit.videoGain > 20) musicVolume * 0.55f else musicVolume
        if (action != MusicAction.PAUSE) {
            if (song.playbackParameters != video.playbackParameters) {
                song.playbackParameters = video.playbackParameters
            }
            song.volume = effectiveVol
        }
        when (action) {
            MusicAction.NONE -> Unit
            MusicAction.PAUSE -> {
                song.pause()
                // Keep paused music lined up so Play starts in sync.
                if (!scrubbing && target != null && (force || drift > PreviewSync.DRIFT_TOLERANCE_MS)) {
                    song.seekTo(target)
                }
                if (rendered) song.volume = 0f
            }
            MusicAction.REALIGN -> {
                if (target != null) {
                    song.seekTo(target)
                    lastRealignAt = now
                }
                if (!song.playWhenReady) song.play()
            }
            MusicAction.PLAY -> if (!song.playWhenReady) song.play()
        }
    }

    fun play() {
        if (video.playerError != null) recover()
        if (video.playbackState == Player.STATE_ENDED) video.seekTo(0)
        video.play()
        sync(true)
    }

    fun pause() {
        video.pause()
        song.pause()
    }

    /** Exact seek for taps, accessibility and the ±5 s buttons; music is lined up once. */
    fun seekTo(position: Long) {
        if (scrubbing) {
            endScrub(position)
            return
        }
        video.seekTo(position)
        applyClipSpeed()
        sync(true)
    }

    fun beginScrub() {
        if (scrubbing) return
        scrubbing = true
        video.setScrubbingModeEnabled(true)
        video.setSeekParameters(SeekParameters.CLOSEST_SYNC)
        sync(true)
    }

    /** Queues the newest drag position; at most one video seek is issued per display frame. */
    fun scrubTo(position: Long) {
        if (!scrubbing) beginScrub()
        if (scrubSeeks.offer(position)) choreographer.postFrameCallback(scrubFrame)
    }

    fun endScrub(position: Long) {
        choreographer.removeFrameCallback(scrubFrame)
        scrubSeeks.clear()
        scrubbing = false
        video.setSeekParameters(SeekParameters.EXACT)
        video.setScrubbingModeEnabled(false)
        video.seekTo(position)
        if (rendered && !video.playWhenReady) song.volume = 0f
        applyClipSpeed()
        sync(true)
    }

    fun release() {
        choreographer.removeFrameCallback(scrubFrame)
        main.removeCallbacks(nextTurn)
        current = null
        activeEdit = null
        song.release()
        video.release()
    }
}

/** Leaves every color as it is. */
private val plainColor = FloatArray(16) { if (it % 5 == 0) 1f else 0f }
