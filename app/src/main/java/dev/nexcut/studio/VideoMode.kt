package dev.nexcut.studio

import android.app.ActivityManager
import android.content.Context
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.PowerManager
import android.os.StatFs
import androidx.core.net.toUri
import java.io.File
import java.io.FileNotFoundException
import kotlin.math.roundToInt

/** This device's video encoders, queried once. Used to enable or disable export options honestly. */
object EncoderCaps {
    data class CodecProfile(
        val name: String,
        val mime: String,
        val hardwareAccelerated: Boolean,
        val bitrateRange: IntRange,
        val supportsSizeAndRate: (width: Int, height: Int, fps: Double) -> Boolean,
        val supportsPerformancePoint: (width: Int, height: Int, fps: Double) -> Boolean = { _, _, _ -> true }
    )

    private val systemProfiles: List<CodecProfile> by lazy {
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
            .filter { it.isEncoder }
            .flatMap { codec ->
                val isHardware = codec.isHardwareAccelerated && !codec.isSoftwareOnly
                codec.supportedTypes.mapNotNull { type ->
                    runCatching {
                        val caps = requireNotNull(codec.getCapabilitiesForType(type).videoCapabilities)
                        val range = caps.bitrateRange
                        val points = caps.supportedPerformancePoints
                        CodecProfile(
                            name = codec.name,
                            mime = type,
                            hardwareAccelerated = isHardware,
                            bitrateRange = range.lower..range.upper,
                            supportsSizeAndRate = { w, h, fps ->
                                caps.areSizeAndRateSupported(maxOf(w, h), minOf(w, h), fps)
                            },
                            supportsPerformancePoint = { w, h, fps ->
                                if (points.isNullOrEmpty()) true
                                else {
                                    val target = MediaCodecInfo.VideoCapabilities.PerformancePoint(
                                        maxOf(w, h), minOf(w, h), fps.roundToInt().coerceAtLeast(1)
                                    )
                                    points.any { it.covers(target) }
                                }
                            }
                        )
                    }.getOrNull()
                }
            }
    }

    /** Optional override for unit tests; always null in production. */
    internal var testProfiles: List<CodecProfile>? = null

    fun profiles(): List<CodecProfile> = testProfiles ?: systemProfiles

    fun supports(mime: String, width: Int, height: Int, fps: Double, bitrate: Int? = null): Boolean =
        supports(mime, width, height, fps, bitrate, ExportPlan.requiresHardwareDimensions(width, height, fps))

    fun supports(
        mime: String,
        width: Int,
        height: Int,
        fps: Double,
        bitrate: Int?,
        requireHardware: Boolean
    ): Boolean = profiles().any { profile ->
        profile.mime.equals(mime, ignoreCase = true) &&
            (!requireHardware || profile.hardwareAccelerated) &&
            (bitrate == null || bitrate in profile.bitrateRange) &&
            profile.supportsSizeAndRate(width, height, fps) &&
            (!requireHardware || profile.supportsPerformancePoint(width, height, fps))
    }

    fun gate(probe: SourceProbe, settings: ExportSettings): ExportGate =
        ExportPlan.gate(settings, probe, ::supports)

    fun presets(probe: SourceProbe, lengthMs: Long): List<ExportPreset> =
        ExportPlan.presets(probe, lengthMs, ::supports)

    fun mime(hevc: Boolean) = if (hevc) "video/hevc" else "video/avc"
}

data class VideoMode(
    val width: Int,
    val height: Int,
    val mime: String,
    val bitrate: Int,
    val sourceFps: Double,
    val outputFps: Double,
    val expectAudio: Boolean
) {
    fun verify(file: File, edit: Edit) {
        if (!file.exists()) throw FileNotFoundException("Rendered file missing: ${file.absolutePath}")
        val expectedLength = edit.effectiveLength
        val tolerance = 250 + 50L * edit.extraClips.size
        val reader = MediaExtractor()
        try {
            reader.setDataSource(file.absolutePath)
            val tracks = (0 until reader.trackCount).map(reader::getTrackFormat)
            val video = tracks.single { it.getString(MediaFormat.KEY_MIME) == mime }
            val w = video.getInteger(MediaFormat.KEY_WIDTH)
            val h = video.getInteger(MediaFormat.KEY_HEIGHT)
            val rotation = if (video.containsKey(MediaFormat.KEY_ROTATION)) video.getInteger(MediaFormat.KEY_ROTATION) else 0
            require(if (rotation % 180 == 0) w == width && h == height else w == height && h == width)
            require(kotlin.math.abs(video.getLong(MediaFormat.KEY_DURATION) / 1000 - expectedLength) < tolerance)
            val audio = tracks.filter { it.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
            if (expectAudio) require(audio.isNotEmpty())
            audio.forEach {
                require(it.getString(MediaFormat.KEY_MIME) == "audio/mp4a-latm")
                require(kotlin.math.abs(it.getLong(MediaFormat.KEY_DURATION) / 1000 - expectedLength) < tolerance)
            }
            reader.selectTrack(tracks.indexOf(video))
            require(reader.sampleTime in 0..250000)
        } finally { reader.release() }
        val decoder = MediaMetadataRetriever()
        try {
            decoder.setDataSource(file.absolutePath)
            requireNotNull(decoder.getFrameAtTime(0)).recycle()
        } finally { decoder.release() }
    }

    companion object {
        fun probe(context: Context, edit: Edit): SourceProbe {
            val uri = edit.source.toUri()
            val reader = MediaMetadataRetriever()
            try {
                reader.setDataSource(context, uri)
                fun value(key: Int) = reader.extractMetadata(key)?.toIntOrNull() ?: 0
                var x = value(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                var y = value(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                if (value(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) % 180 != 0) {
                    val old = x; x = y; y = old
                }
                require(x > 0 && y > 0) { "Video dimensions are unreadable" }
                val fileDurationMs = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull()?.takeIf { it > 0 } ?: edit.duration
                val frames = if (Build.VERSION.SDK_INT >= 28) value(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT) else 0
                val fps = estimateSourceFps(
                    frames,
                    fileDurationMs,
                    reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)?.toDoubleOrNull()
                )
                require(fps > 0 && fps <= 240.5) { "Unsupported source frame rate: $fps" }
                val hasAudio = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"
                val colorTransfer = value(MediaMetadataRetriever.METADATA_KEY_COLOR_TRANSFER)
                val isHdr = colorTransfer == MediaFormat.COLOR_TRANSFER_ST2084 ||
                    colorTransfer == MediaFormat.COLOR_TRANSFER_HLG
                // A canvas replaces the frame shape; the source still decides which size is recommended.
                val shape = edit.canvas
                val short = minOf(x, y)
                return if (shape.ratio == null) SourceProbe(x, y, SourceFacts(short, fps), hasAudio, isHdr)
                    else SourceProbe(shape.w, shape.h, SourceFacts(short, fps), hasAudio, isHdr)
            } finally { reader.release() }
        }

        fun inspect(context: Context, edit: Edit, settings: ExportSettings): VideoMode {
            val memory = ActivityManager.MemoryInfo()
            context.getSystemService(ActivityManager::class.java).getMemoryInfo(memory)
            require(!memory.lowMemory) { "Device memory is too low to start an export." }
            val source = probe(context, edit)
            val (w, h) = source.outputSize(settings.size)
            val fps = ExportPlan.outputFps(settings, source.facts)
            val mime = EncoderCaps.mime(settings.hevc)
            val rate = ExportPlan.bitrate(settings.size, fps, settings.hevc, settings.quality)
            val estimated = ExportPlan.estimateBytes(rate, edit.effectiveLength)
            require(StatFs(context.cacheDir.absolutePath).availableBytes > estimated + 67_108_864L) {
                "Not enough free storage space for this export."
            }
            val gate = EncoderCaps.gate(source, settings)
            require(gate.supported) { gate.reason ?: "Unsupported encoder combination." }
            val expectAudio = edit.audio != null || source.hasAudio ||
                edit.layers.any { it.visible && !it.muted && it.kind == LayerKind.Audio }
            return VideoMode(w, h, mime, rate, source.facts.fps, fps, expectAudio)
        }

        /**
         * Estimates average source frame rate, guarding zero/negative duration, single-frame stills,
         * invalid capture rates, and VFR streams (frames / duration).
         */
        internal fun estimateSourceFps(frames: Int, durationMs: Long, captureFps: Double?): Double {
            val validCapture = captureFps?.takeIf { it.isFinite() && it > 0.5 && it <= 240.5 }
            return if (frames > 1 && durationMs > 0) {
                (frames * 1000.0 / durationMs).coerceIn(1.0, 240.0)
            } else {
                validCapture ?: 30.0
            }
        }
    }
}

@androidx.annotation.RequiresApi(29)
fun watchHeat(context: Context, status: (Int) -> Unit): () -> Unit {
    val power = context.getSystemService(PowerManager::class.java)
    val listener = PowerManager.OnThermalStatusChangedListener { status(it) }
    power.addThermalStatusListener(listener)
    return { power.removeThermalStatusListener(listener) }
}
