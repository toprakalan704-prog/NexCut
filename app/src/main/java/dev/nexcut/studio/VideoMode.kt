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

data class VideoMode(val width: Int, val height: Int, val mime: String, val bitrate: Int, val fps: Double, val expectAudio: Boolean) {
    fun verify(file: File, edit: Edit) {
        val reader = MediaExtractor()
        try {
            reader.setDataSource(file.absolutePath)
            val tracks = (0 until reader.trackCount).map(reader::getTrackFormat)
            val video = tracks.single { it.getString(MediaFormat.KEY_MIME) == mime }
            val w = video.getInteger(MediaFormat.KEY_WIDTH)
            val h = video.getInteger(MediaFormat.KEY_HEIGHT)
            val rotation = if (video.containsKey(MediaFormat.KEY_ROTATION)) video.getInteger(MediaFormat.KEY_ROTATION) else 0
            require(if (rotation % 180 == 0) w == width && h == height else w == height && h == width)
            require(kotlin.math.abs(video.getLong(MediaFormat.KEY_DURATION) / 1000 - edit.length) < 250)
            val audio = tracks.filter { it.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
            if (expectAudio) require(audio.isNotEmpty())
            audio.forEach {
                require(it.getString(MediaFormat.KEY_MIME) == "audio/mp4a-latm")
                require(kotlin.math.abs(it.getLong(MediaFormat.KEY_DURATION) / 1000 - edit.length) < 250)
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
        fun inspect(context: Context, edit: Edit, size: Int, hevc: Boolean, quality: Int): VideoMode {
            val memory = ActivityManager.MemoryInfo()
            context.getSystemService(ActivityManager::class.java).getMemoryInfo(memory)
            require(!memory.lowMemory)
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
                require(fps > 0 && fps <= (if (size == 1080 || size == 1440) 120.5 else 60.5))
                fun scaled(n: Int) = (n.toDouble() * size / minOf(x,y) / 2).roundToInt() * 2
                val w = scaled(x)
                val h = scaled(y)
                val mime = if (hevc) "video/hevc" else "video/avc"
                val rate = bitrate(size, quality)
                require(StatFs(context.cacheDir.absolutePath).availableBytes > (rate + 192000L) * edit.length / 8000 + 67108864)
                val supported = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { codec ->
                    codec.isEncoder && mime in codec.supportedTypes && runCatching {
                        val caps = requireNotNull(codec.getCapabilitiesForType(mime).videoCapabilities)
                        caps.bitrateRange.contains(rate) && caps.areSizeAndRateSupported(maxOf(w,h), minOf(w,h), fps)
                    }.getOrDefault(false)
                }
                require(supported)
                val expectAudio = edit.audio != null || reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"
                return VideoMode(w,h,mime,rate,fps,expectAudio)
            } finally { reader.release() }
        }
        fun bitrate(size: Int, quality: Int): Int = when(size) {
            480 -> listOf(2,3,4)
            720 -> listOf(5,6,8)
            1080 -> listOf(10,22,35)
            1440 -> listOf(20,47,75)
            2160 -> listOf(40,70,100)
            else -> error("Invalid video size")
        }[quality] * 1000000
    }
}

@androidx.annotation.RequiresApi(29)
fun watchHeat(context: Context, status: (Int) -> Unit): () -> Unit {
    val power = context.getSystemService(PowerManager::class.java)
    val listener = PowerManager.OnThermalStatusChangedListener { status(it) }
    power.addThermalStatusListener(listener)
    return { power.removeThermalStatusListener(listener) }
}
