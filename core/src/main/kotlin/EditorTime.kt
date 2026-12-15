package dev.nexcut.studio

fun clockTime(ms: Long): String {
    val seconds = ms.coerceAtLeast(0) / 1000
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}

fun timelinePosition(x: Float, width: Float, duration: Long): Long =
    if (width <= 0f || duration <= 0) 0L
    else ((x / width).coerceIn(0f, 1f).toDouble() * duration).toLong().coerceAtMost(duration - 1)

class EditHistory {
    private val entries = ArrayDeque<Edit>()
    val available get() = entries.isNotEmpty()
    fun push(before: Edit, after: Edit) {
        if (before.source != after.source) clear()
        else if (before != after) {
            if (entries.size >= 40) entries.removeFirst()
            entries.addLast(before)
        }
    }
    fun undo() = entries.removeLastOrNull()
    fun clear() = entries.clear()
}
