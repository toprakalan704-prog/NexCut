package dev.nexcut.studio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.sin

/**
 * Debug builds only (src/debug). Release builds compile src/release/DevTools.kt instead,
 * so none of this code ships in a release APK.
 */
internal object DevTools {
    const val available = true

    private const val W = 1280
    private const val H = 720
    private const val FPS = 30
    private const val SECONDS = 10
    private const val RATE = 44100

    private class Sample(val data: ByteArray, val timeUs: Long, val flags: Int)

    /** Writes a test MP4 (color bars, moving box, flash + beep every second) and returns a content:// URI. */
    suspend fun sampleClip(context: Context): Uri = withContext(Dispatchers.IO) {
        val folder = File(context.filesDir, "samples").apply { mkdirs() }
        val target = File(folder, "nexcut-sample.mp4")
        val part = File(folder, "nexcut-sample.part")
        part.delete()
        val (videoFormat, video) = encodeVideo()
        ensureActive()
        val (audioFormat, audio) = encodeAudio()
        val muxer = MediaMuxer(part.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        try {
            val v = muxer.addTrack(videoFormat)
            val a = muxer.addTrack(audioFormat)
            muxer.start()
            val info = MediaCodec.BufferInfo()
            for ((track, samples) in listOf(v to video, a to audio)) for (s in samples) {
                info.set(0, s.data.size, s.timeUs, s.flags)
                muxer.writeSampleData(track, ByteBuffer.wrap(s.data), info)
            }
            muxer.stop()
        } finally { muxer.release() }
        check(part.renameTo(target) || (target.delete() && part.renameTo(target)))
        FileProvider.getUriForFile(context, "${context.packageName}.music", target)
    }

    private fun encodeVideo(): Pair<MediaFormat, List<Sample>> {
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, W, H).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE, 4_000_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        val bars = intArrayOf(235, 210, 170, 145, 106, 81, 41, 16) // luma of classic color bars
        val barU = intArrayOf(128, 16, 166, 54, 202, 90, 240, 128)
        val barV = intArrayOf(128, 146, 16, 34, 222, 240, 110, 128)
        return encode(format, SECONDS * FPS) { codec, index, frame ->
            val image = requireNotNull(codec.getInputImage(index))
            val flash = frame % FPS == 0
            val shift = frame * 6
            val boxX = (frame * 9) % (W - 160)
            val (yP, uP, vP) = image.planes
            val row = ByteArray(W)
            for (x in 0 until W) row[x] = (if (flash) 235 else bars[((x + shift) / (W / 8)) % 8]).toByte()
            for (y in 0 until H) {
                yP.buffer.position(y * yP.rowStride)
                yP.buffer.put(row, 0, W)
                if (!flash && y in 280 until 440) {
                    for (x in boxX until boxX + 160) yP.buffer.put(y * yP.rowStride + x, 235.toByte())
                }
            }
            for (y in 0 until H / 2) for (x in 0 until W / 2) {
                val bar = ((x * 2 + shift) / (W / 8)) % 8
                val u = if (flash) 128 else barU[bar]
                val v = if (flash) 128 else barV[bar]
                uP.buffer.put(y * uP.rowStride + x * uP.pixelStride, u.toByte())
                vP.buffer.put(y * vP.rowStride + x * vP.pixelStride, v.toByte())
            }
            Triple(W * H * 3 / 2, frame * 1_000_000L / FPS, frame == SECONDS * FPS - 1)
        }
    }

    private fun encodeAudio(): Pair<MediaFormat, List<Sample>> {
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 96_000)
        }
        val chunk = 1024
        val chunks = SECONDS * RATE / chunk
        return encode(format, chunks) { codec, index, n ->
            val buffer = requireNotNull(codec.getInputBuffer(index))
            buffer.clear()
            for (i in 0 until chunk) {
                val s = n * chunk + i
                val inBeep = s % RATE < RATE / 10 // 100 ms beep at the start of every second
                val value = if (inBeep) sin(2 * PI * 880 * s / RATE) * 0.5 else sin(2 * PI * 220 * s / RATE) * 0.15
                val pcm = (value * Short.MAX_VALUE).toInt()
                buffer.put(pcm.toByte()); buffer.put((pcm shr 8).toByte())
            }
            Triple(chunk * 2, n * chunk * 1_000_000L / RATE, n == chunks - 1)
        }
    }

    /** Runs one encoder to completion. [fill] writes input #n and returns (bytes, timeUs, isLast). */
    private fun encode(
        format: MediaFormat, inputs: Int,
        fill: (MediaCodec, Int, Int) -> Triple<Int, Long, Boolean>
    ): Pair<MediaFormat, List<Sample>> {
        val codec = MediaCodec.createEncoderByType(requireNotNull(format.getString(MediaFormat.KEY_MIME)))
        val out = mutableListOf<Sample>()
        var outFormat: MediaFormat? = null
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            val info = MediaCodec.BufferInfo()
            var next = 0
            var done = false
            while (!done) {
                if (next < inputs) {
                    val index = codec.dequeueInputBuffer(10_000)
                    if (index >= 0) {
                        val (size, time, last) = fill(codec, index, next++)
                        codec.queueInputBuffer(index, 0, size, time, if (last) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                    }
                }
                val index = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> outFormat = codec.outputFormat
                    index >= 0 -> {
                        val buffer = requireNotNull(codec.getOutputBuffer(index))
                        if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                            val bytes = ByteArray(info.size)
                            buffer.position(info.offset); buffer.get(bytes)
                            out += Sample(bytes, info.presentationTimeUs, info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME)
                        }
                        done = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                        codec.releaseOutputBuffer(index, false)
                    }
                }
            }
        } finally {
            runCatching { codec.stop() }
            codec.release()
        }
        return requireNotNull(outFormat) to out
    }
}
