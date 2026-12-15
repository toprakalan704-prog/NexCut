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
                          done: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(when(tool) {
                Glyph.Edit -> "Trim video"
                Glyph.Speed -> "Playback speed"
                Glyph.Ratio -> "Preview size"
                else -> tool.name
            }, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            TextButton(done) { Text("Done") }
        }
        when (tool) {
            Glyph.Edit -> {
                var range by remember(edit) { mutableStateOf(edit.start.toFloat()..edit.end.toFloat()) }
                Text("${clockTime(range.start.toLong())} – ${clockTime(range.endInclusive.toLong())}")
                RangeSlider(range, { range = it }, valueRange = 0f..edit.duration.toFloat(),
                    onValueChangeFinished = {
                        val a = range.start.toLong()
                        val b = range.endInclusive.toLong().coerceAtMost(edit.duration)
                        if (b > a) change(edit.copy(start = a, end = b))
                        else range = edit.start.toFloat()..edit.end.toFloat()
                    })
            }
            Glyph.Text -> OutlinedTextField(edit.title, { if (it.length <= 120) change(edit.copy(title = it)) },
                label = { Text("Title") }, modifier = Modifier.fillMaxWidth())
            Glyph.Audio -> {
                OutlinedButton(music) { Text(if (edit.audio == null) "Add music" else "Replace music") }
                Text("Original video sound · ${edit.videoGain}%")
                Slider(edit.videoGain.toFloat(), { change(edit.copy(videoGain = it.toInt())) }, valueRange = 0f..100f)
                if (edit.audio != null) {
                    Text("Music · ${edit.audioGain}%")
                    Slider(edit.audioGain.toFloat(), { change(edit.copy(audioGain = it.toInt())) }, valueRange = 0f..100f)
                    TextButton({ change(edit.copy(audio = null)) }) { Text("Remove music") }
                    TextButton({ change(edit.copy(videoGain = 0)) }) { Text("Mute original sound") }
                }
            }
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
