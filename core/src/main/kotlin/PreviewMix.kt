package dev.nexcut.studio

import kotlin.math.abs

// The video player exposes positions relative to the clipped window.
data class PreviewMix(
    val uri: String, val start: Long, val end: Long?,
    val music: String?, val originalVolume: Float, val musicVolume: Float, val title: String,
    /** Clips after the first one; the preview plays them back to back as one timeline. */
    val extra: List<Clip> = emptyList()
) {
    fun correction(position: Long, audioPosition: Long, duration: Long, force: Boolean): Long? {
        if (music == null || duration <= 0) return null
        val target = position.coerceAtLeast(0) % duration
        val delta = abs(target - audioPosition.coerceAtLeast(0) % duration)
        return if (force || minOf(delta, duration - delta) > 100) target else null
    }
}

fun Edit.previewMix(rendered: String?): PreviewMix =
    if (rendered != null) PreviewMix(rendered, 0, null, null, 1f, 0f, "")
    else PreviewMix(source, start, end, audio, videoGain / 100f, audioGain / 100f, title, extraClips)
