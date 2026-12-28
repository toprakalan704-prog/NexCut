package dev.nexcut.studio

// Timeline positions run over all clips back to back; source positions are inside each clip's video file.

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

/** The source time shown at a timeline position (clamped to the timeline), honoring clip speed and speed curves. */
fun Edit.sourceTime(position: Long): Long {
    val at = position.coerceIn(0, length)
    val index = clipAt(at)
    val clip = clips[index]
    val offset = at - clipStart(index)
    val sourceOffset = clip.speedCurve.sourceOffsetMs(offset, clip.sourceLength, clip.speed)
    return (clip.start + sourceOffset).coerceAtMost(clip.end)
}

/** Timeline positions of the cuts between clips. */
val Edit.cuts: List<Long> get() = clips.dropLast(1).runningFold(0L) { at, c -> at + c.length }.drop(1)

/**
 * Splits clip [index] at the timeline [position] into two clips that together show the same frames.
 * Returns null when the playhead is outside the clip, within [MIN_CLIP_MS] of either edge,
 * or the edit already has [MAX_CLIPS] clips.
 */
fun Edit.split(index: Int, position: Long): Edit? {
    if (index !in clips.indices || clips.size >= MAX_CLIPS) return null
    val clip = clips[index]
    val offset = position - clipStart(index)
    if (offset < MIN_CLIP_MS || clip.length - offset < MIN_CLIP_MS) return null
    val sourceOffset = clip.speedCurve.sourceOffsetMs(offset, clip.sourceLength, clip.speed)
    val cut = (clip.start + sourceOffset).coerceIn(clip.start + 1, clip.end - 1)
    val first = clip.copy(end = cut, speedCurve = SpeedCurve.Normal)
    val second = clip.copy(start = cut, transitionIn = null, speedCurve = SpeedCurve.Normal)
    return withClips(clips.take(index) + first + second + clips.drop(index + 1))
}

/** Changes the in and out points of clip [index]; returns null when they are not valid for its source. */
fun Edit.trimClip(index: Int, start: Long, end: Long): Edit? {
    if (index !in clips.indices) return null
    val limit = clips[index].effectiveSourceDuration(this)
    if (start < 0 || end <= start || end > limit) return null
    return withClips(clips.mapIndexed { i, c -> if (i == index) c.copy(start = start, end = end) else c })
}

fun Edit.withClips(list: List<Clip>): Edit {
    require(list.isNotEmpty())
    val first = list[0]
    val primarySource = first.sourceUri ?: source
    val primaryDuration = if (first.sourceUri != null && first.sourceDurationMs > 0L) first.sourceDurationMs else duration
    val normalizedExtra = list.drop(1).map { c ->
        // Preserve explicit source URI on any clip that originally referenced the previous primary source.
        if (c.sourceUri == null && primarySource != source) {
            c.copy(sourceUri = source, sourceDurationMs = duration)
        } else if (c.sourceUri == primarySource) {
            c.copy(sourceUri = null, sourceDurationMs = 0L)
        } else c
    }
    return copy(
        source = primarySource,
        duration = primaryDuration,
        start = first.start,
        end = first.end,
        speed = first.speed,
        speedCurve = first.speedCurve,
        extraClips = normalizedExtra
    )
}

/** Appends a new local video clip at the end of the main video track (powers the timeline '+' button). */
fun Edit.appendClip(uri: String, durationMs: Long): Edit? {
    if (!uri.startsWith("content://") || durationMs < MIN_CLIP_MS || clips.size >= MAX_CLIPS) return null
    val sameAsPrimary = uri == source
    val appended = Clip(
        start = 0L,
        end = durationMs,
        speed = 1f,
        transitionIn = null,
        sourceUri = if (sameAsPrimary) null else uri,
        sourceDurationMs = if (sameAsPrimary) 0L else durationMs
    )
    return withClips(clips + appended)
}

/** Removes clip [index] from the timeline. Returns null for the last remaining clip. Other clips keep their frames. */
fun Edit.removeClip(index: Int): Edit? {
    if (index !in clips.indices || clips.size < 2) return null
    val next = clips.filterIndexed { i, _ -> i != index }
    return withClips(next.mapIndexed { i, c -> if (i == 0) c.copy(transitionIn = null) else c })
}

/** Moves clip [index] by [step] places (-1 = earlier, 1 = later). Returns null when it is already at that end. */
fun Edit.moveClip(index: Int, step: Int): Edit? {
    val to = index + step
    if (step == 0 || index !in clips.indices || to !in clips.indices) return null
    val reordered = clips.toMutableList().apply { add(to, removeAt(index)) }
    return withClips(reordered.mapIndexed { i, c -> if (i == 0) c.copy(transitionIn = null) else c })
}

/** Adds a copy of clip [index] right after it. Returns null at [MAX_CLIPS]. */
fun Edit.duplicateClip(index: Int): Edit? {
    if (index !in clips.indices || clips.size >= MAX_CLIPS) return null
    return withClips(clips.toMutableList().apply { add(index + 1, get(index).copy(transitionIn = null)) })
}

/** Sets constant playback [speed] for clip [index] (clears speed curve); returns null when invalid. */
fun Edit.setClipSpeed(index: Int, speed: Float): Edit? {
    if (index !in clips.indices || !speed.isFinite() || speed !in MIN_SPEED..MAX_SPEED) return null
    return withClips(clips.mapIndexed { i, c ->
        if (i == index) c.copy(speed = speed, speedCurve = SpeedCurve.Normal) else c
    })
}

/** Sets a dynamic [curve] on clip [index]; returns null when index is out of bounds. */
fun Edit.setClipSpeedCurve(index: Int, curve: SpeedCurve): Edit? {
    if (index !in clips.indices) return null
    return withClips(clips.mapIndexed { i, c ->
        if (i == index) c.copy(speed = 1f, speedCurve = curve) else c
    })
}

/** Sets incoming cut [transition] on clip [index] (must be > 0, i.e., after a cut). */
fun Edit.setClipTransition(index: Int, transition: Transition?): Edit? {
    if (index <= 0 || index !in clips.indices) return null
    val normalized = transition?.takeIf { it.type != TransitionType.None && it.durationMs > 0L }
    return withClips(clips.mapIndexed { i, c -> if (i == index) c.copy(transitionIn = normalized) else c })
}

/** Adds or replaces a keyframe on the main video track for [property]. */
fun Edit.withKeyframe(property: KeyframeProperty, keyframe: Keyframe): Edit {
    val existing = keyframes.firstOrNull { it.property == property }
    val updated = existing?.withKeyframe(keyframe) ?: KeyframeTrack(property, listOf(keyframe))
    return copy(keyframes = keyframes.filterNot { it.property == property } + updated)
}

/** Removes a keyframe at [timeMs] on the main video track for [property]. */
fun Edit.withoutKeyframe(property: KeyframeProperty, timeMs: Long): Edit {
    val next = keyframes.mapNotNull { track ->
        if (track.property != property) track
        else track.withoutKeyframe(timeMs).takeIf { it.keyframes.isNotEmpty() }
    }
    return copy(keyframes = next)
}

/** Adds [layer] to the multi-layer timeline. Returns null if [MAX_LAYERS] is reached or id already exists. */
fun Edit.addLayer(layer: Layer): Edit? {
    if (layers.size >= MAX_LAYERS || layers.any { it.id == layer.id }) return null
    return copy(layers = layers + layer)
}

/** Updates an existing layer by [id]; returns null if [id] is not found. */
fun Edit.updateLayer(id: String, transform: (Layer) -> Layer): Edit? {
    val idx = layers.indexOfFirst { it.id == id }
    if (idx < 0) return null
    val next = layers.toMutableList()
    next[idx] = transform(next[idx])
    return copy(layers = next)
}

/** Splits layer [id] at timeline [positionMs] into two adjacent layers. */
fun Edit.splitLayer(id: String, positionMs: Long, newId: String): Edit? {
    val idx = layers.indexOfFirst { it.id == id }
    if (idx < 0 || layers.size >= MAX_LAYERS || layers.any { it.id == newId }) return null
    val target = layers[idx]
    if (positionMs - target.startMs < MIN_CLIP_MS || target.endMs - positionMs < MIN_CLIP_MS) return null
    val first = target.copy(endMs = positionMs)
    val second = target.copy(id = newId, startMs = positionMs)
    val next = layers.toMutableList().apply {
        this[idx] = first
        add(idx + 1, second)
    }
    return copy(layers = next)
}

/** Removes layer [id]; returns null if not present. */
fun Edit.removeLayer(id: String): Edit? =
    if (layers.none { it.id == id }) null else copy(layers = layers.filterNot { it.id == id })

/** Trims layer [id] to [[startMs], [endMs]); returns null if invalid or not found. */
fun Edit.trimLayer(id: String, startMs: Long, endMs: Long): Edit? =
    if (startMs < 0 || endMs <= startMs) null
    else updateLayer(id) { it.copy(startMs = startMs, endMs = endMs) }

/** Moves layer [id] to start at [newStartMs] while keeping its duration; returns null if invalid or not found. */
fun Edit.moveLayer(id: String, newStartMs: Long): Edit? =
    if (newStartMs < 0) null
    else updateLayer(id) { it.copy(startMs = newStartMs, endMs = newStartMs + it.lengthMs) }

/** Returns visible layers active at [timelineMs], ordered back-to-front by [Layer.zIndex]. */
fun Edit.layersAt(timelineMs: Long): List<Layer> =
    layers.withIndex()
        .filter { it.value.activeAt(timelineMs) }
        .sortedWith(compareBy({ it.value.zIndex }, { it.index }))
        .map { it.value }

/**
 * Points the edit at another copy of its video, for a file that was moved or a project restored from the cloud.
 * Returns null when the new video is too short for the clips already cut.
 */
fun Edit.relink(uri: String, newDuration: Long): Edit? =
    if (uri == audio || newDuration <= 0 || clips.filter { it.sourceUri == null }.any { it.end > newDuration } || layers.any { it.sourceUri == uri }) null
    else copy(source = uri, duration = newDuration)
