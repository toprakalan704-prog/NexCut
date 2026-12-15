@file:Suppress("UnsafeOptInUsageError")
package dev.nexcut.studio

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import java.io.File

internal class LivePreview(context: Context, private val report: (String?) -> Unit) {
    val video = ExoPlayer.Builder(context).build()
    private val song = ExoPlayer.Builder(context).build().apply {
        repeatMode = Player.REPEAT_MODE_ONE
        trackSelectionParameters = trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true).build()
    }
    private var current: PreviewMix? = null

    init {
        video.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) = sync(true)
            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo, reason: Int) = sync(true)
            override fun onPlayerError(error: PlaybackException) {
                song.pause()
                report("Can't play this video. Check access or choose it again.")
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
        val next = edit?.previewMix(rendered?.toURI()?.toString())
        val old = current
        if (old == next) return
        current = next
        if (next == null) {
            pause()
            video.clearMediaItems()
            song.clearMediaItems()
            report(null)
            return
        }
        val changedVideo = old?.uri != next.uri || old.start != next.start || old.end != next.end
        val changedMusic = old?.music != next.music
        if (changedMusic || old?.uri != next.uri) report(null)
        if (changedMusic) {
            song.pause()
            song.clearMediaItems()
            next.music?.let {
                song.setMediaItem(MediaItem.fromUri(it))
                song.prepare()
            }
        }
        video.volume = next.originalVolume
        song.volume = next.musicVolume
        if (changedVideo) {
            pause()
            val item = MediaItem.Builder().setUri(next.uri)
            val end = next.end
            if (end != null) item.setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(next.start).setEndPositionMs(end).build())
            video.setMediaItem(item.build())
            video.prepare()
        }
        if (changedVideo || changedMusic) sync(true)
    }

    fun sync(force: Boolean) {
        val mix = current ?: return
        if (mix.music == null || song.playerError != null) return
        if (!video.isPlaying) {
            song.pause()
            return
        }
        if (song.playbackParameters != video.playbackParameters)
            song.playbackParameters = video.playbackParameters
        if (!force && song.playbackState == Player.STATE_BUFFERING) return
        mix.correction(video.currentPosition, song.currentPosition, song.duration, force)
            ?.let { song.seekTo(it) }
        if (!song.playWhenReady) song.play()
    }

    fun pause() { video.pause(); song.pause() }
    fun release() {
        current = null
        song.release()
        video.release()
    }
}
