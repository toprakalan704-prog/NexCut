package dev.nexcut.studio

/** What the music player should do to follow the video preview. */
enum class MusicAction { NONE, PAUSE, REALIGN, PLAY }

/**
 * Decides how the separate music player follows the video preview.
 * Positions are relative to the trimmed window, as exposed by the clipped video player.
 */
object PreviewSync {
    const val DRIFT_TOLERANCE_MS = 100L
    const val SCRUB_REALIGN_INTERVAL_MS = 120L

    /** Music position that matches a video position, looping the music track. */
    fun musicTarget(position: Long, musicDuration: Long): Long? =
        if (musicDuration <= 0) null else position.coerceAtLeast(0) % musicDuration

    /** Shortest distance between two music positions on the loop. */
    fun loopDistance(a: Long, b: Long, musicDuration: Long): Long {
        if (musicDuration <= 0) return Long.MAX_VALUE
        val delta = kotlin.math.abs(a.coerceAtLeast(0) % musicDuration - b.coerceAtLeast(0) % musicDuration)
        return minOf(delta, musicDuration - delta)
    }

    /**
     * @param videoPlaying video is rendering and advancing (Player.isPlaying).
     * @param videoWantsPlay video playWhenReady, true from the Play tap even while buffering.
     * @param scrubbing the user is dragging the timeline.
     * @param rendered the monitor shows the rendered file, whose audio already contains the mix.
     * @param force realign even when the drift is small (play, pause, seek, release).
     * @param sinceRealignMs time since the music was last realigned.
     */
    fun decide(
        hasMusic: Boolean, videoPlaying: Boolean, videoWantsPlay: Boolean, scrubbing: Boolean,
        rendered: Boolean, force: Boolean, driftMs: Long, sinceRealignMs: Long
    ): MusicAction {
        if (!hasMusic) return MusicAction.NONE
        if (scrubbing) {
            // Audible scrub: keep music playing and follow the finger, throttled so seeks don't stutter.
            if (force) return MusicAction.REALIGN
            val off = driftMs > DRIFT_TOLERANCE_MS
            return if (off && sinceRealignMs >= SCRUB_REALIGN_INTERVAL_MS) MusicAction.REALIGN else MusicAction.PLAY
        }
        if (rendered && videoPlaying) return MusicAction.PAUSE
        if (videoPlaying || videoWantsPlay) {
            if (force || driftMs > DRIFT_TOLERANCE_MS) return MusicAction.REALIGN
            return MusicAction.PLAY
        }
        return MusicAction.PAUSE
    }
}

/** Keeps only the newest scrub target so at most one video seek is issued per display frame. */
class LatestSeek {
    private var pending: Long? = null
    var scheduled = false
        private set

    /** Stores [position] and returns true when the caller must schedule a frame callback. */
    fun offer(position: Long): Boolean {
        pending = position
        if (scheduled) return false
        scheduled = true
        return true
    }

    /** Returns the newest pending position, or null when nothing is pending. */
    fun take(): Long? {
        scheduled = false
        val value = pending
        pending = null
        return value
    }

    fun clear() {
        pending = null
        scheduled = false
    }
}

/** Lets one frame of a paused preview be drawn at a time. */
class DrawTurns {
    private var busy = false

    /** True when the caller may draw now; false when a frame is still on its way. */
    fun start(): Boolean = !busy.also { busy = true }

    /** The frame is on screen, so the next change may be drawn. */
    fun drawn() { busy = false }
}

/** Places the video in the canvas of the preview the way the export does. */
object PreviewFit {
    /** Shape of a video as it is seen, from its stored size and rotation. Null when the size is unknown. */
    fun aspect(width: Int, height: Int, pixelRatio: Float, rotation: Int): Float? {
        if (width <= 0 || height <= 0 || pixelRatio <= 0) return null
        val stored = width * pixelRatio / height
        return if (rotation % 180 == 0) stored else 1 / stored
    }

    /**
     * Side of the square whose fitted video covers a [width] × [height] canvas ([fill]) or lies inside it.
     * In a square of side s, a video with [aspect] ≥ 1 is s wide and s / aspect high; otherwise s high and s × aspect wide.
     */
    fun square(width: Int, height: Int, aspect: Float, fill: Boolean): Int {
        val byWidth = if (aspect >= 1) width.toFloat() else width / aspect
        val byHeight = if (aspect >= 1) height * aspect else height.toFloat()
        // Rounded up when filling, so no thin line of background shows at an edge.
        return if (fill) kotlin.math.ceil(maxOf(byWidth, byHeight)).toInt() else kotlin.math.round(minOf(byWidth, byHeight)).toInt()
    }
}
