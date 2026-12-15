package dev.nexcut.studio

data class Edit(
    val source: String, val duration: Long, val start: Long = 0,
    val end: Long = duration, val title: String = "", val audio: String? = null,
    val videoGain: Int = 100, val audioGain: Int = 35, val projectName: String = ""
) {
    init {
        require(source.startsWith("content://") && audio?.startsWith("content://") != false)
        require(start >= 0 && end > start && end <= duration)
        require(projectName.length <= 80 && projectName.none { it.isISOControl() })
        require(title.length <= 120)
        require(videoGain in 0..100 && audioGain in 0..100)
    }
    val length get() = end - start
    fun permitsOutput(uri: String) =
        uri.startsWith("content://") && uri.length > 10 && uri != source && uri != audio

    fun encode() = buildList {
        val customLevels = projectName.isNotEmpty() || videoGain != 100 || audioGain != 35
        add(if (projectName.isNotEmpty()) "3" else if (customLevels) "2" else "1")
        addAll(listOf(source, duration.toString(), start.toString(), end.toString(), title, audio.orEmpty()))
        if (customLevels) addAll(listOf(videoGain.toString(), audioGain.toString()))
        if (projectName.isNotEmpty()) add(projectName)
    }.joinToString("\n") { it.replace("%","%25").replace("\n","%0A") }

    companion object {
        fun decode(raw: String): Edit {
            val p = raw.split('\n').map { it.replace("%0A","\n").replace("%25","%") }
            require((p.size == 7 && p[0] == "1") || (p.size == 9 && p[0] == "2") || (p.size == 10 && p[0] == "3"))
            val vGain = if (p.size >= 9) p[7].toInt() else 100
            val aGain = if (p.size >= 9) p[8].toInt() else 35
            return Edit(p[1],p[2].toLong(),p[3].toLong(),p[4].toLong(),p[5],p[6].ifEmpty { null },vGain,aGain,p.getOrElse(9) { "" })
        }
    }
}
