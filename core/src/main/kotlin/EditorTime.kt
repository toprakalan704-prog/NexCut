package dev.nexcut.studio

fun clockTime(ms: Long): String {
    val seconds = ms.coerceAtLeast(0) / 1000
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}

fun timelinePosition(x: Float, width: Float, duration: Long): Long =
    if (width <= 0f || duration <= 0) 0L
    else ((x / width).coerceIn(0f, 1f).toDouble() * duration).toLong().coerceAtMost(duration - 1)

/**
 * Undo and redo. Any new edit clears the redo stack; opening another video clears both.
 * Holds at most [LIMIT] steps each way.
 */
class EditHistory {
    private val entries = ArrayDeque<Edit>()
    private val future = ArrayDeque<Edit>()
    val available get() = entries.isNotEmpty()
    val canRedo get() = future.isNotEmpty()
    fun push(before: Edit, after: Edit) {
        if (before.source != after.source) clear()
        else if (before != after) {
            if (entries.size >= LIMIT) entries.removeFirst()
            entries.addLast(before)
            future.clear()
        }
    }
    /** Returns the previous state. Passing the [current] state makes it available to [redo]. */
    fun undo(current: Edit? = null): Edit? {
        val previous = entries.removeLastOrNull() ?: return null
        if (current != null) {
            if (future.size >= LIMIT) future.removeFirst()
            future.addLast(current)
        }
        return previous
    }
    /** Returns the state undone last, and makes [current] available to [undo] again. */
    fun redo(current: Edit): Edit? {
        val next = future.removeLastOrNull() ?: return null
        if (entries.size >= LIMIT) entries.removeFirst()
        entries.addLast(current)
        return next
    }
    fun clear() { entries.clear(); future.clear() }
    companion object { const val LIMIT = 40 }
}
