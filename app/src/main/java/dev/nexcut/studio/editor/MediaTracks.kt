package dev.nexcut.studio.editor

import android.content.Context
import android.graphics.Bitmap
import android.media.*
import android.os.Build
import androidx.core.net.toUri
import androidx.core.graphics.scale
import dev.nexcut.studio.Edit
import dev.nexcut.studio.sourceTime
import kotlinx.coroutines.*
import java.nio.ByteOrder
import kotlin.math.abs

internal suspend fun filmstrip(context: Context, edit: Edit): List<Bitmap> = withContext(Dispatchers.IO) {
    val reader = MediaMetadataRetriever()
    try {
        reader.setDataSource(context, edit.source.toUri())
        (0 until 12).mapNotNull { i ->
            ensureActive()
            val us = edit.sourceTime(edit.length * i / 12) * 1000
            if (Build.VERSION.SDK_INT >= 27) reader.getScaledFrameAtTime(us,
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 144, 82)
            else reader.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?.let { frame ->
                frame.scale(144,82).also { if (frame !== it) frame.recycle() }
            }
        }
    } finally { reader.release() }
}

// Store only peak amplitudes, never a decoded copy of the entire track.
internal suspend fun waveform(context: Context, uri: String, length: Long): Wave? = withContext(Dispatchers.IO) {
    val extractor = MediaExtractor()
    var decoder: MediaCodec? = null
    try {
        extractor.setDataSource(context, uri.toUri(), null)
        val index = (0 until extractor.trackCount).first {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        }
        extractor.selectTrack(index)
        val format = extractor.getTrackFormat(index)
        val duration = minOf(length * 1000, format.getLong(MediaFormat.KEY_DURATION))
        require(duration > 0)
        val codec = MediaCodec.createDecoderByType(requireNotNull(format.getString(MediaFormat.KEY_MIME)))
        decoder = codec
        codec.configure(format,null,null,0)
        codec.start()
        val peaks = FloatArray(2048)
        val info = MediaCodec.BufferInfo()
        var eos = false
        var stalls = 0
        var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        var floatPcm = false
        while (stalls < 250) {
            ensureActive()
            if (!eos) {
                val slot = codec.dequeueInputBuffer(10000)
                if (slot >= 0) {
                    val time = extractor.sampleTime
                    val bytes = if (time in 0 until duration) extractor.readSampleData(requireNotNull(codec.getInputBuffer(slot)), 0) else -1
                    eos = bytes < 0
                    codec.queueInputBuffer(slot,0,bytes.coerceAtLeast(0),time.coerceAtLeast(0),
                        if (eos) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                    if (!eos) extractor.advance()
                }
            }
            val out = codec.dequeueOutputBuffer(info,10000)
            if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                val f = codec.outputFormat
                channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                floatPcm = f.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                    f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
            }
            if (out < 0) { stalls++; continue }
            stalls = 0
            val buffer = codec.getOutputBuffer(out)?.order(ByteOrder.nativeOrder())
            if (buffer != null && info.size > 0) {
                val stride = if (floatPcm) 4 else 2
                val count = info.size / stride
                for (i in 0 until count) {
                    val time = info.presentationTimeUs + (i / channels) * 1000000L / rate
                    val bin = (time * peaks.size / duration).toInt().coerceIn(peaks.indices)
                    val offset = info.offset + i * stride
                    val sample = if (floatPcm) buffer.getFloat(offset) else buffer.getShort(offset) / 32768f
                    peaks[bin] = maxOf(peaks[bin], abs(sample))
                }
            }
            codec.releaseOutputBuffer(out,false)
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
        }
        if (stalls >= 250) return@withContext null
        val max = peaks.max().coerceAtLeast(.001f)
        for (i in peaks.indices) peaks[i] /= max
        Wave(peaks, (duration / 1000).coerceAtLeast(1))
    } finally {
        try { decoder?.release() } finally { extractor.release() }
    }
}

/** One small frame for a project card. Null when the source is gone or its permission lapsed. */
internal suspend fun cover(context: Context, edit: Edit): Bitmap? = withContext(Dispatchers.IO) {
    val reader = MediaMetadataRetriever()
    try {
        reader.setDataSource(context, edit.source.toUri())
        val us = edit.start * 1000
        if (Build.VERSION.SDK_INT >= 27) reader.getScaledFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 192, 108)
        else reader.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?.let { frame ->
            frame.scale(192, 108).also { if (frame !== it) frame.recycle() }
        }
    } catch (_: Exception) { null } finally { reader.release() }
}
