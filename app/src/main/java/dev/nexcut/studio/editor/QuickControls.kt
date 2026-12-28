package dev.nexcut.studio.editor

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.nexcut.studio.*
import dev.nexcut.studio.ui.theme.*
import kotlin.math.roundToInt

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
        Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                when (tool) {
                    Glyph.Edit -> if (edit.clips.size > 1) "Clip ${trimmed + 1} Trim & Transform" else "Trim & Transform"
                    Glyph.Speed -> "Speed & Curve"
                    Glyph.Mask -> "Mask"
                    Glyph.Blend -> "Blend Mode"
                    Glyph.Transition -> "Cut Transition"
                    Glyph.Chroma -> "Chroma Key"
                    Glyph.Keyframe -> "Keyframes & Easing Curve"
                    Glyph.Layers -> "Overlay Layers"
                    Glyph.Sticker -> "Stickers"
                    Glyph.Effects -> "Effects"
                    Glyph.Ratio -> "Canvas"
                    Glyph.Adjust -> "Filters & Adjust"
                    Glyph.Text -> "Text & Motion"
                    Glyph.Audio -> "Audio, Fades & Beats"
                    else -> tool.name
                },
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            TextButton(done, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)) {
                Text("Done", color = Accent, fontWeight = FontWeight.Bold)
            }
        }
        when (tool) {
            Glyph.Edit -> {
                val part = edit.clips[trimmed]
                val clipLimit = part.effectiveSourceDuration(edit)
                var range by remember(edit, trimmed) { mutableStateOf(part.start.toFloat()..part.end.toFloat()) }
                Text(
                    "${clockTime(range.start.toLong())} – ${clockTime(range.endInclusive.toLong())}",
                    color = Muted,
                    fontWeight = FontWeight.SemiBold
                )
                RangeSlider(
                    range,
                    { range = it },
                    valueRange = 0f..clipLimit.toFloat(),
                    onValueChangeFinished = {
                        val a = range.start.toLong()
                        val b = range.endInclusive.toLong().coerceAtMost(clipLimit)
                        val next = edit.trimClip(trimmed, a, b)
                        if (next != null) change(next)
                        else range = part.start.toFloat()..part.end.toFloat()
                    }
                )
                // Direct keyframeable transform sliders right in Clip Edit (each with its own diamond button!)
                KeyframedSliderRow(
                    label = "Scale",
                    property = KeyframeProperty.Scale,
                    edit = edit,
                    value = 1f,
                    range = 0.2f..2.5f,
                    format = { "${(it * 100).roundToInt()}%" },
                    change = change,
                    onBaseChange = { v ->
                        val t = panelCtx.positionMs().coerceIn(0L, edit.effectiveLength)
                        change(edit.withKeyframe(KeyframeProperty.Scale, Keyframe(t, v, EasingType.EaseInOut)))
                    }
                )
                KeyframedSliderRow(
                    label = "Rotation",
                    property = KeyframeProperty.Rotation,
                    edit = edit,
                    value = 0f,
                    range = -180f..180f,
                    format = { "${it.roundToInt()}°" },
                    change = change,
                    onBaseChange = { v ->
                        val t = panelCtx.positionMs().coerceIn(0L, edit.effectiveLength)
                        change(edit.withKeyframe(KeyframeProperty.Rotation, Keyframe(t, v, EasingType.EaseInOut)))
                    }
                )
                KeyframedSliderRow(
                    label = "Opacity",
                    property = KeyframeProperty.Opacity,
                    edit = edit,
                    value = 1f,
                    range = 0f..1f,
                    format = { "${(it * 100).roundToInt()}%" },
                    change = change,
                    onBaseChange = { v ->
                        val t = panelCtx.positionMs().coerceIn(0L, edit.effectiveLength)
                        change(edit.withKeyframe(KeyframeProperty.Opacity, Keyframe(t, v, EasingType.EaseInOut)))
                    }
                )
            }
            Glyph.Text -> TextPanel(edit, change)
            Glyph.Sticker -> StickersPanel(edit, change)
            Glyph.Effects -> EffectsPanel(edit, change)
            Glyph.Chroma -> ChromaKeyPanel(edit, change)
            Glyph.Audio -> AudioPanel(edit, change, music)
            Glyph.Speed -> SpeedPanel(edit, trimmed, speed, updateSpeed, change)
            Glyph.Mask, Glyph.Blend, Glyph.Transition -> MaskAndTransitionPanel(edit, trimmed, change, tool)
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
