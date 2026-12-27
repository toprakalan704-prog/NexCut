package dev.nexcut.studio

import kotlin.math.roundToLong

/** Title look. Each preset is rendered the same way in the preview and in the export. */
enum class TitleStyle { Classic, Bold, Glow, Boxed, Minimal }

/** Title entrance animation, applied once at the start of the clip. */
enum class TitleAnimation { None, Fade, Slide, Typewriter, Pop }

/** Fade-in and fade-out length for the exported soundtrack. */
val fadeChoices = listOf(0, 1500, 3000)

/** Title colors offered in the Text panel (ARGB). */
val titleColors = listOf(0xFFFFFFFF, 0xFFB79CFF, 0xFF5AA9FF, 0xFFFF6FB1, 0xFF6EE7A8, 0xFFFFC14D).map { it.toInt() }

/** Most clips one edit may hold; matches the Windows editor. */
const val MAX_CLIPS = 48

/** Shortest piece a split may leave on either side, in milliseconds. */
const val MIN_CLIP_MS = 100L

/** Allowed playback speed range for clips and layers. */
const val MIN_SPEED = 0.25f
const val MAX_SPEED = 8.0f

/** One piece of the source video, [start, end) in source milliseconds. */
data class Clip(
    val start: Long,
    val end: Long,
    val speed: Float = 1f,
    val transitionIn: Transition? = null
) {
    init {
        require(start >= 0 && end > start)
        require(speed.isFinite() && speed in MIN_SPEED..MAX_SPEED)
    }

    val sourceLength: Long get() = end - start

    val length: Long
        get() = if (speed == 1f) (end - start)
        else ((end - start) / speed.toDouble()).roundToLong().coerceAtLeast(1L)
}

data class Edit(
    val source: String, val duration: Long, val start: Long = 0,
    val end: Long = duration, val title: String = "", val audio: String? = null,
    val videoGain: Int = 100, val audioGain: Int = 35, val projectName: String = "",
    val fadeMs: Int = 0, val autoLevel: Boolean = false,
    val titleColor: Int = titleColors[0],
    /** 3 × 3 grid, 0 = top left … 4 = center … 8 = bottom right. */
    val titlePosition: Int = 4,
    val titleStyle: TitleStyle = TitleStyle.Classic,
    val titleAnimation: TitleAnimation = TitleAnimation.None,
    /** Clips after the first one (split results). The first clip is [start, end]. */
    val extraClips: List<Clip> = emptyList(),
    val canvas: Canvas = Canvas.Original,
    /** With a [canvas]: true crops the video to fill it, false fits the whole video inside. */
    val fillCanvas: Boolean = true,
    val look: Look = Look.None,
    /** -100..100, 0 = unchanged. */
    val brightness: Int = 0, val contrast: Int = 0, val saturation: Int = 0,
    val speed: Float = 1f,
    val mask: MaskSpec = MaskSpec(),
    val blendMode: BlendMode = BlendMode.Normal,
    val keyframes: List<KeyframeTrack> = emptyList(),
    val layers: List<Layer> = emptyList(),
    val duckMusic: Boolean = false
) {
    init {
        require(source.startsWith("content://") && audio?.startsWith("content://") != false)
        require(start >= 0 && end > start && end <= duration)
        require(projectName.length <= 80 && projectName.none { it.isISOControl() })
        require(title.length <= 120)
        require(videoGain in 0..100 && audioGain in 0..100)
        require(fadeMs in fadeChoices && titlePosition in 0..8 && titleColor in titleColors)
        require(listOf(brightness, contrast, saturation).all { it in -100..100 })
        require(speed.isFinite() && speed in MIN_SPEED..MAX_SPEED)
        require(extraClips.size < MAX_CLIPS && extraClips.all { it.end <= duration })
        require(layers.size <= MAX_LAYERS)
        require(layers.map { it.id }.distinct().size == layers.size) { "Duplicate layer IDs are not allowed" }
    }

    /** Every clip on the timeline, in order. All clips cut from [source]. */
    val clips: List<Clip> get() = listOf(Clip(start, end, speed)) + extraClips

    /** Timeline length of the primary video track: the sum of all clip lengths. */
    val length: Long get() = clips.sumOf { it.length }

    /** Total project span including active visual/audio overlay layers. */
    val effectiveLength: Long
        get() = maxOf(length, layers.filter { it.visible }.maxOfOrNull { it.endMs } ?: 0L)

    private val usesV4 get() = fadeMs != 0 || autoLevel || titleColor != titleColors[0] || titlePosition != 4 ||
        titleStyle != TitleStyle.Classic || titleAnimation != TitleAnimation.None

    private val usesV6 get() = canvas != Canvas.Original || !fillCanvas || !ColorMath.isNeutral(this)

    private val usesV7
        get() = speed != 1f ||
            extraClips.any { it.speed != 1f || it.transitionIn != null } ||
            mask != MaskSpec() ||
            blendMode != BlendMode.Normal ||
            keyframes.isNotEmpty() ||
            layers.isNotEmpty() ||
            duckMusic

    fun permitsOutput(uri: String) =
        uri.startsWith("content://") && uri.length > 10 && uri != source && uri != audio &&
            layers.none { it.sourceUri == uri }

    /** Older formats are kept whenever the new fields are unused, so earlier builds can still open the draft. */
    fun encode() = buildList {
        val customLevels = projectName.isNotEmpty() || videoGain != 100 || audioGain != 35
        add(
            when {
                usesV7 -> "7"
                usesV6 -> "6"
                extraClips.isNotEmpty() -> "5"
                usesV4 -> "4"
                projectName.isNotEmpty() -> "3"
                customLevels -> "2"
                else -> "1"
            }
        )
        addAll(listOf(source, duration.toString(), start.toString(), end.toString(), title, audio.orEmpty()))
        val v4 = usesV4 || extraClips.isNotEmpty() || usesV6 || usesV7
        if (customLevels || v4) addAll(listOf(videoGain.toString(), audioGain.toString()))
        if (projectName.isNotEmpty() || v4) add(projectName)
        if (v4) addAll(listOf(fadeMs.toString(), if (autoLevel) "1" else "0", titleColor.toString(),
            titlePosition.toString(), titleStyle.name, titleAnimation.name))
        if (extraClips.isNotEmpty() || usesV6 || usesV7) add(extraClips.joinToString(",") { "${it.start}-${it.end}" })
        if (usesV6 || usesV7) addAll(listOf(canvas.name, if (fillCanvas) "1" else "0", look.name,
            brightness.toString(), contrast.toString(), saturation.toString()))
        if (usesV7) {
            add(speed.toString())
            add(extraClips.joinToString(";") { encodeClipMeta(it) })
            add(encodeMask(mask))
            add(blendMode.name)
            add(if (duckMusic) "1" else "0")
            add(encodeTracks(keyframes))
            add(layers.joinToString(";") { encodeLayer(it) })
        }
    }.joinToString("\n") { it.replace("%","%25").replace("\n","%0A") }

    companion object {
        private fun esc(s: String) = s
            .replace("%", "%25")
            .replace("|", "%7C")
            .replace(";", "%3B")
            .replace(",", "%2C")
            .replace("=", "%3D")
            .replace(":", "%3A")

        private fun unesc(s: String) = s
            .replace("%3A", ":")
            .replace("%3D", "=")
            .replace("%2C", ",")
            .replace("%3B", ";")
            .replace("%7C", "|")
            .replace("%25", "%")

        private fun encodeClipMeta(c: Clip): String {
            val tType = c.transitionIn?.type?.name ?: TransitionType.None.name
            val tDur = c.transitionIn?.durationMs ?: 0L
            return "${c.speed}:$tType:$tDur"
        }

        private fun decodeClipMeta(raw: String): Pair<Float, Transition?> {
            val parts = raw.split(':')
            require(parts.size == 3)
            val spd = parts[0].toFloat()
            val tType = TransitionType.valueOf(parts[1])
            val tDur = parts[2].toLong()
            val tr = if (tType == TransitionType.None && tDur == 0L) null else Transition(tType, tDur)
            return spd to tr
        }

        private fun encodeMask(m: MaskSpec): String =
            listOf(
                m.shape.name, m.centerX, m.centerY, m.width, m.height,
                m.cornerRadius, m.feather, m.rotationDeg, if (m.inverted) 1 else 0
            ).joinToString(":")

        private fun decodeMask(raw: String): MaskSpec {
            val p = raw.split(':')
            require(p.size == 9 && (p[8] == "0" || p[8] == "1"))
            return MaskSpec(
                shape = MaskShape.valueOf(p[0]),
                centerX = p[1].toFloat(),
                centerY = p[2].toFloat(),
                width = p[3].toFloat(),
                height = p[4].toFloat(),
                cornerRadius = p[5].toFloat(),
                feather = p[6].toFloat(),
                rotationDeg = p[7].toFloat(),
                inverted = p[8] == "1"
            )
        }

        private fun encodeTracks(tracks: List<KeyframeTrack>): String =
            tracks.joinToString(",") { track ->
                val kfs = track.keyframes.joinToString("=") { kf ->
                    val b = kf.bezier?.let { "${it.x1}:${it.y1}:${it.x2}:${it.y2}" }.orEmpty()
                    "${kf.timeMs}:${kf.value}:${kf.easing.name}:$b"
                }
                "${track.property.name}:$kfs"
            }

        private fun decodeTracks(raw: String): List<KeyframeTrack> {
            if (raw.isEmpty()) return emptyList()
            return raw.split(',').map { entry ->
                val colon = entry.indexOf(':')
                require(colon > 0)
                val prop = KeyframeProperty.valueOf(entry.substring(0, colon))
                val body = entry.substring(colon + 1)
                val kfs = if (body.isEmpty()) emptyList() else body.split('=').map { kfRaw ->
                    val p = kfRaw.split(':')
                    require(p.size == 7 || p.size == 4)
                    val easing = EasingType.valueOf(p[2])
                    val bezier = if (p.size == 7) CubicBezierCurve(p[3].toFloat(), p[4].toFloat(), p[5].toFloat(), p[6].toFloat())
                    else null
                    Keyframe(p[0].toLong(), p[1].toFloat(), easing, bezier)
                }
                KeyframeTrack(prop, kfs)
            }
        }

        private fun encodeLayer(l: Layer): String = listOf(
            esc(l.id),
            l.kind.name,
            esc(l.name),
            l.startMs.toString(),
            l.endMs.toString(),
            l.zIndex.toString(),
            esc(l.sourceUri.orEmpty()),
            esc(l.text),
            l.textColor.toString(),
            l.textStyle.name,
            l.shapeKind.name,
            l.shapeColor.toString(),
            l.blendMode.name,
            esc(encodeMask(l.mask)),
            "${l.transform.x},${l.transform.y},${l.transform.scale},${l.transform.rotationDeg},${l.transform.opacity}",
            esc(encodeTracks(l.keyframes)),
            l.volume.toString(),
            if (l.muted) "1" else "0",
            if (l.visible) "1" else "0",
            l.speed.toString(),
            l.fadeInMs.toString(),
            l.fadeOutMs.toString()
        ).joinToString("|")

        private fun decodeLayer(raw: String): Layer {
            val f = raw.split('|')
            require(f.size == 22)
            require((f[17] == "0" || f[17] == "1") && (f[18] == "0" || f[18] == "1"))
            val tr = f[14].split(',').map { it.toFloat() }
            require(tr.size == 5)
            return Layer(
                id = unesc(f[0]),
                kind = LayerKind.valueOf(f[1]),
                name = unesc(f[2]),
                startMs = f[3].toLong(),
                endMs = f[4].toLong(),
                zIndex = f[5].toInt(),
                sourceUri = unesc(f[6]).ifEmpty { null },
                text = unesc(f[7]),
                textColor = f[8].toInt(),
                textStyle = TitleStyle.valueOf(f[9]),
                shapeKind = ShapeKind.valueOf(f[10]),
                shapeColor = f[11].toInt(),
                blendMode = BlendMode.valueOf(f[12]),
                mask = decodeMask(unesc(f[13])),
                transform = Transform2D(tr[0], tr[1], tr[2], tr[3], tr[4]),
                keyframes = decodeTracks(unesc(f[15])),
                volume = f[16].toFloat(),
                muted = f[17] == "1",
                visible = f[18] == "1",
                speed = f[19].toFloat(),
                fadeInMs = f[20].toInt(),
                fadeOutMs = f[21].toInt()
            )
        }

        fun decode(raw: String): Edit {
            val p = raw.split('\n').map { it.replace("%0A","\n").replace("%25","%") }
            require((p.size == 7 && p[0] == "1") || (p.size == 9 && p[0] == "2") ||
                (p.size == 10 && p[0] == "3") || (p.size == 16 && p[0] == "4") ||
                (p.size == 17 && p[0] == "5") || (p.size == 23 && p[0] == "6") ||
                (p.size == 30 && p[0] == "7"))
            val vGain = if (p.size >= 9) p[7].toInt() else 100
            val aGain = if (p.size >= 9) p[8].toInt() else 35
            val base = Edit(p[1],p[2].toLong(),p[3].toLong(),p[4].toLong(),p[5],p[6].ifEmpty { null },vGain,aGain,p.getOrElse(9) { "" })
            if (p.size < 16) return base
            require(p[11] == "0" || p[11] == "1")
            val styled = base.copy(fadeMs = p[10].toInt(), autoLevel = p[11] == "1", titleColor = p[12].toInt(),
                titlePosition = p[13].toInt(), titleStyle = TitleStyle.valueOf(p[14]),
                titleAnimation = TitleAnimation.valueOf(p[15]))
            if (p[0] == "4") return styled
            val extra = if ((p[0] == "6" || p[0] == "7") && p[16].isEmpty()) emptyList() else p[16].split(',').map { part ->
                val bounds = part.split('-')
                require(bounds.size == 2)
                Clip(bounds[0].toLong(), bounds[1].toLong())
            }
            if (p[0] == "5") return styled.copy(extraClips = extra)
            require(p[18] == "0" || p[18] == "1")
            val v6 = styled.copy(extraClips = extra, canvas = Canvas.valueOf(p[17]), fillCanvas = p[18] == "1",
                look = Look.valueOf(p[19]), brightness = p[20].toInt(), contrast = p[21].toInt(), saturation = p[22].toInt())
            if (p[0] == "6") return v6
            val rootSpeed = p[23].toFloat()
            val clipMetas = if (p[24].isEmpty()) emptyList() else p[24].split(';').map(::decodeClipMeta)
            require(clipMetas.size == extra.size)
            val richExtra = extra.mapIndexed { i, clip ->
                val (spd, tr) = clipMetas[i]
                clip.copy(speed = spd, transitionIn = tr)
            }
            require(p[27] == "0" || p[27] == "1")
            val parsedLayers = if (p[29].isEmpty()) emptyList() else p[29].split(';').map(::decodeLayer)
            return v6.copy(
                extraClips = richExtra,
                speed = rootSpeed,
                mask = decodeMask(p[25]),
                blendMode = BlendMode.valueOf(p[26]),
                duckMusic = p[27] == "1",
                keyframes = decodeTracks(p[28]),
                layers = parsedLayers
            )
        }
    }
}
