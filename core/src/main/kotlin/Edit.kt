package dev.nexcut.studio

/** Title look. Each preset is rendered the same way in the preview and in the export. */
enum class TitleStyle { Classic, Bold, Glow, Boxed, Minimal, Neon, Editorial }

/** Title entrance animation, applied once at the start of the clip or text layer. */
enum class TitleAnimation { None, Fade, Slide, Typewriter, Pop, Bounce }

/** Fade-in and fade-out length for the exported soundtrack (legacy choices). */
val fadeChoices = listOf(0, 1500, 3000)

/** Title colors offered in the Text panel (ARGB). */
val titleColors = listOf(
    0xFFFFFFFF, 0xFFFF5E4D, 0xFF2DD4BF, 0xFFFBBF24, 0xFF38BDF8, 0xFFA78BFA,
    0xFFB79CFF, 0xFF5AA9FF, 0xFFFF6FB1, 0xFF6EE7A8, 0xFFFFC14D
).map { it.toInt() }

/** Most clips one edit may hold; matches the Windows editor. */
const val MAX_CLIPS = 48

/** Shortest piece a split may leave on either side, in milliseconds. */
const val MIN_CLIP_MS = 100L

/** Allowed playback speed range for clips and layers. */
const val MIN_SPEED = 0.25f
const val MAX_SPEED = 8.0f

/** One piece of source video, [start, end) in source milliseconds. */
data class Clip(
    val start: Long,
    val end: Long,
    val speed: Float = 1f,
    val transitionIn: Transition? = null,
    val sourceUri: String? = null,
    val sourceDurationMs: Long = 0L,
    val speedCurve: SpeedCurve = SpeedCurve.Normal
) {
    init {
        require(start >= 0 && end > start)
        require(speed.isFinite() && speed in MIN_SPEED..MAX_SPEED)
        require(sourceUri?.startsWith("content://") != false) { "Clip source must be a content:// URI" }
        require(sourceDurationMs >= 0L) { "Clip source duration must be non-negative" }
    }

    val sourceLength: Long get() = end - start

    val length: Long
        get() = speedCurve.effectiveLengthMs(sourceLength, speed)

    fun effectiveSource(edit: Edit): String = sourceUri ?: edit.source

    fun effectiveSourceDuration(edit: Edit): Long =
        if (sourceDurationMs > 0L) sourceDurationMs else edit.duration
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
    /** Clips after the first one (split or appended results). The first clip is [start, end]. */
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
    val duckMusic: Boolean = false,
    val speedCurve: SpeedCurve = SpeedCurve.Normal,
    val chromaKey: ChromaKeySpec = ChromaKeySpec(),
    val fadeInMs: Int = 0,
    val fadeOutMs: Int = 0,
    val beatMarkersMs: List<Long> = emptyList()
) {
    init {
        require(source.startsWith("content://") && audio?.startsWith("content://") != false)
        require(start >= 0 && end > start && end <= duration)
        require(projectName.length <= 80 && projectName.none { it.isISOControl() })
        require(title.length <= 120)
        require(videoGain in 0..100 && audioGain in 0..100)
        require(fadeMs in fadeChoices && titlePosition in 0..8 && titleColor in titleColors)
        require(fadeInMs in 0..10_000 && fadeOutMs in 0..10_000) { "Audio fade must be 0..10000 ms" }
        require(listOf(brightness, contrast, saturation).all { it in -100..100 })
        require(speed.isFinite() && speed in MIN_SPEED..MAX_SPEED)
        require(extraClips.size < MAX_CLIPS && extraClips.all {
            val limit = if (it.sourceDurationMs > 0L) it.sourceDurationMs else duration
            it.end <= limit
        })
        require(layers.size <= MAX_LAYERS)
        require(layers.map { it.id }.distinct().size == layers.size) { "Duplicate layer IDs are not allowed" }
        require(beatMarkersMs.size <= 256 && beatMarkersMs.all { it >= 0L }) { "Invalid beat markers" }
    }

    /** Every clip on the timeline, in order. */
    val clips: List<Clip> get() = listOf(Clip(start, end, speed, null, null, 0L, speedCurve)) + extraClips

    /** Timeline length of the primary video track: the sum of all clip lengths. */
    val length: Long get() = clips.sumOf { it.length }

    /** Total project span including active visual/audio overlay layers. */
    val effectiveLength: Long
        get() = maxOf(length, layers.filter { it.visible }.maxOfOrNull { it.endMs } ?: 0L)

    /** Effective master fade-in duration (independent [fadeInMs] overrides legacy [fadeMs]). */
    val effectiveFadeInMs: Int get() = if (fadeInMs > 0 || fadeOutMs > 0) fadeInMs else fadeMs

    /** Effective master fade-out duration (independent [fadeOutMs] overrides legacy [fadeMs]). */
    val effectiveFadeOutMs: Int get() = if (fadeInMs > 0 || fadeOutMs > 0) fadeOutMs else fadeMs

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

    private val usesV8
        get() = speedCurve.isActive ||
            chromaKey.enabled ||
            fadeInMs != 0 ||
            fadeOutMs != 0 ||
            beatMarkersMs.isNotEmpty() ||
            extraClips.any { it.sourceUri != null || it.sourceDurationMs > 0L || it.speedCurve.isActive } ||
            layers.any {
                it.kind == LayerKind.Sticker ||
                    it.kind == LayerKind.Effect ||
                    it.textAnimation != TitleAnimation.None ||
                    it.chromaKey.enabled ||
                    it.effectKind != VideoEffectKind.None
            }

    fun permitsOutput(uri: String) =
        uri.startsWith("content://") && uri.length > 10 && uri != source && uri != audio &&
            extraClips.none { it.sourceUri == uri } &&
            layers.none { it.sourceUri == uri }

    /** Older formats are kept whenever the new fields are unused, so earlier builds can still open the draft. */
    fun encode() = buildList {
        val customLevels = projectName.isNotEmpty() || videoGain != 100 || audioGain != 35
        add(
            when {
                usesV8 -> "8"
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
        val v4 = usesV4 || extraClips.isNotEmpty() || usesV6 || usesV7 || usesV8
        if (customLevels || v4) addAll(listOf(videoGain.toString(), audioGain.toString()))
        if (projectName.isNotEmpty() || v4) add(projectName)
        if (v4) addAll(listOf(fadeMs.toString(), if (autoLevel) "1" else "0", titleColor.toString(),
            titlePosition.toString(), titleStyle.name, titleAnimation.name))
        if (extraClips.isNotEmpty() || usesV6 || usesV7 || usesV8) add(extraClips.joinToString(",") { "${it.start}-${it.end}" })
        if (usesV6 || usesV7 || usesV8) addAll(listOf(canvas.name, if (fillCanvas) "1" else "0", look.name,
            brightness.toString(), contrast.toString(), saturation.toString()))
        if (usesV7 || usesV8) {
            add(speed.toString())
            add(extraClips.joinToString(";") { encodeClipMeta(it) })
            add(encodeMask(mask))
            add(blendMode.name)
            add(if (duckMusic) "1" else "0")
            add(encodeTracks(keyframes))
            add(layers.joinToString(";") { encodeLayer(it) })
        }
        if (usesV8) {
            add(encodeSpeedCurve(speedCurve))
            add(encodeChromaKey(chromaKey))
            add(fadeInMs.toString())
            add(fadeOutMs.toString())
            add(beatMarkersMs.joinToString(","))
            add(extraClips.joinToString(";") { encodeClipV8(it) })
            add(layers.joinToString(";") { encodeLayerV8(it) })
        }
    }.joinToString("\n") { it.replace("%", "%25").replace("\n", "%0A") }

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

        private fun encodeSpeedCurve(sc: SpeedCurve): String {
            val pts = sc.points.joinToString(",") { "${it.position}=${it.speed}" }
            return "${sc.preset.name}:$pts"
        }

        private fun decodeSpeedCurve(raw: String): SpeedCurve {
            if (raw.isEmpty()) return SpeedCurve.Normal
            val colon = raw.indexOf(':')
            require(colon > 0)
            val preset = SpeedCurvePreset.valueOf(raw.substring(0, colon))
            val body = raw.substring(colon + 1)
            val pts = if (body.isEmpty()) emptyList() else body.split(',').map { entry ->
                val pair = entry.split('=')
                require(pair.size == 2)
                SpeedPoint(pair[0].toFloat(), pair[1].toFloat())
            }
            return SpeedCurve(preset, pts)
        }

        private fun encodeChromaKey(ck: ChromaKeySpec): String =
            listOf(if (ck.enabled) 1 else 0, ck.keyColorArgb, ck.similarity, ck.smoothness, ck.spill).joinToString(":")

        private fun decodeChromaKey(raw: String): ChromaKeySpec {
            if (raw.isEmpty()) return ChromaKeySpec()
            val p = raw.split(':')
            require(p.size == 5 && (p[0] == "0" || p[0] == "1"))
            return ChromaKeySpec(
                enabled = p[0] == "1",
                keyColorArgb = p[1].toInt(),
                similarity = p[2].toFloat(),
                smoothness = p[3].toFloat(),
                spill = p[4].toFloat()
            )
        }

        private fun encodeClipV8(c: Clip): String =
            listOf(esc(c.sourceUri.orEmpty()), c.sourceDurationMs.toString(), esc(encodeSpeedCurve(c.speedCurve))).joinToString("|")

        private fun decodeClipV8(raw: String): Triple<String?, Long, SpeedCurve> {
            val p = raw.split('|')
            require(p.size == 3)
            return Triple(unesc(p[0]).ifEmpty { null }, p[1].toLong(), decodeSpeedCurve(unesc(p[2])))
        }

        private fun encodeLayerV8(l: Layer): String = listOf(
            l.textAnimation.name,
            l.stickerKind.name,
            l.effectKind.name,
            l.effectIntensity.toString(),
            esc(encodeChromaKey(l.chromaKey))
        ).joinToString("|")

        private fun applyLayerV8(layer: Layer, raw: String): Layer {
            val p = raw.split('|')
            require(p.size == 5)
            return layer.copy(
                textAnimation = TitleAnimation.valueOf(p[0]),
                stickerKind = StickerKind.valueOf(p[1]),
                effectKind = VideoEffectKind.valueOf(p[2]),
                effectIntensity = p[3].toFloat(),
                chromaKey = decodeChromaKey(unesc(p[4]))
            )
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
            val p = raw.split('\n').map { it.replace("%0A", "\n").replace("%25", "%") }
            require((p.size == 7 && p[0] == "1") || (p.size == 9 && p[0] == "2") ||
                (p.size == 10 && p[0] == "3") || (p.size == 16 && p[0] == "4") ||
                (p.size == 17 && p[0] == "5") || (p.size == 23 && p[0] == "6") ||
                (p.size == 30 && p[0] == "7") || (p.size == 37 && p[0] == "8"))
            val vGain = if (p.size >= 9) p[7].toInt() else 100
            val aGain = if (p.size >= 9) p[8].toInt() else 35
            val base = Edit(p[1], p[2].toLong(), p[3].toLong(), p[4].toLong(), p[5], p[6].ifEmpty { null }, vGain, aGain, p.getOrElse(9) { "" })
            if (p.size < 16) return base
            require(p[11] == "0" || p[11] == "1")
            val styled = base.copy(fadeMs = p[10].toInt(), autoLevel = p[11] == "1", titleColor = p[12].toInt(),
                titlePosition = p[13].toInt(), titleStyle = TitleStyle.valueOf(p[14]),
                titleAnimation = TitleAnimation.valueOf(p[15]))
            if (p[0] == "4") return styled
            val extra = if ((p[0] == "6" || p[0] == "7" || p[0] == "8") && p[16].isEmpty()) emptyList() else p[16].split(',').map { part ->
                val bounds = part.split('-')
                require(bounds.size == 2)
                Clip(bounds[0].toLong(), bounds[1].toLong())
            }
            if (p[0] == "5") return styled.copy(extraClips = extra)
            require(p[18] == "0" || p[18] == "1")
            val v6 = styled.copy(
                extraClips = if (p[0] == "6") extra else emptyList(),
                canvas = Canvas.valueOf(p[17]),
                fillCanvas = p[18] == "1",
                look = Look.valueOf(p[19]),
                brightness = p[20].toInt(),
                contrast = p[21].toInt(),
                saturation = p[22].toInt()
            )
            if (p[0] == "6") return v6
            val rootSpeed = p[23].toFloat()
            val clipMetas = if (p[24].isEmpty()) emptyList() else p[24].split(';').map(::decodeClipMeta)
            require(clipMetas.size == extra.size)
            val richExtraV7 = extra.mapIndexed { i, clip ->
                val (spd, tr) = clipMetas[i]
                clip.copy(speed = spd, transitionIn = tr)
            }
            require(p[27] == "0" || p[27] == "1")
            val parsedLayers = if (p[29].isEmpty()) emptyList() else p[29].split(';').map(::decodeLayer)
            if (p[0] == "7") {
                return v6.copy(
                    extraClips = richExtraV7,
                    speed = rootSpeed,
                    mask = decodeMask(p[25]),
                    blendMode = BlendMode.valueOf(p[26]),
                    duckMusic = p[27] == "1",
                    keyframes = decodeTracks(p[28]),
                    layers = parsedLayers
                )
            }
            val rootCurve = decodeSpeedCurve(p[30])
            val rootChroma = decodeChromaKey(p[31])
            val fIn = p[32].toInt()
            val fOut = p[33].toInt()
            val beats = if (p[34].isEmpty()) emptyList() else p[34].split(',').map { it.toLong() }
            val clipV8s = if (p[35].isEmpty()) emptyList() else p[35].split(';').map(::decodeClipV8)
            require(clipV8s.size == richExtraV7.size)
            val richExtraV8 = richExtraV7.mapIndexed { i, clip ->
                val (src, dur, curve) = clipV8s[i]
                clip.copy(sourceUri = src, sourceDurationMs = dur, speedCurve = curve)
            }
            val layerV8s = if (p[36].isEmpty()) emptyList() else p[36].split(';')
            require(layerV8s.size == parsedLayers.size)
            val richLayersV8 = parsedLayers.mapIndexed { i, layer -> applyLayerV8(layer, layerV8s[i]) }
            return v6.copy(
                extraClips = richExtraV8,
                speed = rootSpeed,
                mask = decodeMask(p[25]),
                blendMode = BlendMode.valueOf(p[26]),
                duckMusic = p[27] == "1",
                keyframes = decodeTracks(p[28]),
                layers = richLayersV8,
                speedCurve = rootCurve,
                chromaKey = rootChroma,
                fadeInMs = fIn,
                fadeOutMs = fOut,
                beatMarkersMs = beats
            )
        }
    }
}
