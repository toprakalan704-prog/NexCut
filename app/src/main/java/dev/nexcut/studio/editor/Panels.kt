package dev.nexcut.studio.editor

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.nexcut.studio.*
import dev.nexcut.studio.ui.theme.*

private val colorNames = listOf("White", "Lavender", "Blue", "Pink", "Mint", "Amber")
private val positionNames = listOf("Top left", "Top", "Top right", "Left", "Center", "Right",
    "Bottom left", "Bottom", "Bottom right")

@Composable
internal fun TextPanel(edit: Edit, change: (Edit) -> Unit) {
    OutlinedTextField(edit.title, { if (it.length <= 120) change(edit.copy(title = it)) },
        label = { Text("Title") }, modifier = Modifier.fillMaxWidth())
    PanelLabel("Style")
    ChipRow(TitleStyle.entries, edit.titleStyle, { it.name }) { change(edit.copy(titleStyle = it)) }
    PanelLabel("Color")
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        titleColors.forEachIndexed { i, argb ->
            val chosen = edit.titleColor == argb
            Box(Modifier.size(44.dp).clip(CircleShape)
                .selectable(chosen, role = Role.RadioButton) { change(edit.copy(titleColor = argb)) }
                .semantics { contentDescription = colorNames[i] }, contentAlignment = Alignment.Center) {
                Box(Modifier.size(30.dp).clip(CircleShape).background(Color(argb))
                    .border(if (chosen) 3.dp else 1.dp, if (chosen) Accent else Outline, CircleShape))
            }
        }
    }
    PanelLabel("Position")
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (row in 0..2) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (col in 0..2) {
                val p = row * 3 + col
                val chosen = edit.titlePosition == p
                Box(Modifier.size(width = 52.dp, height = 34.dp).clip(RoundedCornerShape(6.dp))
                    .background(if (chosen) Accent.copy(alpha = .22f) else SurfaceColor)
                    .border(1.dp, if (chosen) Accent else Outline, RoundedCornerShape(6.dp))
                    .selectable(chosen, role = Role.RadioButton) { change(edit.copy(titlePosition = p)) }
                    .semantics { contentDescription = positionNames[p] },
                    contentAlignment = BiasAlignment(col - 1f, row - 1f)) {
                    Box(Modifier.padding(6.dp).size(width = 16.dp, height = 4.dp).clip(RoundedCornerShape(2.dp))
                        .background(if (chosen) Accent else Muted))
                }
            }
        }
    }
    PanelLabel("Animation")
    ChipRow(TitleAnimation.entries, edit.titleAnimation, { it.name }) { change(edit.copy(titleAnimation = it)) }
    Text("The preview shows the title exactly as it will be exported.", color = Muted, fontSize = 13.sp)
}

@Composable
internal fun AudioPanel(edit: Edit, change: (Edit) -> Unit, music: () -> Unit) {
    OutlinedButton(music) { Text(if (edit.audio == null) "Add music" else "Replace music") }
    Text("Original video sound · ${edit.videoGain}%")
    Slider(edit.videoGain.toFloat(), { change(edit.copy(videoGain = it.toInt())) }, valueRange = 0f..100f)
    if (edit.audio != null) {
        Text("Music · ${edit.audioGain}%")
        Slider(edit.audioGain.toFloat(), { change(edit.copy(audioGain = it.toInt())) }, valueRange = 0f..100f)
        Row {
            TextButton({ change(edit.copy(audio = null)) }) { Text("Remove music") }
            TextButton({ change(edit.copy(videoGain = 0)) }) { Text("Mute original sound") }
        }
    }
    PanelLabel("Fade in and out")
    ChipRow(fadeChoices, edit.fadeMs, { if (it == 0) "Off" else "${it / 1000f}".removeSuffix(".0") + "s" }) {
        change(edit.copy(fadeMs = it))
    }
    Row(Modifier.fillMaxWidth().toggleable(edit.autoLevel, role = Role.Switch, onValueChange = { change(edit.copy(autoLevel = it)) })
        .padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Auto Level")
            Text("Evens out quiet and loud parts of the mix.", color = Muted, fontSize = 13.sp)
        }
        Switch(edit.autoLevel, null)
    }
    Text("Fade and Auto Level are applied when you export.", color = Muted, fontSize = 13.sp)
}

/** Shape of the exported video. The preview frame changes with it. */
@Composable
internal fun CanvasPanel(edit: Edit, change: (Edit) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // "Canvas" alone would be Compose's drawing composable here.
        dev.nexcut.studio.Canvas.entries.forEach { item ->
            val on = edit.canvas == item
            Column(Modifier.width(72.dp).clip(RoundedCornerShape(12.dp)).background(if (on) NavyDeep else SurfaceColor)
                .border(if (on) 2.dp else 1.dp, if (on) Accent else Outline, RoundedCornerShape(12.dp))
                .selectable(on, role = Role.RadioButton) { change(edit.copy(canvas = item)) }.padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val shape = item.ratio ?: 1.5f
                Box(Modifier.height(28.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(if (shape >= 1f) 32.dp else 28.dp * shape, if (shape >= 1f) 32.dp / shape else 28.dp)
                        .border(2.dp, if (on) Accent else Muted, RoundedCornerShape(3.dp)))
                }
                Text(item.label, fontSize = 12.sp, color = if (on) Accent else Ink)
            }
        }
    }
    if (edit.canvas.ratio != null) Row(Modifier.fillMaxWidth()
        .toggleable(edit.fillCanvas, role = Role.Switch, onValueChange = { change(edit.copy(fillCanvas = it)) })
        .padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Fill the frame")
            Text(if (edit.fillCanvas) "Crops the edges of your video." else "Shows the whole video with black bars.", color = Muted, fontSize = 13.sp)
        }
        Switch(edit.fillCanvas, null)
    } else Text("The export keeps your video's own shape.", color = Muted, fontSize = 13.sp)
}

/** Looks and sliders. The preview and the export use the same color math. */
@Composable
internal fun AdjustPanel(edit: Edit, change: (Edit) -> Unit) {
    PanelLabel("Look")
    ChipRow(Look.entries, edit.look, { it.name }) { change(edit.copy(look = it)) }
    Amount("Brightness", edit.brightness) { change(edit.copy(brightness = it)) }
    Amount("Contrast", edit.contrast) { change(edit.copy(contrast = it)) }
    Amount("Saturation", edit.saturation) { change(edit.copy(saturation = it)) }
    if (!ColorMath.isNeutral(edit)) TextButton({ change(edit.copy(look = Look.None, brightness = 0, contrast = 0, saturation = 0)) }) {
        Text("Reset color")
    }
}

@Composable
private fun Amount(label: String, value: Int, change: (Int) -> Unit) {
    // The columns grow with this text's own size (Android scales big sizes less than small ones), so "Brightness" stays on one line.
    val (name, number) = with(androidx.compose.ui.platform.LocalDensity.current) { 13.sp.toDp().let { (it * 5.9f).coerceAtLeast(84.dp) to (it * 3f).coerceAtLeast(44.dp) } }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(name), fontSize = 13.sp, maxLines = 1)
        Slider(value.toFloat(), { change(it.toInt()) }, Modifier.weight(1f).semantics { contentDescription = label }, valueRange = -100f..100f)
        Text(if (value > 0) "+$value" else "$value", Modifier.width(number), color = if (value == 0) Muted else Accent, fontSize = 13.sp,
            textAlign = androidx.compose.ui.text.style.TextAlign.End)
    }
}

@Composable
private fun PanelLabel(text: String) {
    Text(text, Modifier.padding(top = 6.dp).semantics { heading() }, color = Muted, fontSize = 13.sp)
}

@Composable
private fun <T> ChipRow(items: List<T>, chosen: T, label: (T) -> String, pick: (T) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEach { item ->
            val on = item == chosen
            FilterChip(on, { pick(item) }, { Text(label(item)) },
                colors = FilterChipDefaults.filterChipColors(selectedLabelColor = Accent,
                    selectedContainerColor = Accent.copy(alpha = .12f)),
                leadingIcon = if (on) {{ Mark(Glyph.Check, 16, Accent) }} else null)
        }
    }
}

/** Draws the title with the export renderer so the preview matches the exported file. */
@Composable
internal fun TitlePreview(edit: Edit, position: () -> Long) {
    val context = LocalContext.current
    val art = remember(context) { TitleArt(context.applicationContext) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        if (w <= 0 || h <= 0) return@BoxWithConstraints
        // Recomposes only when the visible frame changes, i.e. during the intro animation.
        val frame by remember(position, edit.titleAnimation, edit.title.length) {
            derivedStateOf { TitleMotion.at(edit.titleAnimation, edit.title.length, position().coerceAtLeast(0)) }
        }
        val image = remember(edit.title, edit.titleStyle, edit.titleColor, w, h, frame.shownChars) {
            art.render(edit, w, h, frame.shownChars).asImageBitmap()
        }
        val col = edit.titlePosition % 3
        val row = edit.titlePosition / 3
        val density = LocalDensity.current
        with(density) {
            Image(image, edit.title, Modifier.align(BiasAlignment(col - 1f, row - 1f))
                .padding(horizontal = (w * .06f).toDp(), vertical = (h * .09f).toDp())
                .size(image.width.toDp(), image.height.toDp())
                .graphicsLayer {
                    alpha = frame.alpha
                    scaleX = frame.scale
                    scaleY = frame.scale
                    translationY = -frame.rise * h
                })
        }
    }
}
