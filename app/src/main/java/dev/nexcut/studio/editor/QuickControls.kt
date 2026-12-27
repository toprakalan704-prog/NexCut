package dev.nexcut.studio.editor

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.nexcut.studio.*
import dev.nexcut.studio.ui.theme.*

@Composable
internal fun QuickControls(
    tool: Glyph,
    edit: Edit,
    change: (Edit) -> Unit,
    music: () -> Unit,
    speed: Float,
    updateSpeed: (Float) -> Unit,
    clip: Int = 0,
    done: () -> Unit
) {
    val trimmed = clip.coerceIn(0, edit.clips.lastIndex)
    val panelCtx = LocalEditorPanelContext.current
    Column(
        Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                when (tool) {
                    Glyph.Edit -> if (edit.clips.size > 1) "Trim clip ${trimmed + 1} of ${edit.clips.size}" else "Trim video"
                    Glyph.Speed -> "Speed"
                    Glyph.Mask -> "Mask, Blend & Transitions"
                    Glyph.Keyframe -> "Keyframes & Easing"
                    Glyph.Layers -> "Layers"
                    Glyph.Ratio -> "Canvas"
                    Glyph.Adjust -> "Color & Looks"
                    Glyph.Text -> "Text"
                    Glyph.Audio -> "Audio"
                    else -> tool.name
                },
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            TextButton(done) { Text("Done", color = Accent, fontWeight = FontWeight.SemiBold) }
        }
        when (tool) {
            Glyph.Edit -> {
                val part = edit.clips[trimmed]
                var range by remember(edit, trimmed) { mutableStateOf(part.start.toFloat()..part.end.toFloat()) }
                Text(
                    "${clockTime(range.start.toLong())} – ${clockTime(range.endInclusive.toLong())}",
                    fontWeight = FontWeight.Medium
                )
                RangeSlider(
                    range,
                    { range = it },
                    valueRange = 0f..edit.duration.toFloat(),
                    onValueChangeFinished = {
                        val a = range.start.toLong()
                        val b = range.endInclusive.toLong().coerceAtMost(edit.duration)
                        val next = edit.trimClip(trimmed, a, b)
                        if (next != null) change(next)
                        else range = part.start.toFloat()..part.end.toFloat()
                    }
                )
            }
            Glyph.Text -> TextPanel(edit, change)
            Glyph.Audio -> AudioPanel(edit, change, music)
            Glyph.Speed -> SpeedPanel(edit, trimmed, speed, updateSpeed, change)
            Glyph.Mask, Glyph.Transition -> MaskAndTransitionPanel(edit, trimmed, change)
            Glyph.Keyframe -> KeyframesPanel(
                edit = edit,
                change = change,
                positionMs = panelCtx.positionMs,
                seek = panelCtx.seekTo,
                snapEnabled = panelCtx.snapEnabled,
                onToggleSnap = panelCtx.toggleSnap
            )
            Glyph.Layers -> LayersPanel(
                edit = edit,
                change = change,
                positionMs = panelCtx.positionMs,
                seek = panelCtx.seekTo
            )
            Glyph.Ratio -> CanvasPanel(edit, change)
            Glyph.Adjust -> AdjustPanel(edit, change)
            else -> Unit
        }
    }
}
