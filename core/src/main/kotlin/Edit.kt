package dev.nexcut.studio

data class Edit(
    val source: String, val duration: Long, val start: Long = 0,
    val end: Long = duration, val title: String = "", val audio: String? = null
) {
    init {
        require(source.startsWith("content://") && audio?.startsWith("content://") != false)
        require(start >= 0 && end > start && end <= duration)
        require(title.length <= 120)
    }
    val length get() = end - start
    fun permitsOutput(uri: String) =
        uri.startsWith("content://") && uri.length > 10 && uri != source && uri != audio

    fun encode() = buildList {
        add("1")
        addAll(listOf(source, duration.toString(), start.toString(), end.toString(), title, audio.orEmpty()))
    }.joinToString("\n") { it.replace("%","%25").replace("\n","%0A") }

    companion object {
        fun decode(raw: String): Edit {
            val p = raw.split('\n').map { it.replace("%0A","\n").replace("%25","%") }
            require(p.size == 7 && p[0] == "1")
            return Edit(p[1],p[2].toLong(),p[3].toLong(),p[4].toLong(),p[5],p[6].ifEmpty { null })
        }
    }
}
