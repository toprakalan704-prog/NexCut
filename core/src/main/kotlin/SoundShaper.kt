package dev.nexcut.studio

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sign
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Export-time audio shaping on the final mix: optional fade in/out, optional keyframed volume/ducking
 * envelope, and optional Auto Level.
 *
 * Auto Level is a slow automatic gain control: it follows the loudness (RMS over ~0.3 s) and
 * steers it toward about -15 dBFS, boosting quiet passages up to 4× and taming loud ones,
 * without boosting near-silence (so background hiss isn't pumped up). A soft limiter keeps
 * every sample inside [-1, 1].
 */
class SoundShaper(
    private val sampleRate: Int,
    private val channels: Int,
    private val totalFrames: Long,
    fadeMs: Int,
    private val autoLevel: Boolean,
    private val envelopeAtFrame: ((Long) -> Float)? = null
) {
    private val fadeFrames = fadeMs.toLong() * sampleRate / 1000
    private val powerKeep = exp(-1.0 / (0.3 * sampleRate)).toFloat()
    private val gainKeep = exp(-1.0 / (0.15 * sampleRate)).toFloat()
    private var power = 0f
    private var gain = 1f
    private var frame = 0L

    val active get() = fadeFrames > 0 || autoLevel || envelopeAtFrame != null

    fun reset() { power = 0f; gain = 1f; frame = 0 }

    /** Processes [frames] interleaved frames of [samples] in place. */
    fun process(samples: FloatArray, frames: Int) {
        for (f in 0 until frames) {
            val base = f * channels
            var g = 1f
            if (autoLevel) {
                var sum = 0f
                for (c in 0 until channels) { val s = samples[base + c]; sum += s * s }
                power = powerKeep * power + (1 - powerKeep) * (sum / channels)
                val rms = sqrt(power)
                val wanted = if (rms < GATE) 1f else (TARGET / rms).coerceIn(MIN_GAIN, MAX_GAIN)
                gain = gainKeep * gain + (1 - gainKeep) * wanted
                g = gain
            }
            if (envelopeAtFrame != null) {
                g *= envelopeAtFrame.invoke(frame).coerceIn(0f, 2f)
            }
            if (fadeFrames > 0) {
                val edge = minOf(frame, totalFrames - 1 - frame).coerceAtLeast(0)
                if (edge < fadeFrames) g *= edge.toFloat() / fadeFrames
            }
            for (c in 0 until channels) samples[base + c] = limit(samples[base + c] * g)
            frame++
        }
    }

    private fun limit(x: Float): Float {
        val a = abs(x)
        return if (a <= KNEE) x else sign(x) * (KNEE + (1 - KNEE) * tanh((a - KNEE) / (1 - KNEE)))
    }

    private companion object {
        const val TARGET = 0.18f   // ≈ -15 dBFS RMS
        const val GATE = 0.003f    // ≈ -50 dBFS: treat as silence, don't boost
        const val MIN_GAIN = 0.3f
        const val MAX_GAIN = 4f
        const val KNEE = 0.9f
    }
}
