package dev.nexcut.studio

import android.app.ActivityManager
import android.content.Context
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import androidx.core.net.toUri
import android.os.StatFs
import android.os.Build
import android.os.PowerManager
import java.io.File
import kotlin.math.roundToInt

/** What the export sheet needs to know about the source clip. */
data class SourceProbe(val width: Int, val height: Int, val facts: SourceFacts, val hasAudio: Boolean) {
    /** Output frame size for a target short side, keeping the source shape (even numbers for encoders). */
    fun outputSize(size: Int): Pair<Int, Int> {
        fun scaled(n: Int) = (n.toDouble() * size / minOf(width, height) / 2).roundToInt() * 2
        return scaled(width) to scaled(height)
    }
}

/** This device's video encoders, queried once. Used to enable or disable export options honestly. */
object EncoderCaps {
    private val encoders by lazy { MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { it.isEncoder } }

    fun supports(mime: String, width: Int, height: Int, fps: Double, bitrate: Int? = null): Boolean =
        encoders.any { codec ->
            mime in codec.supportedTypes && runCatching {
                val caps = requireNotNull(codec.getCapabilitiesForType(mime).videoCapabilities)
                (bitrate == null || caps.bitrateRange.contains(bitrate)) &&
                    caps.areSizeAndRateSupported(maxOf(width, height), minOf(width, height), fps)
            }.getOrDefault(false)
        }

    fun mime(hevc: Boolean) = if (hevc) "video/hevc" else "video/avc"
}

data class VideoMode(val width: Int, val height: Int, val mime: String, val bitrate: Int,
                     val sourceFps: Double, val outputFps: Double, val expectAudio: Boolean) {
    fun verify(file: File, edit: Edit) {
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
            require(kotlin.math.abs(video.getLong(MediaFormat.KEY_DURATION) / 1000 - edit.length) < tolerance)
            val audio = tracks.filter { it.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
            if (expectAudio) require(audio.isNotEmpty())
            audio.forEach {
                require(it.getString(MediaFormat.KEY_MIME) == "audio/mp4a-latm")
                require(kotlin.math.abs(it.getLong(MediaFormat.KEY_DURATION) / 1000 - edit.length) < tolerance)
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
            val reader = MediaMetadataRetriever()
            try {
                reader.setDataSource(context, edit.source.toUri())
                fun value(key: Int) = reader.extractMetadata(key)?.toIntOrNull() ?: 0
                var x = value(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                var y = value(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                if (value(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) % 180 != 0) {
                    val old = x; x = y; y = old
                }
                require(x > 0 && y > 0)
                val frames = if (Build.VERSION.SDK_INT >= 28) value(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT) else 0
                val fps = if (frames > 0) frames * 1000.0 / edit.duration else
                    reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)?.toDoubleOrNull() ?: 30.0
                require(fps > 0 && fps <= 240.5)
                val hasAudio = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"
                // A canvas replaces the frame shape; the source still decides which size is recommended.
                val shape = edit.canvas
                val short = minOf(x, y)
                return if (shape.ratio == null) SourceProbe(x, y, SourceFacts(short, fps), hasAudio)
                    else SourceProbe(shape.w, shape.h, SourceFacts(short, fps), hasAudio)
            } finally { reader.release() }
        }

        fun inspect(context: Context, edit: Edit, settings: ExportSettings): VideoMode {
            val memory = ActivityManager.MemoryInfo()
            context.getSystemService(ActivityManager::class.java).getMemoryInfo(memory)
            require(!memory.lowMemory)
            val source = probe(context, edit)
            val (w, h) = source.outputSize(settings.size)
            val fps = ExportPlan.outputFps(settings, source.facts)
            val mime = EncoderCaps.mime(settings.hevc)
            val rate = ExportPlan.bitrate(settings.size, fps, settings.hevc, settings.quality)
            require(StatFs(context.cacheDir.absolutePath).availableBytes > ExportPlan.estimateBytes(rate, edit.length) + 67108864)
            require(EncoderCaps.supports(mime, w, h, fps, rate))
            val expectAudio = edit.audio != null || source.hasAudio
            return VideoMode(w, h, mime, rate, source.facts.fps, fps, expectAudio)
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
