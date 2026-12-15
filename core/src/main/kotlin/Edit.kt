package dev.nexcut.studio

/** Title look. Each preset is rendered the same way in the preview and in the export. */
enum class TitleStyle { Classic, Bold, Glow, Boxed, Minimal }

/** Title entrance animation, applied once at the start of the clip. */
enum class TitleAnimation { None, Fade, Slide, Typewriter, Pop }

/** Fade-in and fade-out length for the exported soundtrack. */
val fadeChoices = listOf(0, 1500, 3000)

/** Title colors offered in the Text panel (ARGB). */
val titleColors = listOf(0xFFFFFFFF, 0xFFB79CFF, 0xFF5AA9FF, 0xFFFF6FB1, 0xFF6EE7A8, 0xFFFFC14D).map { it.toInt() }

data class Edit(
    val source: String, val duration: Long, val start: Long = 0,
    val end: Long = duration, val title: String = "", val audio: String? = null,
    val videoGain: Int = 100, val audioGain: Int = 35, val projectName: String = "",
    val fadeMs: Int = 0, val autoLevel: Boolean = false,
    val titleColor: Int = titleColors[0],
    /** 3 × 3 grid, 0 = top left … 4 = center … 8 = bottom right. */
    val titlePosition: Int = 4,
    val titleStyle: TitleStyle = TitleStyle.Classic,
    val titleAnimation: TitleAnimation = TitleAnimation.None
) {
    init {
        require(source.startsWith("content://") && audio?.startsWith("content://") != false)
        require(start >= 0 && end > start && end <= duration)
        require(projectName.length <= 80 && projectName.none { it.isISOControl() })
        require(title.length <= 120)
        require(videoGain in 0..100 && audioGain in 0..100)
        require(fadeMs in fadeChoices && titlePosition in 0..8 && titleColor in titleColors)
    }
    val length get() = end - start

    private val usesV4 get() = fadeMs != 0 || autoLevel || titleColor != titleColors[0] || titlePosition != 4 ||
        titleStyle != TitleStyle.Classic || titleAnimation != TitleAnimation.None

    fun permitsOutput(uri: String) =
        uri.startsWith("content://") && uri.length > 10 && uri != source && uri != audio

    /** Older formats are kept whenever the new fields are unused, so earlier builds can still open the draft. */
    fun encode() = buildList {
        val customLevels = projectName.isNotEmpty() || videoGain != 100 || audioGain != 35
        add(if (usesV4) "4" else if (projectName.isNotEmpty()) "3" else if (customLevels) "2" else "1")
        addAll(listOf(source, duration.toString(), start.toString(), end.toString(), title, audio.orEmpty()))
        if (customLevels || usesV4) addAll(listOf(videoGain.toString(), audioGain.toString()))
        if (projectName.isNotEmpty() || usesV4) add(projectName)
        if (usesV4) addAll(listOf(fadeMs.toString(), if (autoLevel) "1" else "0", titleColor.toString(),
            titlePosition.toString(), titleStyle.name, titleAnimation.name))
    }.joinToString("\n") { it.replace("%","%25").replace("\n","%0A") }

    companion object {
        fun decode(raw: String): Edit {
            val p = raw.split('\n').map { it.replace("%0A","\n").replace("%25","%") }
            require((p.size == 7 && p[0] == "1") || (p.size == 9 && p[0] == "2") ||
                (p.size == 10 && p[0] == "3") || (p.size == 16 && p[0] == "4"))
            val vGain = if (p.size >= 9) p[7].toInt() else 100
            val aGain = if (p.size >= 9) p[8].toInt() else 35
            val base = Edit(p[1],p[2].toLong(),p[3].toLong(),p[4].toLong(),p[5],p[6].ifEmpty { null },vGain,aGain,p.getOrElse(9) { "" })
            if (p[0] != "4") return base
            require(p[11] == "0" || p[11] == "1")
            return base.copy(fadeMs = p[10].toInt(), autoLevel = p[11] == "1", titleColor = p[12].toInt(),
                titlePosition = p[13].toInt(), titleStyle = TitleStyle.valueOf(p[14]),
                titleAnimation = TitleAnimation.valueOf(p[15]))
        }
    }
}
