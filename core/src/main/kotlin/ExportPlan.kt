package dev.nexcut.studio

import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.pow

/** What the user picked in the export sheet. [fps] null keeps the source frame rate. */
data class ExportSettings(val size: Int, val fps: Int?, val hevc: Boolean, val quality: Int) {
    init { require(size in ExportPlan.sizes && quality in 0..100 && (fps == null || fps in ExportPlan.frameRates)) }
}

/** Facts about the source clip and this device's encoders. */
data class SourceFacts(val shortSide: Int, val fps: Double)

/** What the export sheet needs to know about the source clip. */
data class SourceProbe(
    val width: Int,
    val height: Int,
    val facts: SourceFacts,
    val hasAudio: Boolean,
    val isHdr: Boolean = false
) {
    init { require(width > 0 && height > 0) }

    /** Output frame size for a target short side, keeping the source shape (even numbers for encoders). */
    fun outputSize(size: Int): Pair<Int, Int> {
        fun scaled(n: Int) = (n.toDouble() * size / minOf(width, height) / 2).roundToInt() * 2
        return scaled(width) to scaled(height)
    }
}

/** Outcome of gating one export combination against source facts and real hardware capabilities. */
data class ExportGate(val supported: Boolean, val reason: String?)

/** One evaluated preset option for the export UI. */
data class ExportPreset(
    val settings: ExportSettings,
    val label: String,
    val width: Int,
    val height: Int,
    val estimatedBytes: Long,
    val supported: Boolean,
    val reason: String?,
    val recommended: Boolean
)

object ExportPlan {
    val sizes = listOf(480, 720, 1080, 1440, 2160)
    val frameRates = listOf(24, 30, 60, 120)
    const val AUDIO_BPS = 192_000

    fun sizeLabel(size: Int) = if (size == 2160) "4K" else "${size}p"

    fun displayLabel(size: Int) = when (size) {
        1440 -> "2K"
        2160 -> "4K"
        else -> "${size}p"
    }

    /** High-resolution (4K) and high-frame-rate (>60 fps, including 2K @ 120 fps) require hardware encoders. */
    fun requiresHardwareAcceleration(size: Int, fps: Double): Boolean = size >= 2160 || fps > 60.0

    fun requiresHardwareDimensions(width: Int, height: Int, fps: Double): Boolean =
        minOf(width, height) >= 2160 || fps > 60.0

    /** Encoded frame rate: the requested rate, never above the source (frames are dropped, not invented). */
    fun outputFps(settings: ExportSettings, source: SourceFacts): Double =
        settings.fps?.toDouble()?.coerceAtMost(source.fps) ?: source.fps

    /** A frame rate option is usable only if it doesn't exceed the source. */
    fun fpsAllowedBySource(fps: Int, source: SourceFacts) = fps <= source.fps + 0.5

    /** The source rate gets its own choice when it isn't close to 24/30/60/120 (for example 25 or 50 fps). */
    fun needsOriginalChoice(source: SourceFacts) = frameRates.none { kotlin.math.abs(it - source.fps) < 0.6 }

    /**
     * Video bitrate in bits per second. Quality 0..100 moves geometrically between a small-file and a
     * high-quality rate for the resolution (H.264 at 30 fps), scaled for frame rate and codec.
     */
    fun bitrate(size: Int, fps: Double, hevc: Boolean, quality: Int): Int {
        val (low, high) = when (size) {
            480 -> 1.5 to 5.0
            720 -> 3.0 to 10.0
            1080 -> 6.0 to 24.0
            1440 -> 11.0 to 44.0
            2160 -> 20.0 to 80.0
            else -> error("Unknown size $size")
        }
        val q = quality.coerceIn(0, 100) / 100.0
        val mbps = low * (high / low).pow(q) * fpsFactor(fps) * (if (hevc) 0.65 else 1.0)
        return ((mbps * 10).roundToInt() * 100_000).coerceAtLeast(500_000)
    }

    private fun fpsFactor(fps: Double) = when {
        fps <= 25 -> 0.85
        fps <= 31 -> 1.0
        fps <= 61 -> 1.5
        else -> 2.2
    }

    /** Expected file size: (video + audio bitrate) × duration. */
    fun estimateBytes(videoBps: Int, lengthMs: Long): Long = ((videoBps + AUDIO_BPS).toDouble() * lengthMs / 8000).roundToLong()

    fun formatBytes(bytes: Long): String = when {
        bytes >= 1_000_000_000 -> "%.1f GB".format(java.util.Locale.US, bytes / 1e9)
        bytes >= 10_000_000 -> "${(bytes / 1e6).roundToInt()} MB"
        bytes >= 1_000_000 -> "%.1f MB".format(java.util.Locale.US, bytes / 1e6)
        else -> "${(bytes / 1000).coerceAtLeast(1)} KB"
    }

    fun qualityLabel(quality: Int) = when {
        quality < 34 -> "Smaller file"
        quality < 67 -> "Balanced"
        else -> "High quality"
    }

    /** The one-line summary, always derived from the current selection. */
    fun summary(settings: ExportSettings, source: SourceFacts, width: Int, height: Int, lengthMs: Long): String {
        val fps = outputFps(settings, source)
        val rate = bitrate(settings.size, fps, settings.hevc, settings.quality)
        val fpsText = if (kotlin.math.abs(fps - fps.roundToInt()) < 0.05) "${fps.roundToInt()}" else "%.2f".format(java.util.Locale.US, fps)
        return "$width×$height · $fpsText fps · MP4 · ${if (settings.hevc) "HEVC" else "H.264"} · " +
            "up to ${formatBytes(estimateBytes(rate, lengthMs))}"
    }

    /**
     * Evaluates [settings] against [probe] and hardware/encoder capabilities [supports], returning
     * a plain-language reason whenever an option is unavailable on this device or source clip.
     */
    fun gate(
        settings: ExportSettings,
        probe: SourceProbe,
        supports: (mime: String, width: Int, height: Int, fps: Double, bitrate: Int?, requireHardware: Boolean) -> Boolean
    ): ExportGate {
        if (settings.fps != null && !fpsAllowedBySource(settings.fps, probe.facts)) {
            return ExportGate(false, "${settings.fps} fps: your clip is ${probe.facts.fps.roundToInt()} fps, so it can't be raised.")
        }
        val (w, h) = probe.outputSize(settings.size)
        val fps = outputFps(settings, probe.facts)
        val mime = if (settings.hevc) "video/hevc" else "video/avc"
        val codecName = if (settings.hevc) "HEVC" else "H.264"
        val requireHw = requiresHardwareAcceleration(settings.size, fps)
        if (!supports(mime, w, h, fps, null, requireHw)) {
            val reason = when {
                settings.size == 1440 && fps > 60.0 ->
                    "2K (1440p) at ${fps.roundToInt()} fps isn't supported by this device's $codecName hardware encoder."
                settings.size >= 2160 && fps > 30.0 ->
                    "4K at ${fps.roundToInt()} fps isn't supported by this device's $codecName hardware encoder."
                settings.size >= 2160 ->
                    "4K isn't supported by this device's $codecName hardware encoder."
                fps > 60.0 ->
                    "${fps.roundToInt()} fps at ${sizeLabel(settings.size)} isn't supported by this device's $codecName hardware encoder."
                else ->
                    "${sizeLabel(settings.size)} at ${fps.roundToInt()} fps isn't supported by this device's $codecName encoder."
            }
            return ExportGate(false, reason)
        }
        val rate = bitrate(settings.size, fps, settings.hevc, settings.quality)
        if (!supports(mime, w, h, fps, rate, requireHw)) {
            return ExportGate(false, "This quality bitrate (${rate / 1_000_000} Mbps) exceeds what this device's $codecName encoder accepts. Lower the quality slider.")
        }
        return ExportGate(true, null)
    }

    /**
     * Default choice: H.264 for compatibility, up to 1080p and 60 fps, never above the source,
     * and only combinations [supported] says this device can encode. Falls back to HEVC if H.264 is unavailable.
     */
    fun recommend(source: SourceFacts, supported: (size: Int, fps: Double, hevc: Boolean) -> Boolean): ExportSettings? {
        val fpsOptions = buildList { if (source.fps <= 60.5) add(null); addAll(listOf(60, 30, 24)) }
            .filter { it == null || fpsAllowedBySource(it, source) }
        val candidateSizes = sizes.filter { it <= 1080 && it <= maxOf(480, source.shortSide) }.reversed()
        for (hevc in listOf(false, true)) {
            for (size in candidateSizes) {
                for (fps in fpsOptions) {
                    val choice = ExportSettings(size, fps, hevc, 60)
                    if (supported(size, outputFps(choice, source), hevc)) return choice
                }
            }
        }
        return null
    }

    /** Evaluates standard export presets (including 2K @ 120 fps and 4K @ 60 fps) with honest device gating. */
    fun presets(
        probe: SourceProbe,
        lengthMs: Long,
        supports: (mime: String, width: Int, height: Int, fps: Double, bitrate: Int?, requireHardware: Boolean) -> Boolean
    ): List<ExportPreset> {
        val rec = recommend(probe.facts) { size, fps, hevc ->
            val (w, h) = probe.outputSize(size)
            val mime = if (hevc) "video/hevc" else "video/avc"
            val rate = bitrate(size, fps, hevc, 60)
            supports(mime, w, h, fps, rate, requiresHardwareAcceleration(size, fps))
        }
        val candidates = listOf(
            ExportSettings(720, 30, false, 60) to "720p · 30 fps",
            ExportSettings(1080, 30, false, 60) to "1080p · 30 fps",
            ExportSettings(1080, 60, false, 60) to "1080p · 60 fps",
            ExportSettings(1440, 120, true, 70) to "2K · 120 fps",
            ExportSettings(2160, 60, true, 75) to "4K · 60 fps"
        )
        return candidates.map { (settings, label) ->
            val (w, h) = probe.outputSize(settings.size)
            val fps = outputFps(settings, probe.facts)
            val rate = bitrate(settings.size, fps, settings.hevc, settings.quality)
            val gated = gate(settings, probe, supports)
            ExportPreset(
                settings = settings,
                label = label,
                width = w,
                height = h,
                estimatedBytes = estimateBytes(rate, lengthMs),
                supported = gated.supported,
                reason = gated.reason,
                recommended = settings == rec
            )
        }
    }
}
