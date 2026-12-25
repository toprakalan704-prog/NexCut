package dev.nexcut.studio

// Timeline positions run over all clips back to back; source positions are inside the video file.

/** Timeline position where clip [index] begins. */
fun Edit.clipStart(index: Int): Long {
    require(index in clips.indices)
    return clips.take(index).sumOf { it.length }
}

/** The clip under a timeline position. A cut belongs to the clip that starts there; the end belongs to the last clip. */
fun Edit.clipAt(position: Long): Int {
    var begin = 0L
    clips.forEachIndexed { i, clip ->
        if (position < begin + clip.length) return i
        begin += clip.length
    }
    return clips.lastIndex
}

/** The source time shown at a timeline position (clamped to the timeline). */
fun Edit.sourceTime(position: Long): Long {
    val at = position.coerceIn(0, length)
    val index = clipAt(at)
    val clip = clips[index]
    return (clip.start + at - clipStart(index)).coerceAtMost(clip.end)
}

/** Timeline positions of the cuts between clips. */
val Edit.cuts: List<Long> get() = clips.dropLast(1).runningFold(0L) { at, c -> at + c.length }.drop(1)

/**
 * Splits clip [index] at the timeline [position] into two clips that together show exactly the same frames.
 * Title, audio, levels and effects belong to the whole edit, so they carry over unchanged.
 * Returns null when the playhead is outside the clip, within [MIN_CLIP_MS] of either edge,
 * or the edit already has [MAX_CLIPS] clips.
 */
fun Edit.split(index: Int, position: Long): Edit? {
    if (index !in clips.indices || clips.size >= MAX_CLIPS) return null
    val clip = clips[index]
    val offset = position - clipStart(index)
    if (offset < MIN_CLIP_MS || clip.length - offset < MIN_CLIP_MS) return null
    val cut = clip.start + offset
    return withClips(clips.take(index) + Clip(clip.start, cut) + Clip(cut, clip.end) + clips.drop(index + 1))
}

/** Changes the in and out points of clip [index]; returns null when they are not valid for the source. */
fun Edit.trimClip(index: Int, start: Long, end: Long): Edit? {
    if (index !in clips.indices || start < 0 || end <= start || end > duration) return null
    return withClips(clips.mapIndexed { i, c -> if (i == index) Clip(start, end) else c })
}

fun Edit.withClips(list: List<Clip>): Edit {
    require(list.isNotEmpty())
    return copy(start = list[0].start, end = list[0].end, extraClips = list.drop(1))
}

/** Removes clip [index] from the timeline. Returns null for the last remaining clip. Other clips keep their frames. */
fun Edit.removeClip(index: Int): Edit? {
    if (index !in clips.indices || clips.size < 2) return null
    return withClips(clips.filterIndexed { i, _ -> i != index })
}

/** Moves clip [index] by [step] places (-1 = earlier, 1 = later). Returns null when it is already at that end. */
fun Edit.moveClip(index: Int, step: Int): Edit? {
    val to = index + step
    if (step == 0 || index !in clips.indices || to !in clips.indices) return null
    return withClips(clips.toMutableList().apply { add(to, removeAt(index)) })
}

/** Adds a copy of clip [index] right after it. Returns null at [MAX_CLIPS]. */
fun Edit.duplicateClip(index: Int): Edit? {
    if (index !in clips.indices || clips.size >= MAX_CLIPS) return null
    return withClips(clips.toMutableList().apply { add(index + 1, get(index)) })
}

/**
 * Points the edit at another copy of its video, for a file that was moved or a project restored from the cloud.
 * Returns null when the new video is too short for the clips already cut.
 */
fun Edit.relink(uri: String, newDuration: Long): Edit? =
    if (uri == audio || newDuration <= 0 || clips.any { it.end > newDuration }) null
    else copy(source = uri, duration = newDuration)
