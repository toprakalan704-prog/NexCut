package dev.nexcut.studio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

class SoundShaperTest {
    private val rate = 8000

    private fun tone(seconds: Int, amplitude: Float, channels: Int = 2) =
        FloatArray(rate * seconds * channels) { i -> amplitude * sin(2 * PI * 440 * (i / channels) / rate).toFloat() }

    private fun rms(x: FloatArray, from: Int, to: Int) = sqrt((from until to).sumOf { (x[it] * x[it]).toDouble() } / (to - from)).toFloat()

    private fun run(samples: FloatArray, fadeMs: Int, auto: Boolean, channels: Int = 2): FloatArray {
        val frames = samples.size / channels
        val shaper = SoundShaper(rate, channels, frames.toLong(), fadeMs, auto)
        // Feed in uneven chunks, like a real audio pipeline.
        var done = 0
        while (done < frames) {
            val n = minOf(777, frames - done)
            val chunk = samples.copyOfRange(done * channels, (done + n) * channels)
            shaper.process(chunk, n)
            chunk.copyInto(samples, done * channels)
            done += n
        }
        return samples
    }

    @Test fun fadesStartAndEndToSilence() {
        val out = run(tone(4, 0.5f), 1500, false)
        assertEquals(0f, out[0], 1e-6f)
        assertEquals(0f, out[out.size - 1], 1e-6f)
        val middle = rms(out, out.size / 2 - 2000, out.size / 2 + 2000)
        assertEquals(0.5f / sqrt(2f), middle, 0.01f)
        assertTrue(rms(out, 0, 2000) < middle / 4)
    }

    @Test fun autoLevelBoostsQuietAndTamesLoud() {
        val quiet = run(tone(6, 0.05f), 0, true)
        val loud = run(tone(6, 0.95f), 0, true)
        val q = rms(quiet, quiet.size - 8000, quiet.size)
        val l = rms(loud, loud.size - 8000, loud.size)
        assertTrue("quiet raised: $q", q > 0.12f)
        assertTrue("loud lowered: $l", l < 0.3f)
        assertTrue((quiet + loud).all { abs(it) <= 1f })
    }

    @Test fun silenceIsNotPumpedUp() {
        val hiss = run(tone(4, 0.001f), 0, true)
        assertTrue(hiss.all { abs(it) <= 0.0015f })
    }

    @Test fun inactiveShaperIsTransparent() {
        val input = tone(1, 0.7f, 1)
        assertTrue(input.contentEquals(run(input.copyOf(), 0, false, 1)))
        assertTrue(!SoundShaper(rate, 1, 10, 0, false).active)
    }

    @Test fun keyframedEnvelopeAutomatesGainAndLimitsPeaks() {
        val samples = tone(2, 0.8f, 2)
        val frames = samples.size / 2
        val track = KeyframeTrack(
            KeyframeProperty.Volume,
            listOf(Keyframe(0L, 0.25f), Keyframe(1000L, 1.5f))
        )
        val shaper = SoundShaper(rate, 2, frames.toLong(), 0, false) { f ->
            track.evaluate(f * 1000L / rate, 1f)
        }
        assertTrue(shaper.active)
        shaper.process(samples, frames)
        val earlyRms = rms(samples, 0, 2000)
        val lateRms = rms(samples, samples.size - 2000, samples.size)
        assertTrue("Late automated gain ($lateRms) must exceed early ($earlyRms)", lateRms > earlyRms * 2f)
        assertTrue(samples.all { abs(it) <= 1f })
    }
}
