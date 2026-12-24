@file:Suppress("UnsafeOptInUsageError")
package dev.nexcut.studio

import android.content.Context
import android.os.SystemClock
import android.view.Choreographer
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.source.ConcatenatingMediaSource2
import java.io.File

internal class LivePreview(private val context: Context, private val report: (String?) -> Unit) {
    private val mediaAttributes = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build()
    // Only the video player handles audio focus; the music player follows it.
    val video = ExoPlayer.Builder(context).build().apply {
        setAudioAttributes(mediaAttributes, true)
        // The player decides when it first opens a video whether effects are possible. Asking for them up front
        // means a look or canvas can change at any time without reopening the video.
        setVideoEffects(emptyList())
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
    var scrubbing = false
        private set
    private var lastRealignAt = 0L
    private var lastRecovery = -5001L
    private val scrubSeeks = LatestSeek()
    private val choreographer = Choreographer.getInstance()
    private val scrubFrame = Choreographer.FrameCallback {
        scrubSeeks.take()?.let { video.seekTo(it) }
    }

    init {
        video.addListener(object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) = sync(true)
            override fun onIsPlayingChanged(isPlaying: Boolean) = sync(true)
            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo, reason: Int) {
                // Scrub seeks are followed by the throttled tick instead of one music seek per event.
                if (!scrubbing) sync(true)
            }
            // The drawing area keeps one size (see FixedSurface), so this only comes when it is made anew,
            // for example after returning to the app. A paused video has to draw its frame again then.
            override fun onSurfaceSizeChanged(width: Int, height: Int) {
                if (width > 0 && height > 0 && video.playbackState == Player.STATE_READY && !video.playWhenReady && !scrubbing) redraw()
            }
            override fun onPlayerError(error: PlaybackException) {
                song.pause()
                // Drawing can fail without anything being wrong with the file. Start the player again by itself,
                // but not over and over.
                val drawing = error.errorCode in PlaybackException.ERROR_CODE_VIDEO_FRAME_PROCESSOR_INIT_FAILED..PlaybackException.ERROR_CODE_VIDEO_FRAME_PROCESSING_FAILED
                val now = SystemClock.uptimeMillis()
                if (drawing && now - lastRecovery > 5000) {
                    lastRecovery = now
                    video.prepare()
                } else report(if (drawing) "The preview stopped. Tap Play to start it again."
                    else "Can't play this video. Check access or choose it again.")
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
        val live = edit?.previewMix(null)
        val next = edit?.previewMix(rendered?.toURI()?.toString())
        applyLook(edit.takeIf { rendered == null })
        // Opening the same project again is also a way out of an error.
        if (video.playerError != null && next != null) recover()
        val old = current
        if (old == next && music == live?.music && musicVolume == (live?.musicVolume ?: 0f)) return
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
        song.volume = if (this.rendered && !scrubbing) 0f else musicVolume
        if (changedVideo) {
            pause()
            // Same video with new cuts (split, trim, undo, redo): stay at the playhead.
            val keep = if (old?.uri == next.uri) video.currentPosition.coerceAtLeast(0) else 0L
            val item = MediaItem.Builder().setUri(next.uri)
            val end = next.end
            if (end != null) item.setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(next.start).setEndPositionMs(end).build())
            if (next.extra.isEmpty() || end == null) video.setMediaItem(item.build(), keep.coerceAtMost(
                ((end ?: Long.MAX_VALUE) - next.start - 1).coerceAtLeast(0)))
            else {
                // One window for all clips, so positions, seeking and music sync use timeline time.
                val clips = listOf(Clip(next.start, end)) + next.extra
                val source = ConcatenatingMediaSource2.Builder().useDefaultMediaSourceFactory(context)
                clips.forEach { clip ->
                    source.add(MediaItem.Builder().setUri(next.uri).setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(clip.start).setEndPositionMs(clip.end).build()).build(), clip.length)
                }
                video.setMediaSource(source.build(), keep.coerceAtMost(clips.sumOf { it.length } - 1))
            }
            video.prepare()
        }
        if (changedVideo || changedMusic) sync(true)
    }

    private var look: List<Any?> = emptyList()

    /** The same color and canvas effects as the export, so the preview shows the picture that will be saved. */
    private fun applyLook(edit: Edit?) {
        val color = edit?.takeUnless { ColorMath.isNeutral(it) }?.let(ColorMath::matrix)
        val ratio = edit?.canvas?.ratio
        val next = if (color == null && ratio == null) emptyList() else listOf(color?.toList(), ratio, ratio != null && edit.fillCanvas)
        if (next == look) return
        look = next
        video.setVideoEffects(colorEffects(color) + canvasEffects(ratio, edit?.fillCanvas == true))
        // Playing video picks the change up with its next frame. A paused one needs its frame drawn again.
        if (video.mediaItemCount > 0 && !video.playWhenReady) redraw()
    }

    private fun recover() {
        report(null)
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

    private fun songHasMusic() = song.mediaItemCount > 0

    /** Called periodically by the editor: follows playback drift and the finger while scrubbing. */
    fun tick() = sync(false)

    fun sync(force: Boolean) {
        current ?: return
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
        if (action != MusicAction.PAUSE) {
            if (song.playbackParameters != video.playbackParameters)
                song.playbackParameters = video.playbackParameters
            song.volume = musicVolume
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
        sync(true)
    }

    fun release() {
        choreographer.removeFrameCallback(scrubFrame)
        current = null
        song.release()
        video.release()
    }
}
