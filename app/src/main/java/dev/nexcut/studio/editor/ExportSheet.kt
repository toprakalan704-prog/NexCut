package dev.nexcut.studio.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.nexcut.studio.*
import dev.nexcut.studio.ui.theme.*
import kotlin.math.roundToInt

/** Device- and clip-aware choices for the export sheet. Every "no" comes with a plain-language reason. */
internal class ExportChoices(private val probe: SourceProbe) {
    val facts = probe.facts

    fun supported(size: Int, fps: Double, hevc: Boolean): Boolean {
        val (w, h) = probe.outputSize(size)
        val mime = EncoderCaps.mime(hevc)
        return EncoderCaps.supports(
            mime,
            w,
            h,
            fps,
            bitrate = null,
            requireHardware = ExportPlan.requiresHardwareAcceleration(size, fps)
        )
    }

    val recommended: ExportSettings? = ExportPlan.recommend(facts, ::supported)

    fun gate(s: ExportSettings): ExportGate = EncoderCaps.gate(probe, s)

    fun presets(lengthMs: Long): List<ExportPreset> = EncoderCaps.presets(probe, lengthMs)

    fun sizeReason(size: Int, s: ExportSettings): String? =
        gate(s.copy(size = size)).reason

    fun fpsReason(fps: Int, s: ExportSettings): String? =
        gate(s.copy(fps = fps)).reason

    fun hevcReason(s: ExportSettings): String? =
        gate(s.copy(hevc = true)).reason

    fun bitrateOk(s: ExportSettings): Boolean = gate(s).supported

    fun summary(s: ExportSettings, lengthMs: Long): String {
        val (w, h) = probe.outputSize(s.size)
        return ExportPlan.summary(s, facts, w, h, lengthMs)
    }

    fun estimate(s: ExportSettings, lengthMs: Long) = ExportPlan.formatBytes(
        ExportPlan.estimateBytes(
            ExportPlan.bitrate(s.size, ExportPlan.outputFps(s, facts), s.hevc, s.quality),
            lengthMs
        )
    )

    fun dims(size: Int) = probe.outputSize(size).let { (w, h) -> "$w×$h" }
}

@Composable
internal fun ExportOptions(
    choices: ExportChoices,
    settings: ExportSettings,
    lengthMs: Long,
    enabled: Boolean,
    change: (ExportSettings) -> Unit,
    render: () -> Unit
) {
    val rec = choices.recommended
    val presets = remember(choices, lengthMs) { choices.presets(lengthMs) }
    val activeGate = remember(choices, settings) { choices.gate(settings) }
    val unavailablePresets = remember(presets) { presets.filter { !it.supported && it.reason != null } }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Recommended + Quick Presets card
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(SurfaceColor)
                .border(1.dp, Outline, RoundedCornerShape(18.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Export Presets",
                    Modifier.weight(1f).semantics { heading() },
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
                if (rec != null) {
                    Row(
                        Modifier.clip(RoundedCornerShape(10.dp))
                            .background(Accent)
                            .clickable(enabled = enabled) { change(rec) }
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Mark(Glyph.Star, 13, OnAccent)
                        Text("Recommended Settings", color = OnAccent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            if (rec != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Stat(ExportPlan.displayLabel(rec.size), choices.dims(rec.size), Modifier.weight(1f))
                    Stat(
                        "${ExportPlan.outputFps(rec, choices.facts).roundToInt()} fps",
                        if (rec.hevc) "HEVC" else "H.264",
                        Modifier.weight(1f)
                    )
                    Stat(choices.estimate(rec, lengthMs), "Up to", Modifier.weight(1f))
                }
            }

            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                presets.forEach { preset ->
                    val selected = preset.settings == settings
                    val chipShape = RoundedCornerShape(12.dp)
                    Row(
                        Modifier.clip(chipShape)
                            .background(
                                when {
                                    selected -> Accent
                                    preset.supported -> Raised
                                    else -> Background
                                }
                            )
                            .border(
                                1.dp,
                                if (selected) Accent else Outline,
                                chipShape
                            )
                            .clickable(enabled = enabled && preset.supported, role = Role.RadioButton) {
                                change(preset.settings)
                            }
                            .semantics {
                                this.selected = selected
                                if (!preset.supported) disabled()
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        if (selected) Mark(Glyph.Check, 14, OnAccent)
                        Text(
                            preset.label,
                            color = when {
                                selected -> OnAccent
                                preset.supported -> Ink
                                else -> Muted.copy(alpha = 0.45f)
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }

            if (unavailablePresets.isNotEmpty()) {
                Column(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Background)
                        .border(1.dp, Outline, RoundedCornerShape(12.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    unavailablePresets.forEach { gated ->
                        Text(
                            "${gated.label}: ${gated.reason}",
                            color = Muted,
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        )
                    }
                }
            }
        }

        // Resolution & Frame Rate One UI Card
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(SurfaceColor)
                .border(1.dp, Outline, RoundedCornerShape(18.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Section("Resolution & Frame Rate")
            Text("Resolution", color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            val sizeReasons = ExportPlan.sizes.mapNotNull { choices.sizeReason(it, settings) }
            ChoiceRow(ExportPlan.sizes.map { size ->
                Choice(
                    ExportPlan.displayLabel(size),
                    choices.dims(size),
                    settings.size == size,
                    enabled && choices.sizeReason(size, settings) == null
                ) { change(settings.copy(size = size)) }
            })
            sizeReasons.firstOrNull()?.let { Reason(it) }

            Text("Frame Rate", color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            val facts = choices.facts
            val fpsChoices = buildList {
                ExportPlan.frameRates.forEach { fps ->
                    val keepsSource = kotlin.math.abs(fps - facts.fps) < 0.6
                    val selected = if (keepsSource) settings.fps == null || settings.fps == fps else settings.fps == fps
                    add(
                        Choice(
                            "$fps fps",
                            null,
                            selected,
                            enabled && choices.fpsReason(fps, settings) == null
                        ) { change(settings.copy(fps = if (keepsSource) null else fps)) }
                    )
                }
                if (ExportPlan.needsOriginalChoice(facts)) {
                    add(
                        0,
                        Choice("Original", "%.0f fps".format(facts.fps), settings.fps == null, enabled) {
                            change(settings.copy(fps = null))
                        }
                    )
                }
            }
            ChoiceRow(fpsChoices)
            ExportPlan.frameRates.mapNotNull { choices.fpsReason(it, settings) }.firstOrNull()?.let { Reason(it) }
        }

        // Codec & Quality One UI Card
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(SurfaceColor)
                .border(1.dp, Outline, RoundedCornerShape(18.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Section("Format & Quality")
            val hevcReason = choices.hevcReason(settings)
            ChoiceRow(
                listOf(
                    Choice("H.264 · MP4", "Most compatible", !settings.hevc, enabled) {
                        change(settings.copy(hevc = false))
                    },
                    Choice("HEVC · MP4", "Smaller files", settings.hevc, enabled && hevcReason == null) {
                        change(settings.copy(hevc = true))
                    }
                )
            )
            Reason(hevcReason ?: "MP4 opens on phones, computers, and major platforms.")

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Quality", Modifier.weight(1f), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(
                    "${ExportPlan.qualityLabel(settings.quality)} · up to ${choices.estimate(settings, lengthMs)}",
                    color = Accent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Slider(
                settings.quality.toFloat(),
                { change(settings.copy(quality = it.roundToInt())) },
                enabled = enabled,
                valueRange = 0f..100f,
                modifier = Modifier.semantics { contentDescription = "Quality" }
            )
            Row {
                Text("Smaller file", Modifier.weight(1f), color = Muted, fontSize = 12.sp)
                Text("Higher quality", color = Muted, fontSize = 12.sp)
            }
            if (!activeGate.supported && activeGate.reason != null) {
                Reason(activeGate.reason!!)
            }
        }

        // Estimated File Size & Honest Copy Card (matching android-export.png)
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(SurfaceColor)
                .border(1.dp, Outline, RoundedCornerShape(18.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text("Estimated File Size", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text("~${choices.estimate(settings, lengthMs)}", fontWeight = FontWeight.ExtraBold, fontSize = 22.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Mark(Glyph.Video, 16, Accent)
                Text(
                    choices.summary(settings, lengthMs),
                    Modifier.padding(start = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    color = Muted,
                    fontSize = 12.sp
                )
            }
            FreeLine()
        }

        Button(
            render,
            enabled = enabled && activeGate.supported,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = OnAccent)
        ) {
            Text("Render preview", fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
    }
}

@Composable
internal fun FreeLine() {
    Row(
        Modifier.fillMaxWidth().padding(top = 2.dp),
        horizontalArrangement = Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Mark(Glyph.Check, 16, Mint)
        Text(
            "Free · No watermark · Export stays on your device",
            Modifier.padding(start = 6.dp),
            color = Muted,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

internal data class Choice(
    val label: String,
    val detail: String?,
    val selected: Boolean,
    val enabled: Boolean,
    val pick: () -> Unit
)

/** One row when every choice fits, otherwise wraps cleanly so labels never clip. */
@Composable
private fun ChoiceRow(choices: List<Choice>) = BoxWithConstraints {
    val gap = 8.dp
    val widest = with(LocalDensity.current) {
        choices.maxOf { c ->
            maxOf(
                14.sp.toDp() * (c.label.length * .62f),
                11.sp.toDp() * ((c.detail?.length ?: 0) * .62f)
            )
        }
    } + 14.dp
    val perRow = if (widest * choices.size + gap * (choices.size - 1) <= maxWidth) choices.size else (choices.size + 1) / 2
    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        choices.chunked(perRow).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                row.forEach { ChoiceCell(it, Modifier.weight(1f)) }
                repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun ChoiceCell(c: Choice, modifier: Modifier) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier.heightIn(min = 50.dp)
            .clip(shape)
            .background(if (c.selected) Accent else Background)
            .border(
                width = if (c.selected) 1.5.dp else 1.dp,
                color = if (c.selected) Accent else Outline,
                shape = shape
            )
            .clickable(enabled = c.enabled && !c.selected, role = Role.RadioButton, onClick = c.pick)
            .semantics {
                selected = c.selected
                if (!c.enabled) disabled()
            }
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        val tint = when {
            c.selected -> OnAccent
            c.enabled -> Ink
            else -> Muted.copy(alpha = .45f)
        }
        Text(c.label, color = tint, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1)
        c.detail?.let {
            Text(
                it,
                color = if (c.selected) OnAccent.copy(alpha = 0.85f) else if (c.enabled) Muted else Muted.copy(alpha = .4f),
                fontSize = 11.sp,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun Section(title: String, modifier: Modifier = Modifier) =
    Text(title, modifier.semantics { heading() }, fontWeight = FontWeight.Bold, fontSize = 16.sp)

@Composable
private fun Reason(text: String) =
    Text(text, color = Muted, fontSize = 12.sp, lineHeight = 16.sp)

@Composable
internal fun Stat(value: String, label: String, modifier: Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(12.dp))
            .background(Background)
            .border(1.dp, Outline, RoundedCornerShape(12.dp))
            .padding(horizontal = 8.dp, vertical = 9.dp)
    ) {
        Text(value, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1)
        Text(label, color = Muted, fontSize = 11.sp, maxLines = 1)
    }
}
