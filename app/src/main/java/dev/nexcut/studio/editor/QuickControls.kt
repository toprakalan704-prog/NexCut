package dev.nexcut.studio.editor

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.nexcut.studio.*
import dev.nexcut.studio.ui.theme.*

@Composable
internal fun QuickControls(tool: Glyph, edit: Edit, change: (Edit) -> Unit, music: () -> Unit,
                          speed: Float, updateSpeed: (Float) -> Unit, fill: Boolean, fit: () -> Unit,
                          clip: Int = 0, done: () -> Unit) {
    val trimmed = clip.coerceIn(0, edit.clips.lastIndex)
    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(when(tool) {
                Glyph.Edit -> if (edit.clips.size > 1) "Trim clip ${trimmed + 1} of ${edit.clips.size}" else "Trim video"
                Glyph.Speed -> "Playback speed"
                Glyph.Ratio -> "Preview size"
                Glyph.Text -> "Text"
                Glyph.Audio -> "Audio"
                else -> tool.name
            }, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            TextButton(done) { Text("Done") }
        }
        when (tool) {
            Glyph.Edit -> {
                val part = edit.clips[trimmed]
                var range by remember(edit, trimmed) { mutableStateOf(part.start.toFloat()..part.end.toFloat()) }
                Text("${clockTime(range.start.toLong())} – ${clockTime(range.endInclusive.toLong())}")
                RangeSlider(range, { range = it }, valueRange = 0f..edit.duration.toFloat(),
                    onValueChangeFinished = {
                        val a = range.start.toLong()
                        val b = range.endInclusive.toLong().coerceAtMost(edit.duration)
                        val next = edit.trimClip(trimmed, a, b)
                        if (next != null) change(next)
                        else range = part.start.toFloat()..part.end.toFloat()
                    })
            }
            Glyph.Text -> TextPanel(edit, change)
            Glyph.Audio -> AudioPanel(edit, change, music)
            Glyph.Speed -> {
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    listOf(.5f, 1f, 1.5f, 2f).forEach { value ->
                        FilterChip(speed == value, { updateSpeed(value) },
                            { Text(value.toString().removeSuffix(".0")+"x") }, Modifier.padding(end = 6.dp),
                            colors = FilterChipDefaults.filterChipColors(selectedLabelColor = Primary, selectedContainerColor = Primary.copy(alpha = .12f)),
                            leadingIcon = if (value == speed) {{ Mark(Glyph.Check, 16, Primary) }} else null)
                    }
                }
                Text("Changes playback only.")
            }
            Glyph.Ratio -> {
                Text("16:9 preview · Export keeps your video’s original shape.")
                OutlinedButton(fit) { Text(if (fill) "Fit video" else "Fill preview") }
            }
            else -> Unit
        }
    }
}
