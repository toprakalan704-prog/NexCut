package dev.nexcut.studio.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.nexcut.studio.*
import dev.nexcut.studio.ui.theme.*
import kotlin.math.roundToInt

/** Device- and clip-aware choices for the export sheet. Every "no" comes with a reason. */
internal class ExportChoices(private val probe: SourceProbe) {
    val facts = probe.facts

    fun supported(size: Int, fps: Double, hevc: Boolean): Boolean {
        val (w, h) = probe.outputSize(size)
        return EncoderCaps.supports(EncoderCaps.mime(hevc), w, h, fps)
    }

    val recommended: ExportSettings? = ExportPlan.recommend(facts, ::supported)

    fun sizeReason(size: Int, s: ExportSettings): String? =
        if (supported(size, ExportPlan.outputFps(s.copy(size = size), facts), s.hevc)) null
        else "${ExportPlan.sizeLabel(size)} at this frame rate isn't supported by this phone's ${if (s.hevc) "HEVC" else "H.264"} encoder."

    fun fpsReason(fps: Int, s: ExportSettings): String? = when {
        !ExportPlan.fpsAllowedBySource(fps, facts) -> "$fps fps: your clip is ${facts.fps.roundToInt()} fps, so it can't be raised."
        !supported(s.size, fps.toDouble().coerceAtMost(facts.fps), s.hevc) -> "$fps fps at ${ExportPlan.sizeLabel(s.size)} isn't supported by this phone's encoder."
        else -> null
    }

    fun hevcReason(s: ExportSettings): String? =
        if (supported(s.size, ExportPlan.outputFps(s, facts), true)) null
        else "HEVC isn't available for ${ExportPlan.sizeLabel(s.size)} on this phone."

    fun bitrateOk(s: ExportSettings): Boolean {
        val (w, h) = probe.outputSize(s.size)
        val fps = ExportPlan.outputFps(s, facts)
        return EncoderCaps.supports(EncoderCaps.mime(s.hevc), w, h, fps, ExportPlan.bitrate(s.size, fps, s.hevc, s.quality))
    }

    fun summary(s: ExportSettings, lengthMs: Long): String {
        val (w, h) = probe.outputSize(s.size)
        return ExportPlan.summary(s, facts, w, h, lengthMs)
    }

    fun estimate(s: ExportSettings, lengthMs: Long) = ExportPlan.formatBytes(ExportPlan.estimateBytes(
        ExportPlan.bitrate(s.size, ExportPlan.outputFps(s, facts), s.hevc, s.quality), lengthMs))

    fun dims(size: Int) = probe.outputSize(size).let { (w, h) -> "$w×$h" }
}

@Composable
internal fun ExportOptions(choices: ExportChoices, settings: ExportSettings, lengthMs: Long, enabled: Boolean,
                           change: (ExportSettings) -> Unit, render: () -> Unit) {
    val rec = choices.recommended
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (rec != null) {
            val active = rec == settings
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                .background(NavyDeep).border(1.dp, Accent.copy(alpha = .45f), RoundedCornerShape(16.dp)).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Mark(Glyph.Star, 20, Accent)
                    Text("Recommended for you", Modifier.padding(start = 8.dp).weight(1f), color = Mint, fontWeight = FontWeight.Bold)
                    if (active) Mark(Glyph.Check, 20, Accent)
                    else TextButton({ change(rec) }, enabled = enabled) { Text("Use") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Stat(ExportPlan.sizeLabel(rec.size), choices.dims(rec.size), Modifier.weight(1f))
                    Stat("${ExportPlan.outputFps(rec, choices.facts).roundToInt()} fps", "H.264", Modifier.weight(1f))
                    Stat(choices.estimate(rec, lengthMs), "At most", Modifier.weight(1f))
                }
                Text("Picked from your clip and this phone's encoder. Plays almost everywhere.", color = Muted, fontSize = 13.sp)
            }
        }

        Section("Resolution")
        val sizeReasons = ExportPlan.sizes.mapNotNull { choices.sizeReason(it, settings) }
        ChoiceRow(ExportPlan.sizes.map { size ->
            Choice(ExportPlan.sizeLabel(size), choices.dims(size), settings.size == size,
                enabled && choices.sizeReason(size, settings) == null) { change(settings.copy(size = size)) }
        })
        sizeReasons.firstOrNull()?.let { Reason(it) }

        Section("Frame rate")
        val facts = choices.facts
        val fpsChoices = buildList {
            ExportPlan.frameRates.forEach { fps ->
                val keepsSource = kotlin.math.abs(fps - facts.fps) < 0.6
                val selected = if (keepsSource) settings.fps == null || settings.fps == fps else settings.fps == fps
                add(Choice("$fps fps", null, selected, enabled && choices.fpsReason(fps, settings) == null) {
                    change(settings.copy(fps = if (keepsSource) null else fps))
                })
            }
            if (ExportPlan.needsOriginalChoice(facts))
                add(0, Choice("Original", "%.0f fps".format(facts.fps), settings.fps == null, enabled) { change(settings.copy(fps = null)) })
        }
        ChoiceRow(fpsChoices)
        ExportPlan.frameRates.mapNotNull { choices.fpsReason(it, settings) }.firstOrNull()?.let { Reason(it) }

        Section("Container")
        ChoiceRow(listOf(Choice("MP4", null, true, enabled) {}))
        Reason("MP4 opens on phones, computers and every major site.")

        Section("Codec")
        val hevcReason = choices.hevcReason(settings)
        ChoiceRow(listOf(
            Choice("H.264", "Most compatible", !settings.hevc, enabled) { change(settings.copy(hevc = false)) },
            Choice("HEVC", "Smaller files", settings.hevc, enabled && hevcReason == null) { change(settings.copy(hevc = true)) }
        ))
        Reason(hevcReason ?: "HEVC makes files about a third smaller but may not play on older devices.")

        Row(verticalAlignment = Alignment.CenterVertically) {
            Section("Quality", Modifier.weight(1f))
            Text("${ExportPlan.qualityLabel(settings.quality)} · up to ${choices.estimate(settings, lengthMs)}", color = Mint, fontSize = 14.sp)
        }
        Slider(settings.quality.toFloat(), { change(settings.copy(quality = it.roundToInt())) }, enabled = enabled,
            valueRange = 0f..100f, modifier = Modifier.semantics { contentDescription = "Quality" })
        Row { Text("Smaller file", Modifier.weight(1f), color = Muted, fontSize = 13.sp); Text("Higher quality", color = Muted, fontSize = 13.sp) }
        if (!choices.bitrateOk(settings)) Reason("This quality is above what the encoder accepts here. Move the slider left.")

        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Background)
            .border(1.dp, Outline, RoundedCornerShape(12.dp)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Mark(Glyph.Video, 20, Accent)
            Text(choices.summary(settings, lengthMs), Modifier.padding(start = 10.dp).semantics { liveRegion = LiveRegionMode.Polite }, fontSize = 14.sp)
        }
        Button(render, enabled = enabled && choices.bitrateOk(settings), modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = OnAccent)) {
            Text("Render preview", fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
        FreeLine()
    }
}

@Composable
internal fun FreeLine() {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Mark(Glyph.Check, 16, Mint)
        Text("No watermark · every size free", Modifier.padding(start = 6.dp), color = Muted, fontSize = 13.sp)
    }
}

internal data class Choice(val label: String, val detail: String?, val selected: Boolean, val enabled: Boolean, val pick: () -> Unit)

/** One row when every choice fits, otherwise two rows, so sizes like 1080×1920 are never cut off. */
@Composable
private fun ChoiceRow(choices: List<Choice>) = BoxWithConstraints {
    val gap = 8.dp
    val widest = with(LocalDensity.current) { choices.maxOf { c ->
        maxOf(15.sp.toDp() * (c.label.length * .62f), 11.sp.toDp() * ((c.detail?.length ?: 0) * .62f)) } } + 12.dp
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
    val shape = RoundedCornerShape(12.dp)
    Column(modifier.heightIn(min = 52.dp).clip(shape)
        .background(if (c.selected) NavyDeep else Background)
        .border(if (c.selected) 2.dp else 1.dp, if (c.selected) Accent else Outline, shape)
        .clickable(enabled = c.enabled && !c.selected, role = Role.RadioButton, onClick = c.pick)
        .semantics { selected = c.selected; if (!c.enabled) disabled() }
        .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        val tint = if (c.enabled || c.selected) Ink else Muted.copy(alpha = .45f)
        Text(c.label, color = tint, fontWeight = FontWeight.Medium, fontSize = 15.sp, maxLines = 1)
        c.detail?.let { Text(it, color = if (c.enabled || c.selected) Muted else Muted.copy(alpha = .4f), fontSize = 11.sp, maxLines = 1) }
    }
}

@Composable
private fun Section(title: String, modifier: Modifier = Modifier) =
    Text(title, modifier.semantics { heading() }, fontWeight = FontWeight.Bold, fontSize = 16.sp)

@Composable
private fun Reason(text: String) = Text(text, color = Muted, fontSize = 13.sp, lineHeight = 17.sp)

@Composable
internal fun Stat(value: String, label: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(10.dp)).background(Background).padding(horizontal = 7.dp, vertical = 9.dp)) {
        Text(value, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1)
        Text(label, color = Muted, fontSize = 11.sp, maxLines = 1)
    }
}
