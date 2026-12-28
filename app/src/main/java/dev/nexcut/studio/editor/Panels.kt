package dev.nexcut.studio.editor

import android.graphics.Bitmap
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.nexcut.studio.*
import dev.nexcut.studio.ui.theme.*
import java.util.UUID
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

private val colorNames = listOf(
    "White", "Coral", "Teal", "Amber", "Sky", "Violet",
    "Lavender", "Blue", "Pink", "Mint", "Gold"
)
private val positionNames = listOf(
    "Top left", "Top", "Top right", "Left", "Center", "Right",
    "Bottom left", "Bottom", "Bottom right"
)

/**
 * Reusable Alight-Motion-inspired diamond keyframe row placed directly on EVERY animatable property.
 * Lets users add/remove keyframes, jump to prev/next keyframes, and open the easing curve editor in one tap.
 */
@Composable
internal fun KeyframedSliderRow(
    label: String,
    property: KeyframeProperty,
    edit: Edit,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    format: (Float) -> String,
    change: (Edit) -> Unit,
    onBaseChange: (Float) -> Unit
) {
    val panelCtx = LocalEditorPanelContext.current
    val nowMs = panelCtx.positionMs().coerceIn(0L, edit.effectiveLength)
    val track = edit.keyframes.firstOrNull { it.property == property }
    val nearbyKf = track?.keyframes?.firstOrNull { abs(it.timeMs - nowMs) <= 60L }
    val hasAnyKf = track != null && track.keyframes.isNotEmpty()
    val effectiveValue = if (hasAnyKf) track.evaluate(nowMs, value) else value
    val prevKf = track?.keyframes?.lastOrNull { it.timeMs < nowMs - 60L }
    val nextKf = track?.keyframes?.firstOrNull { it.timeMs > nowMs + 60L }

    Row(
        Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            label,
            Modifier.width(74.dp),
            fontSize = 12.sp,
            color = if (nearbyKf != null) TrackKeyframe else Ink,
            fontWeight = if (nearbyKf != null) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Slider(
            value = effectiveValue.coerceIn(range.start, range.endInclusive),
            onValueChange = { nextVal ->
                if (hasAnyKf) {
                    val t = nearbyKf?.timeMs ?: nowMs
                    val kf = Keyframe(
                        timeMs = t,
                        value = nextVal,
                        easing = nearbyKf?.easing ?: EasingType.EaseInOut,
                        bezier = nearbyKf?.bezier
                    )
                    change(edit.withKeyframe(property, kf))
                } else {
                    onBaseChange(nextVal)
                }
            },
            valueRange = range,
            modifier = Modifier.weight(1f).semantics { contentDescription = label }
        )
        Text(
            format(effectiveValue),
            Modifier.width(42.dp),
            color = if (hasAnyKf) TrackKeyframe else Accent,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.End
        )

        // Prev / Diamond Keyframe / Next / Curve quick buttons
        if (hasAnyKf) {
            Box(
                Modifier.size(22.dp).clip(RoundedCornerShape(6.dp))
                    .clickable(enabled = prevKf != null) { prevKf?.let { panelCtx.seekTo(it.timeMs) } },
                contentAlignment = Alignment.Center
            ) {
                Text("‹", color = if (prevKf != null) Ink else Muted.copy(alpha = 0.3f), fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
        DiamondKeyframeButton(
            active = nearbyKf != null,
            hasTrack = hasAnyKf,
            label = "Toggle $label keyframe",
            onClick = {
                if (nearbyKf != null) {
                    change(edit.withoutKeyframe(property, nearbyKf.timeMs))
                } else {
                    change(edit.withKeyframe(property, Keyframe(nowMs, effectiveValue, EasingType.EaseInOut)))
                }
            }
        )
        if (hasAnyKf) {
            Box(
                Modifier.size(22.dp).clip(RoundedCornerShape(6.dp))
                    .clickable(enabled = nextKf != null) { nextKf?.let { panelCtx.seekTo(it.timeMs) } },
                contentAlignment = Alignment.Center
            ) {
                Text("›", color = if (nextKf != null) Ink else Muted.copy(alpha = 0.3f), fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
            panelCtx.openKeyframesFor?.let { openCurve ->
                Box(
                    Modifier.height(24.dp).clip(RoundedCornerShape(6.dp))
                        .background(TrackKeyframe.copy(alpha = 0.16f))
                        .border(1.dp, TrackKeyframe.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
                        .clickable { openCurve(property) }
                        .padding(horizontal = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Curve", color = TrackKeyframe, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
internal fun DiamondKeyframeButton(
    active: Boolean,
    hasTrack: Boolean,
    label: String,
    onClick: () -> Unit
) {
    val kfColor = TrackKeyframe
    val muted = Muted
    Box(
        Modifier.size(28.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(if (active) kfColor.copy(alpha = 0.22f) else Raised)
            .border(1.dp, if (active || hasTrack) kfColor.copy(alpha = 0.7f) else Outline, RoundedCornerShape(7.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(12.dp)) {
            val r = size.minDimension / 2f
            val path = Path().apply {
                moveTo(r, 0f); lineTo(size.width, r); lineTo(r, size.height); lineTo(0f, r); close()
            }
            if (active) {
                drawPath(path, kfColor)
            } else {
                drawPath(path, if (hasTrack) kfColor else muted, style = Stroke(1.7.dp.toPx()))
            }
        }
    }
}

/** Filters & Adjustments with REAL live frame thumbnails rendered via ColorMath. */
@Composable
internal fun AdjustPanel(edit: Edit, change: (Edit) -> Unit) {
    val panelCtx = LocalEditorPanelContext.current
    val previews = panelCtx.filterPreviews

    PanelLabel("Filters (live frame preview)")
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Look.entries.forEach { look ->
            val on = edit.look == look
            val thumb = previews[look]
            Column(
                Modifier.width(72.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(SurfaceColor)
                    .border(
                        width = if (on) 2.dp else 1.dp,
                        color = if (on) Accent else Outline,
                        shape = RoundedCornerShape(10.dp)
                    )
                    .selectable(on, role = Role.RadioButton) { change(edit.copy(look = look)) },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    Modifier.fillMaxWidth().height(48.dp).background(Raised),
                    contentAlignment = Alignment.Center
                ) {
                    if (thumb != null) {
                        Image(thumb.asImageBitmap(), look.label, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    } else {
                        val sample = ColorMath.apply(ColorMath.matrix(look, 0f, 0f, 0f), 0.35f, 0.52f, 0.72f)
                        Box(
                            Modifier.fillMaxSize().background(
                                Color(sample[0].coerceIn(0f, 1f), sample[1].coerceIn(0f, 1f), sample[2].coerceIn(0f, 1f))
                            )
                        )
                    }
                    if (on) {
                        Box(
                            Modifier.align(Alignment.TopEnd).padding(3.dp).size(16.dp)
                                .clip(CircleShape).background(Accent),
                            contentAlignment = Alignment.Center
                        ) { Mark(Glyph.Check, 10, OnAccent) }
                    }
                }
                Text(
                    look.label,
                    Modifier.padding(vertical = 4.dp, horizontal = 3.dp),
                    fontSize = 10.5.sp,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                    color = if (on) Accent else Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }

    PanelLabel("Adjustments (tap ◇ to keyframe)")
    KeyframedSliderRow(
        label = "Brightness",
        property = KeyframeProperty.Brightness,
        edit = edit,
        value = edit.brightness.toFloat(),
        range = -100f..100f,
        format = { if (it > 0) "+${it.roundToInt()}" else "${it.roundToInt()}" },
        change = change,
        onBaseChange = { change(edit.copy(brightness = it.roundToInt())) }
    )
    KeyframedSliderRow(
        label = "Contrast",
        property = KeyframeProperty.Contrast,
        edit = edit,
        value = edit.contrast.toFloat(),
        range = -100f..100f,
        format = { if (it > 0) "+${it.roundToInt()}" else "${it.roundToInt()}" },
        change = change,
        onBaseChange = { change(edit.copy(contrast = it.roundToInt())) }
    )
    KeyframedSliderRow(
        label = "Saturation",
        property = KeyframeProperty.Saturation,
        edit = edit,
        value = edit.saturation.toFloat(),
        range = -100f..100f,
        format = { if (it > 0) "+${it.roundToInt()}" else "${it.roundToInt()}" },
        change = change,
        onBaseChange = { change(edit.copy(saturation = it.roundToInt())) }
    )
    if (!ColorMath.isNeutral(edit)) {
        TextButton({ change(edit.copy(look = Look.None, brightness = 0, contrast = 0, saturation = 0)) }) {
            Text("Reset filters & color", color = Accent, fontSize = 12.sp)
        }
    }
}

/** Text styles & entrance animations for the primary title AND multi-layer timed text tracks. */
@Composable
internal fun TextPanel(edit: Edit, change: (Edit) -> Unit) {
    val panelCtx = LocalEditorPanelContext.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            edit.title,
            { if (it.length <= 120) change(edit.copy(title = it)) },
            label = { Text("Title text") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.weight(1f)
        )
        FilledTonalButton(
            onClick = {
                val startAt = panelCtx.positionMs().coerceIn(0L, edit.effectiveLength)
                val endAt = (startAt + 3000L).coerceAtMost(maxOf(edit.effectiveLength, startAt + 1500L))
                val id = "text-${UUID.randomUUID().toString().take(8)}"
                val layer = Layer(
                    id = id,
                    kind = LayerKind.Text,
                    name = "Text ${edit.layers.count { it.kind == LayerKind.Text } + 1}",
                    startMs = startAt,
                    endMs = endAt,
                    zIndex = (edit.layers.maxOfOrNull { it.zIndex } ?: 0) + 1,
                    text = edit.title.ifBlank { "New caption" },
                    textColor = edit.titleColor,
                    textStyle = edit.titleStyle,
                    textAnimation = edit.titleAnimation
                )
                edit.addLayer(layer)?.let {
                    change(it)
                    panelCtx.selectLayer(id)
                }
            },
            enabled = edit.layers.size < MAX_LAYERS,
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
        ) {
            Text("+ Layer", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
        }
    }
    PanelLabel("Style")
    ChipRow(TitleStyle.entries, edit.titleStyle, { it.name }) { change(edit.copy(titleStyle = it)) }
    PanelLabel("Animation")
    ChipRow(TitleAnimation.entries, edit.titleAnimation, { it.name }) { change(edit.copy(titleAnimation = it)) }
    PanelLabel("Color")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        titleColors.take(8).forEachIndexed { i, argb ->
            val chosen = edit.titleColor == argb
            Box(
                Modifier.size(34.dp).clip(CircleShape)
                    .selectable(chosen, role = Role.RadioButton) { change(edit.copy(titleColor = argb)) }
                    .semantics { contentDescription = colorNames.getOrElse(i) { "Color" } },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier.size(26.dp).clip(CircleShape).background(Color(argb))
                        .border(if (chosen) 2.5.dp else 1.dp, if (chosen) Accent else Outline, CircleShape)
                )
            }
        }
    }
    PanelLabel("Anchor Position")
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (row in 0..2) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (col in 0..2) {
                val p = row * 3 + col
                val chosen = edit.titlePosition == p
                Box(
                    Modifier.size(width = 48.dp, height = 28.dp).clip(RoundedCornerShape(7.dp))
                        .background(if (chosen) AccentSoft else SurfaceColor)
                        .border(1.dp, if (chosen) Accent else Outline, RoundedCornerShape(7.dp))
                        .selectable(chosen, role = Role.RadioButton) { change(edit.copy(titlePosition = p)) }
                        .semantics { contentDescription = positionNames[p] },
                    contentAlignment = BiasAlignment(col - 1f, row - 1f)
                ) {
                    Box(
                        Modifier.padding(5.dp).size(width = 14.dp, height = 4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (chosen) Accent else Muted)
                    )
                }
            }
        }
    }
}

/** Original vector stickers picker — adds animated, keyframeable sticker layers to the timeline. */
@Composable
internal fun StickersPanel(edit: Edit, change: (Edit) -> Unit) {
    val panelCtx = LocalEditorPanelContext.current
    var pickedColor by rememberSaveable { mutableIntStateOf(titleColors[1]) }

    PanelLabel("Sticker Color")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        titleColors.take(7).forEachIndexed { idx, argb ->
            val on = pickedColor == argb
            Box(
                Modifier.size(32.dp).clip(CircleShape)
                    .clickable { pickedColor = argb }
                    .semantics { contentDescription = colorNames.getOrElse(idx) { "Color" } },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier.size(24.dp).clip(CircleShape).background(Color(argb))
                        .border(if (on) 2.5.dp else 1.dp, if (on) Accent else Outline, CircleShape)
                )
            }
        }
    }

    PanelLabel("Tap to place sticker at playhead")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StickerKind.entries.forEach { kind ->
            Column(
                Modifier.width(74.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(SurfaceColor)
                    .border(1.dp, Outline, RoundedCornerShape(12.dp))
                    .clickable(enabled = edit.layers.size < MAX_LAYERS) {
                        val startAt = panelCtx.positionMs().coerceIn(0L, edit.effectiveLength)
                        val endAt = (startAt + 3000L).coerceAtMost(maxOf(edit.effectiveLength, startAt + 1500L))
                        val id = "sticker-${UUID.randomUUID().toString().take(8)}"
                        val layer = Layer(
                            id = id,
                            kind = LayerKind.Sticker,
                            name = kind.label,
                            startMs = startAt,
                            endMs = endAt,
                            zIndex = (edit.layers.maxOfOrNull { it.zIndex } ?: 0) + 1,
                            stickerKind = kind,
                            shapeColor = pickedColor
                        )
                        edit.addLayer(layer)?.let {
                            change(it)
                            panelCtx.selectLayer(id)
                        }
                    }
                    .padding(vertical = 10.dp, horizontal = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Mark(Glyph.Sticker, 22, Color(pickedColor))
                Text(kind.label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
    }
}

/** Timed GPU visual effects placed as FX layers on the timeline. */
@Composable
internal fun EffectsPanel(edit: Edit, change: (Edit) -> Unit) {
    val panelCtx = LocalEditorPanelContext.current
    var intensity by rememberSaveable { mutableFloatStateOf(0.65f) }
    val activeFx = edit.layers.firstOrNull { it.id == panelCtx.selectedLayerId && it.kind == LayerKind.Effect }

    PanelLabel("GPU Effects (applied in preview & export)")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        VideoEffectKind.entries.filter { it != VideoEffectKind.None }.forEach { fx ->
            val on = activeFx?.effectKind == fx
            Column(
                Modifier.width(86.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (on) TrackFxBg else SurfaceColor)
                    .border(1.5.dp, if (on) TrackFx else Outline, RoundedCornerShape(12.dp))
                    .clickable {
                        if (activeFx != null) {
                            edit.updateLayer(activeFx.id) { it.copy(name = fx.label, effectKind = fx) }?.let(change)
                        } else if (edit.layers.size < MAX_LAYERS) {
                            val startAt = panelCtx.positionMs().coerceIn(0L, edit.effectiveLength)
                            val endAt = (startAt + 3500L).coerceAtMost(maxOf(edit.effectiveLength, startAt + 1500L))
                            val id = "fx-${UUID.randomUUID().toString().take(8)}"
                            val layer = Layer(
                                id = id,
                                kind = LayerKind.Effect,
                                name = fx.label,
                                startMs = startAt,
                                endMs = endAt,
                                zIndex = (edit.layers.maxOfOrNull { it.zIndex } ?: 0) + 1,
                                effectKind = fx,
                                effectIntensity = intensity
                            )
                            edit.addLayer(layer)?.let {
                                change(it)
                                panelCtx.selectLayer(id)
                            }
                        }
                    }
                    .padding(vertical = 10.dp, horizontal = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Mark(Glyph.Effects, 20, TrackFx)
                Text(fx.label, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (on) TrackFx else Ink, maxLines = 1)
            }
        }
    }

    if (activeFx != null) {
        FloatRow("Intensity", activeFx.effectIntensity, 0.05f..1f, { "${(it * 100).roundToInt()}%" }) { amt ->
            intensity = amt
            edit.updateLayer(activeFx.id) { it.copy(effectIntensity = amt) }?.let(change)
        }
        TextButton(onClick = {
            edit.removeLayer(activeFx.id)?.let {
                change(it)
                panelCtx.selectLayer(null)
            }
        }) { Text("Remove ${activeFx.name}", color = Danger, fontSize = 12.sp) }
    } else {
        FloatRow("Default strength", intensity, 0.05f..1f, { "${(it * 100).roundToInt()}%" }) { intensity = it }
    }
}

/** GPU Chroma Key (Green / Blue / Magenta / Black screen keying + spill suppression). */
@Composable
internal fun ChromaKeyPanel(edit: Edit, change: (Edit) -> Unit) {
    val panelCtx = LocalEditorPanelContext.current
    val selectedImg = edit.layers.firstOrNull { it.id == panelCtx.selectedLayerId && it.kind == LayerKind.Image }
    val ck = selectedImg?.chromaKey ?: edit.chromaKey

    fun updateCk(next: ChromaKeySpec) {
        if (selectedImg != null) {
            edit.updateLayer(selectedImg.id) { it.copy(chromaKey = next) }?.let(change)
        } else {
            change(edit.copy(chromaKey = next))
        }
    }

    Row(
        Modifier.fillMaxWidth()
            .toggleable(ck.enabled, role = Role.Switch) { updateCk(ck.copy(enabled = it)) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                if (selectedImg != null) "Chroma Key (${selectedImg.name})" else "Chroma Key (Video Track)",
                fontWeight = FontWeight.Bold,
                fontSize = 13.5.sp
            )
            Text("Removes solid green/blue backgrounds in live preview & export.", color = Muted, fontSize = 11.5.sp)
        }
        Switch(ck.enabled, null)
    }

    PanelLabel("Key Color")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ChromaKeySpec.presets.forEach { (name, argb) ->
            val on = ck.keyColorArgb == argb
            Row(
                Modifier.clip(RoundedCornerShape(10.dp))
                    .background(if (on) AccentSoft else SurfaceColor)
                    .border(1.5.dp, if (on) Accent else Outline, RoundedCornerShape(10.dp))
                    .clickable { updateCk(ck.copy(enabled = true, keyColorArgb = argb)) }
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(Modifier.size(16.dp).clip(CircleShape).background(Color(argb)).border(1.dp, Outline, CircleShape))
                Text(name, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (on) Accent else Ink)
            }
        }
    }

    if (ck.enabled) {
        FloatRow("Intensity", ck.similarity, 0.05f..0.85f, { "${(it * 100).roundToInt()}%" }) {
            updateCk(ck.copy(similarity = it))
        }
        FloatRow("Smoothness", ck.smoothness, 0.01f..0.45f, { "${(it * 100).roundToInt()}%" }) {
            updateCk(ck.copy(smoothness = it))
        }
        FloatRow("Spill Fix", ck.spill, 0f..1f, { "${(it * 100).roundToInt()}%" }) {
            updateCk(ck.copy(spill = it))
        }
    }
}

/** Audio mixer with keyframeable volume, independent Fade In / Fade Out, and real Beat Marker detection. */
@Composable
internal fun AudioPanel(edit: Edit, change: (Edit) -> Unit, music: () -> Unit) {
    val panelCtx = LocalEditorPanelContext.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = music,
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(containerColor = TrackAudio, contentColor = Color(0xFF041614))
        ) {
            Text(if (edit.audio == null) "+ Add music" else "Replace music", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
        }
        if (edit.audio != null) {
            OutlinedButton(
                onClick = { change(edit.copy(audio = null)) },
                shape = RoundedCornerShape(10.dp)
            ) { Text("Remove", fontSize = 12.sp) }
        }
    }

    KeyframedSliderRow(
        label = "Video Vol",
        property = KeyframeProperty.Volume,
        edit = edit,
        value = edit.videoGain / 100f,
        range = 0f..1f,
        format = { "${(it * 100).roundToInt()}%" },
        change = change,
        onBaseChange = { change(edit.copy(videoGain = (it * 100).roundToInt().coerceIn(0, 100))) }
    )

    if (edit.audio != null) {
        FloatRow("Music Vol", edit.audioGain.toFloat(), 0f..100f, { "${it.roundToInt()}%" }) {
            change(edit.copy(audioGain = it.roundToInt()))
        }
        Row(
            Modifier.fillMaxWidth()
                .toggleable(edit.duckMusic, role = Role.Switch) { change(edit.copy(duckMusic = it)) }
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Auto-duck music under speech", Modifier.weight(1f), fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
            Switch(edit.duckMusic, null)
        }
    }

    PanelLabel("Audio Fades (preview & export)")
    FloatRow("Fade In", edit.effectiveFadeInMs / 1000f, 0f..5f, { "%.1fs".format(java.util.Locale.US, it) }) { sec ->
        change(edit.copy(fadeInMs = (sec * 1000).roundToInt(), fadeOutMs = edit.effectiveFadeOutMs))
    }
    FloatRow("Fade Out", edit.effectiveFadeOutMs / 1000f, 0f..5f, { "%.1fs".format(java.util.Locale.US, it) }) { sec ->
        change(edit.copy(fadeInMs = edit.effectiveFadeInMs, fadeOutMs = (sec * 1000).roundToInt()))
    }

    PanelLabel("Beat Markers (${edit.beatMarkersMs.size} active — snaps cuts & keyframes)")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledTonalButton(
            onClick = {
                val now = panelCtx.positionMs().coerceIn(0L, edit.effectiveLength)
                change(edit.copy(beatMarkersMs = BeatDetector.toggleMarker(edit.beatMarkersMs, now)))
            },
            shape = RoundedCornerShape(10.dp)
        ) {
            Mark(Glyph.Beat, 14, TrackKeyframe)
            Spacer(Modifier.width(5.dp))
            Text("Mark Beat", fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        if (panelCtx.wave != null) {
            FilledTonalButton(
                onClick = {
                    val detected = BeatDetector.detect(panelCtx.wave.peaks, edit.effectiveLength, sensitivity = 0.55f)
                    change(edit.copy(beatMarkersMs = detected))
                },
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("Auto-Detect Beats", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TrackAudio)
            }
        }
        if (edit.beatMarkersMs.isNotEmpty()) {
            TextButton(onClick = { change(edit.copy(beatMarkersMs = emptyList())) }) {
                Text("Clear", color = Danger, fontSize = 12.sp)
            }
        }
    }

    Row(
        Modifier.fillMaxWidth()
            .toggleable(edit.autoLevel, role = Role.Switch) { change(edit.copy(autoLevel = it)) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Auto Level loudness", Modifier.weight(1f), fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
        Switch(edit.autoLevel, null)
    }
}

/** Shape of the exported video. The preview frame changes with it. */
@Composable
internal fun CanvasPanel(edit: Edit, change: (Edit) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        dev.nexcut.studio.Canvas.entries.forEach { item ->
            val on = edit.canvas == item
            Column(
                Modifier.width(72.dp).clip(RoundedCornerShape(12.dp))
                    .background(if (on) AccentSoft else SurfaceColor)
                    .border(if (on) 2.dp else 1.dp, if (on) Accent else Outline, RoundedCornerShape(12.dp))
                    .selectable(on, role = Role.RadioButton) { change(edit.copy(canvas = item)) }
                    .padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val shape = item.ratio ?: 1.5f
                Box(Modifier.height(26.dp), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier.size(
                            if (shape >= 1f) 30.dp else 26.dp * shape,
                            if (shape >= 1f) 30.dp / shape else 26.dp
                        ).border(2.dp, if (on) Accent else Muted, RoundedCornerShape(4.dp))
                    )
                }
                Text(item.label, fontSize = 11.5.sp, color = if (on) Accent else Ink, fontWeight = FontWeight.SemiBold)
            }
        }
    }
    if (edit.canvas.ratio != null) {
        Row(
            Modifier.fillMaxWidth()
                .toggleable(edit.fillCanvas, role = Role.Switch) { change(edit.copy(fillCanvas = it)) }
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("Fill frame", fontWeight = FontWeight.Medium, fontSize = 13.sp)
                Text(
                    if (edit.fillCanvas) "Crops edges to fill the frame." else "Fits full video inside bars.",
                    color = Muted,
                    fontSize = 12.sp
                )
            }
            Switch(edit.fillCanvas, null)
        }
    }
}

/** GPU Mask shapes, Blend Modes, and Cut Transitions between clips. */
@Composable
internal fun MaskAndTransitionPanel(
    edit: Edit,
    clipIndex: Int,
    change: (Edit) -> Unit,
    focusMode: Glyph = Glyph.Mask
) {
    if (focusMode == Glyph.Mask || focusMode == Glyph.Edit) {
        val mask = edit.mask
        PanelLabel("GPU Frame Mask")
        ChipRow(MaskShape.entries, mask.shape, { shapeLabel(it) }) { shape ->
            change(edit.copy(mask = mask.copy(shape = shape)))
        }
        if (mask.isActive) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(SurfaceColor)
                    .border(1.dp, Outline, RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                FloatRow("Width", mask.width, 0.15f..1.0f, { "${(it * 100).roundToInt()}%" }) {
                    change(edit.copy(mask = mask.copy(width = it)))
                }
                FloatRow("Height", mask.height, 0.15f..1.0f, { "${(it * 100).roundToInt()}%" }) {
                    change(edit.copy(mask = mask.copy(height = it)))
                }
                FloatRow("Feather", mask.feather, 0f..0.4f, { "${(it * 100).roundToInt()}%" }) {
                    change(edit.copy(mask = mask.copy(feather = it)))
                }
                if (mask.shape == MaskShape.Rectangle) {
                    FloatRow("Corner", mask.cornerRadius, 0f..0.3f, { "${(it * 100).roundToInt()}%" }) {
                        change(edit.copy(mask = mask.copy(cornerRadius = it)))
                    }
                }
                FloatRow("Rotation", mask.rotationDeg, -180f..180f, { "${it.roundToInt()}°" }) {
                    change(edit.copy(mask = mask.copy(rotationDeg = it)))
                }
                Row(
                    Modifier.fillMaxWidth()
                        .toggleable(mask.inverted, role = Role.Switch) { change(edit.copy(mask = mask.copy(inverted = it))) }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Invert mask", Modifier.weight(1f), fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                    Switch(mask.inverted, null)
                }
            }
        }
    }

    if (focusMode == Glyph.Blend || focusMode == Glyph.Mask) {
        PanelLabel("Blend Mode")
        ChipRow(BlendMode.entries, edit.blendMode, { it.name }) { mode ->
            change(edit.copy(blendMode = mode))
        }
    }

    if (focusMode == Glyph.Transition || focusMode == Glyph.Mask) {
        if (edit.clips.size > 1) {
            val targetClip = clipIndex.coerceIn(1, edit.clips.lastIndex)
            val currentTr = edit.clips[targetClip].transitionIn ?: Transition(TransitionType.None, 500L)
            PanelLabel("Cut Transition (Clip $targetClip → ${targetClip + 1})")
            ChipRow(TransitionType.entries, currentTr.type, { transitionLabel(it) }) { type ->
                val nextTr = if (type == TransitionType.None) null else Transition(type, currentTr.durationMs.coerceAtLeast(300L))
                edit.setClipTransition(targetClip, nextTr)?.let(change)
            }
            if (currentTr.type != TransitionType.None) {
                FloatRow(
                    "Duration",
                    currentTr.durationMs.toFloat(),
                    200f..2000f,
                    { "%.1fs".format(java.util.Locale.US, it / 1000f) }
                ) { dur ->
                    edit.setClipTransition(targetClip, Transition(currentTr.type, dur.toLong()))?.let(change)
                }
            }
        } else {
            Text("Split a clip or append another clip with '+' to add transitions.", color = Muted, fontSize = 12.sp)
        }
    }
}

/**
 * Alight-Motion-inspired Keyframes & Interactive Draggable Easing Curve Editor
 * with presets, Copy Curve, Paste Curve, Paste All, and diamond toggles on every property.
 */
@Composable
internal fun KeyframesPanel(
    edit: Edit,
    change: (Edit) -> Unit,
    positionMs: () -> Long,
    seek: (Long) -> Unit,
    snapEnabled: Boolean,
    onToggleSnap: () -> Unit
) {
    val panelCtx = LocalEditorPanelContext.current
    var selectedProperty by rememberSaveable(panelCtx.initialKeyframeProperty) {
        mutableStateOf(panelCtx.initialKeyframeProperty)
    }
    var bezier by remember { mutableStateOf(CubicBezierCurve.EaseInOut) }

    val nowMs = positionMs().coerceIn(0L, edit.effectiveLength)
    val track = edit.keyframes.firstOrNull { it.property == selectedProperty }
    val nearbyKf = track?.keyframes?.firstOrNull { abs(it.timeMs - nowMs) <= 60L }
    // Active interval: keyframe directly at or immediately before the playhead.
    val intervalKf = nearbyKf ?: track?.keyframes?.lastOrNull { it.timeMs <= nowMs } ?: track?.keyframes?.firstOrNull()

    LaunchedEffect(intervalKf) {
        if (intervalKf != null) {
            bezier = when (intervalKf.easing) {
                EasingType.Linear -> CubicBezierCurve.Linear
                EasingType.EaseIn -> CubicBezierCurve.EaseIn
                EasingType.EaseOut -> CubicBezierCurve.EaseOut
                EasingType.EaseInOut -> CubicBezierCurve.EaseInOut
                EasingType.CubicBezier -> intervalKf.bezier ?: CubicBezierCurve.EaseInOut
            }
        }
    }

    val currentValue = remember(edit, selectedProperty, nowMs) {
        defaultPropertyValue(edit, selectedProperty).let { base ->
            track?.evaluate(nowMs, base) ?: base
        }
    }

    fun applyCurveToInterval(curve: CubicBezierCurve) {
        bezier = curve
        val target = intervalKf ?: return
        change(edit.withKeyframe(selectedProperty, target.copy(easing = EasingType.CubicBezier, bezier = curve)))
    }

    fun pasteCurveToAll(curve: CubicBezierCurve) {
        bezier = curve
        val existing = track ?: return
        var updated = edit
        existing.keyframes.forEach { kf ->
            updated = updated.withKeyframe(selectedProperty, kf.copy(easing = EasingType.CubicBezier, bezier = curve))
        }
        change(updated)
    }

    // Header actions: Copy Curve, Paste Curve, Paste All, + / - Diamond Keyframe
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        FilledTonalButton(
            onClick = {
                val targetTime = nearbyKf?.timeMs ?: nowMs
                val kf = Keyframe(targetTime, currentValue, EasingType.CubicBezier, bezier)
                change(edit.withKeyframe(selectedProperty, kf))
            },
            shape = RoundedCornerShape(9.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Text(if (nearbyKf != null) "◆ Update" else "◆+ Add", color = TrackKeyframe, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
        }
        if (nearbyKf != null) {
            OutlinedButton(
                onClick = { change(edit.withoutKeyframe(selectedProperty, nearbyKf.timeMs)) },
                shape = RoundedCornerShape(9.dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
            ) { Text("Remove", color = Danger, fontSize = 11.sp) }
        }
        OutlinedButton(
            onClick = { panelCtx.copyCurve(bezier) },
            shape = RoundedCornerShape(9.dp),
            contentPadding = PaddingValues(horizontal = 9.dp, vertical = 6.dp)
        ) { Text("Copy Curve", fontSize = 11.sp) }
        OutlinedButton(
            onClick = { panelCtx.copiedCurve?.let(::applyCurveToInterval) },
            enabled = panelCtx.copiedCurve != null && intervalKf != null,
            shape = RoundedCornerShape(9.dp),
            contentPadding = PaddingValues(horizontal = 9.dp, vertical = 6.dp)
        ) { Text("Paste", fontSize = 11.sp) }
        val copied = panelCtx.copiedCurve
        if (copied != null && (track?.keyframes?.size ?: 0) >= 2) {
            OutlinedButton(
                onClick = { pasteCurveToAll(copied) },
                shape = RoundedCornerShape(9.dp),
                contentPadding = PaddingValues(horizontal = 9.dp, vertical = 6.dp)
            ) { Text("Paste All", fontSize = 11.sp) }
        }
    }

    // Property selector chips
    ChipRow(KeyframeProperty.entries, selectedProperty, { propertyLabel(it) }) { selectedProperty = it }

    // Value slider with inline diamond keyframe toggle
    val range = propertyRange(selectedProperty)
    KeyframedSliderRow(
        label = propertyLabel(selectedProperty),
        property = selectedProperty,
        edit = edit,
        value = currentValue.coerceIn(range.start, range.endInclusive),
        range = range,
        format = { formatPropertyValue(selectedProperty, it) },
        change = change,
        onBaseChange = { newVal ->
            val targetTime = nearbyKf?.timeMs ?: nowMs
            change(edit.withKeyframe(selectedProperty, Keyframe(targetTime, newVal, EasingType.CubicBezier, bezier)))
        }
    )

    // Interactive touch-draggable Cubic Bézier Curve Graph (drag P1 & P2 handles directly, supports overshoot!)
    Box(
        Modifier.fillMaxWidth().height(136.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceColor)
            .border(1.dp, Outline, RoundedCornerShape(14.dp))
            .padding(12.dp)
    ) {
        InteractiveBezierCurveCanvas(
            bezier = bezier,
            onCurveChange = { applyCurveToInterval(it) },
            modifier = Modifier.fillMaxSize()
        )
        Text(
            "Drag handles · P1(%.2f, %.2f) P2(%.2f, %.2f)".format(java.util.Locale.US, bezier.x1, bezier.y1, bezier.x2, bezier.y2),
            Modifier.align(Alignment.TopStart),
            color = Muted,
            fontSize = 9.5.sp
        )
    }

    // Easing Curve Presets
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        CubicBezierCurve.presets.forEach { (label, presetCurve) ->
            val on = abs(bezier.x1 - presetCurve.x1) < 0.03f &&
                abs(bezier.y1 - presetCurve.y1) < 0.03f &&
                abs(bezier.x2 - presetCurve.x2) < 0.03f &&
                abs(bezier.y2 - presetCurve.y2) < 0.03f
            FilterChip(
                selected = on,
                onClick = { applyCurveToInterval(presetCurve) },
                label = { Text(label, fontSize = 11.5.sp) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedLabelColor = OnAccent,
                    selectedContainerColor = Accent
                )
            )
        }
    }

    // Keyframe diamond strip for tapping directly to any keyframe
    val total = edit.effectiveLength.coerceAtLeast(1L)
    val kfs = track?.keyframes.orEmpty()
    if (kfs.isNotEmpty()) {
        BoxWithConstraints(
            Modifier.fillMaxWidth().height(28.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(SurfaceColor)
                .border(1.dp, Outline, RoundedCornerShape(8.dp))
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(Modifier.fillMaxWidth().height(2.dp).background(Outline))
            val maxW = maxWidth
            kfs.forEach { kf ->
                val frac = (kf.timeMs.toFloat() / total).coerceIn(0f, 1f)
                val xDp = (maxW - 16.dp) * frac
                val active = abs(kf.timeMs - nowMs) <= 60L
                Box(
                    Modifier.offset(x = xDp).size(16.dp)
                        .clickable { seek(kf.timeMs) }
                        .semantics { contentDescription = "Keyframe at ${clockTime(kf.timeMs)}" },
                    contentAlignment = Alignment.Center
                ) {
                    val kfTint = TrackKeyframe
                    val accent = Accent
                    Canvas(Modifier.size(11.dp)) {
                        val r = size.minDimension / 2f
                        val p = Path().apply {
                            moveTo(r, 0f); lineTo(size.width, r); lineTo(r, size.height); lineTo(0f, r); close()
                        }
                        drawPath(p, if (active) accent else kfTint)
                        drawPath(p, Color.Black, style = Stroke(1.2.dp.toPx()))
                    }
                }
            }
        }
    }
}

@Composable
private fun InteractiveBezierCurveCanvas(
    bezier: CubicBezierCurve,
    onCurveChange: (CubicBezierCurve) -> Unit,
    modifier: Modifier
) {
    val latestBezier by rememberUpdatedState(bezier)
    val latestChange by rememberUpdatedState(onCurveChange)
    var draggingHandle by remember { mutableIntStateOf(0) } // 1 = P1, 2 = P2

    val gridColor = Outline
    val lineColor = Accent
    val handleColor = TrackKeyframe
    val ink = Ink

    // Map Y in [-0.45..1.45] to canvas so Overshoot / Anticipate handles remain comfortably draggable!
    val yMin = -0.35f
    val yMax = 1.35f
    fun yToPx(yVal: Float, h: Float): Float = (1f - (yVal - yMin) / (yMax - yMin)) * h
    fun pxToY(py: Float, h: Float): Float = (yMin + (1f - py / h) * (yMax - yMin)).coerceIn(-0.45f, 1.45f)

    Canvas(
        modifier.pointerInput(Unit) {
            detectDragGestures(
                onDragStart = { start ->
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    val p1 = Offset(latestBezier.x1 * w, yToPx(latestBezier.y1, h))
                    val p2 = Offset(latestBezier.x2 * w, yToPx(latestBezier.y2, h))
                    val d1 = hypot(start.x - p1.x, start.y - p1.y)
                    val d2 = hypot(start.x - p2.x, start.y - p2.y)
                    draggingHandle = if (d1 <= d2) 1 else 2
                },
                onDragEnd = { draggingHandle = 0 },
                onDragCancel = { draggingHandle = 0 }
            ) { change, _ ->
                change.consume()
                val w = size.width.toFloat().coerceAtLeast(1f)
                val h = size.height.toFloat().coerceAtLeast(1f)
                val nx = (change.position.x / w).coerceIn(0f, 1f)
                val ny = pxToY(change.position.y, h)
                val next = if (draggingHandle == 1) {
                    latestBezier.copy(x1 = nx, y1 = ny)
                } else {
                    latestBezier.copy(x2 = nx, y2 = ny)
                }
                latestChange(next)
            }
        }
    ) {
        val w = size.width
        val h = size.height
        val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
        for (i in 1..3) {
            val x = w * i / 4f
            drawLine(gridColor.copy(alpha = 0.65f), Offset(x, 0f), Offset(x, h), 1.dp.toPx(), pathEffect = dash)
        }
        val y0 = yToPx(0f, h)
        val y1 = yToPx(1f, h)
        drawLine(gridColor, Offset(0f, y0), Offset(w, y0), 1.dp.toPx())
        drawLine(gridColor, Offset(0f, y1), Offset(w, y1), 1.dp.toPx())

        val curve = Path()
        val steps = 48
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            val yVal = bezier.sample(t)
            val px = t * w
            val py = yToPx(yVal, h)
            if (i == 0) curve.moveTo(px, py) else curve.lineTo(px, py)
        }
        drawPath(curve, lineColor, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))

        val p0 = Offset(0f, y0)
        val p1 = Offset(bezier.x1 * w, yToPx(bezier.y1, h))
        val p2 = Offset(bezier.x2 * w, yToPx(bezier.y2, h))
        val p3 = Offset(w, y1)
        drawLine(handleColor.copy(alpha = 0.75f), p0, p1, 1.5.dp.toPx())
        drawLine(handleColor.copy(alpha = 0.75f), p3, p2, 1.5.dp.toPx())
        drawCircle(ink, 4.dp.toPx(), p0)
        drawCircle(ink, 4.dp.toPx(), p3)
        listOf(p1, p2).forEach { pt ->
            drawCircle(handleColor, 7.dp.toPx(), pt)
            drawCircle(Color.Black, 2.5.dp.toPx(), pt)
        }
    }
}

/** Speed Panel with BOTH Constant Speed AND interactive Speed Curve Editor (exported via SpeedCurveProvider). */
@Composable
internal fun SpeedPanel(
    edit: Edit,
    clipIndex: Int,
    previewSpeed: Float,
    updatePreviewSpeed: (Float) -> Unit,
    change: (Edit) -> Unit
) {
    val idx = clipIndex.coerceIn(0, edit.clips.lastIndex)
    val clip = edit.clips[idx]
    var curveMode by rememberSaveable(idx) { mutableStateOf(clip.speedCurve.isActive) }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = !curveMode,
            onClick = {
                curveMode = false
                if (clip.speedCurve.isActive) edit.setClipSpeed(idx, 1f)?.let(change)
            },
            label = { Text("Normal", fontWeight = FontWeight.SemiBold) },
            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Accent, selectedLabelColor = OnAccent)
        )
        FilterChip(
            selected = curveMode,
            onClick = {
                curveMode = true
                if (!clip.speedCurve.isActive) {
                    edit.setClipSpeedCurve(idx, SpeedCurve.forPreset(SpeedCurvePreset.Montage))?.let(change)
                }
            },
            label = { Text("Speed Curve", fontWeight = FontWeight.SemiBold) },
            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Accent, selectedLabelColor = OnAccent)
        )
    }

    if (!curveMode) {
        PanelLabel("Clip ${idx + 1} Constant Speed (preview & export)")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(0.25f, 0.5f, 1f, 1.5f, 2f, 4f).forEach { spd ->
                val on = !clip.speedCurve.isActive && abs(clip.speed - spd) < 0.01f
                FilterChip(
                    selected = on,
                    onClick = { edit.setClipSpeed(idx, spd)?.let(change) },
                    label = { Text("${spd.toString().removeSuffix(".0")}×") },
                    colors = FilterChipDefaults.filterChipColors(selectedLabelColor = Accent, selectedContainerColor = AccentSoft)
                )
            }
        }
        FloatRow("Fine speed", clip.speed, MIN_SPEED..MAX_SPEED, { "%.2f×".format(java.util.Locale.US, it) }) { spd ->
            edit.setClipSpeed(idx, (spd * 20f).roundToInt() / 20f)?.let(change)
        }
    } else {
        val activeCurve = if (clip.speedCurve.isActive) clip.speedCurve else SpeedCurve.forPreset(SpeedCurvePreset.Montage)
        PanelLabel("Speed Curve Presets")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SpeedCurvePreset.entries.filter { it != SpeedCurvePreset.None }.forEach { preset ->
                val on = activeCurve.preset == preset
                FilterChip(
                    selected = on,
                    onClick = { edit.setClipSpeedCurve(idx, SpeedCurve.forPreset(preset))?.let(change) },
                    label = { Text(preset.label, fontSize = 11.5.sp) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Accent, selectedLabelColor = OnAccent)
                )
            }
        }
        // Interactive draggable speed ramp graph (drag any velocity node up/down from 0.25x to 4.0x!)
        Box(
            Modifier.fillMaxWidth().height(126.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(SurfaceColor)
                .border(1.dp, Outline, RoundedCornerShape(12.dp))
                .padding(10.dp)
        ) {
            InteractiveSpeedCurveCanvas(
                curve = activeCurve,
                onCurveChange = { updated -> edit.setClipSpeedCurve(idx, updated)?.let(change) },
                modifier = Modifier.fillMaxSize()
            )
            Text("4.0×", Modifier.align(Alignment.TopStart), color = Muted, fontSize = 9.5.sp)
            Text("1.0×", Modifier.align(Alignment.CenterStart), color = Muted, fontSize = 9.5.sp)
            Text("0.25×", Modifier.align(Alignment.BottomStart), color = Muted, fontSize = 9.5.sp)
        }
        Text(
            "Drag nodes up to speed up or down for slow motion · Clip length: ${clockTime(clip.length)}",
            color = Muted,
            fontSize = 11.5.sp
        )
    }
}

@Composable
private fun InteractiveSpeedCurveCanvas(
    curve: SpeedCurve,
    onCurveChange: (SpeedCurve) -> Unit,
    modifier: Modifier
) {
    val latestCurve by rememberUpdatedState(curve)
    val latestChange by rememberUpdatedState(onCurveChange)
    var draggingIdx by remember { mutableIntStateOf(-1) }
    val gridColor = Outline
    val lineColor = Accent
    val nodeColor = TrackKeyframe

    fun speedToY(spd: Float, h: Float): Float {
        // Log-like visual scale so 0.25x..1x..4x sits centered at 1.0x
        val norm = if (spd <= 1f) (spd - 0.25f) / 0.75f * 0.5f else 0.5f + ((spd - 1f) / 3f).coerceIn(0f, 1f) * 0.5f
        return (1f - norm.coerceIn(0f, 1f)) * h
    }

    fun yToSpeed(py: Float, h: Float): Float {
        val norm = (1f - py / h).coerceIn(0f, 1f)
        val raw = if (norm <= 0.5f) 0.25f + (norm / 0.5f) * 0.75f else 1f + ((norm - 0.5f) / 0.5f) * 3f
        return ((raw * 20f).roundToInt() / 20f).coerceIn(MIN_SPEED, 4f)
    }

    Canvas(
        modifier.pointerInput(Unit) {
            detectDragGestures(
                onDragStart = { start ->
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    var best = -1
                    var bestDist = Float.MAX_VALUE
                    latestCurve.points.forEachIndexed { idx, pt ->
                        val px = pt.position * w
                        val py = speedToY(pt.speed, h)
                        val d = hypot(start.x - px, start.y - py)
                        if (d < bestDist) {
                            bestDist = d
                            best = idx
                        }
                    }
                    draggingIdx = best
                },
                onDragEnd = { draggingIdx = -1 },
                onDragCancel = { draggingIdx = -1 }
            ) { change, _ ->
                change.consume()
                val i = draggingIdx
                if (i !in latestCurve.points.indices) return@detectDragGestures
                val h = size.height.toFloat().coerceAtLeast(1f)
                val newSpd = yToSpeed(change.position.y, h)
                val updatedPts = latestCurve.points.mapIndexed { idx, pt ->
                    if (idx == i) pt.copy(speed = newSpd) else pt
                }
                latestChange(SpeedCurve(SpeedCurvePreset.Custom, updatedPts))
            }
        }
    ) {
        val w = size.width
        val h = size.height
        val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
        drawLine(gridColor, Offset(0f, h * 0.5f), Offset(w, h * 0.5f), 1.dp.toPx(), pathEffect = dash)

        val path = Path()
        val steps = 48
        for (s in 0..steps) {
            val u = s.toFloat() / steps
            val spd = curve.speedAt(u)
            val px = u * w
            val py = speedToY(spd, h)
            if (s == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        drawPath(path, lineColor, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))

        curve.points.forEach { pt ->
            val cx = pt.position * w
            val cy = speedToY(pt.speed, h)
            drawCircle(nodeColor, 6.5.dp.toPx(), Offset(cx, cy))
            drawCircle(Color.Black, 2.5.dp.toPx(), Offset(cx, cy))
        }
    }
}

/** Multi-layer overlay manager for Text, Sticker, Shape, Effect, Image, and Audio layers. */
@Composable
internal fun LayersPanel(
    edit: Edit,
    change: (Edit) -> Unit,
    positionMs: () -> Long,
    seek: (Long) -> Unit
) {
    val bridge = LocalStudioBridge.current
    val panelCtx = LocalEditorPanelContext.current
    val startAt = positionMs().coerceIn(0L, edit.effectiveLength)
    val defaultSpan = 3000L.coerceAtMost((edit.duration - startAt).coerceAtLeast(1000L))

    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = {
                bridge.pickImageLayer?.invoke { uri ->
                    val id = "img-${UUID.randomUUID().toString().take(8)}"
                    val layer = Layer(
                        id = id,
                        kind = LayerKind.Image,
                        name = "Overlay ${edit.layers.count { it.kind == LayerKind.Image } + 1}",
                        startMs = startAt,
                        endMs = startAt + defaultSpan,
                        zIndex = (edit.layers.maxOfOrNull { it.zIndex } ?: 0) + 1,
                        sourceUri = uri
                    )
                    edit.addLayer(layer)?.let {
                        change(it)
                        panelCtx.selectLayer(id)
                    }
                }
            },
            enabled = edit.layers.size < MAX_LAYERS && bridge.pickImageLayer != null,
            shape = RoundedCornerShape(10.dp)
        ) { Text("+ Image", fontSize = 12.sp) }

        FilledTonalButton(
            onClick = {
                val id = "text-${UUID.randomUUID().toString().take(8)}"
                val layer = Layer(
                    id = id,
                    kind = LayerKind.Text,
                    name = "Text ${edit.layers.count { it.kind == LayerKind.Text } + 1}",
                    startMs = startAt,
                    endMs = startAt + defaultSpan,
                    zIndex = (edit.layers.maxOfOrNull { it.zIndex } ?: 0) + 1,
                    text = "Caption",
                    textAnimation = TitleAnimation.Slide
                )
                edit.addLayer(layer)?.let {
                    change(it)
                    panelCtx.selectLayer(id)
                }
            },
            enabled = edit.layers.size < MAX_LAYERS,
            shape = RoundedCornerShape(10.dp)
        ) { Text("+ Text", fontSize = 12.sp) }

        FilledTonalButton(
            onClick = {
                val id = "shape-${UUID.randomUUID().toString().take(8)}"
                val layer = Layer(
                    id = id,
                    kind = LayerKind.Shape,
                    name = "Shape ${edit.layers.count { it.kind == LayerKind.Shape } + 1}",
                    startMs = startAt,
                    endMs = startAt + defaultSpan,
                    zIndex = (edit.layers.maxOfOrNull { it.zIndex } ?: 0) + 1,
                    shapeKind = ShapeKind.RoundedRect,
                    shapeColor = titleColors[1]
                )
                edit.addLayer(layer)?.let {
                    change(it)
                    panelCtx.selectLayer(id)
                }
            },
            enabled = edit.layers.size < MAX_LAYERS,
            shape = RoundedCornerShape(10.dp)
        ) { Text("+ Shape", fontSize = 12.sp) }

        OutlinedButton(
            onClick = {
                bridge.pickAudioLayer?.invoke { uri, durMs ->
                    val id = "audio-${UUID.randomUUID().toString().take(8)}"
                    val endAt = (startAt + durMs.coerceAtLeast(1000L)).coerceAtMost(maxOf(edit.effectiveLength, startAt + 10_000L))
                    val layer = Layer(
                        id = id,
                        kind = LayerKind.Audio,
                        name = "Audio ${edit.layers.count { it.kind == LayerKind.Audio } + 1}",
                        startMs = startAt,
                        endMs = endAt,
                        zIndex = (edit.layers.maxOfOrNull { it.zIndex } ?: 0) + 1,
                        sourceUri = uri
                    )
                    edit.addLayer(layer)?.let {
                        change(it)
                        panelCtx.selectLayer(id)
                    }
                }
            },
            enabled = edit.layers.size < MAX_LAYERS && bridge.pickAudioLayer != null,
            shape = RoundedCornerShape(10.dp)
        ) { Text("+ Audio", fontSize = 12.sp) }
    }

    if (edit.layers.isEmpty()) {
        Text(
            "Stack image overlays, animated text, stickers, shapes, GPU effects, or extra audio tracks.",
            color = Muted,
            fontSize = 12.5.sp,
            modifier = Modifier.padding(top = 6.dp)
        )
        return
    }

    val ordered = remember(edit.layers) { edit.layers.sortedByDescending { it.zIndex } }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ordered.forEach { layer ->
            val isSelected = panelCtx.selectedLayerId == layer.id
            Column(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SurfaceColor)
                    .border(if (isSelected) 1.5.dp else 1.dp, if (isSelected) Accent else Outline, RoundedCornerShape(12.dp))
                    .clickable { panelCtx.selectLayer(layer.id); seek(layer.startMs) }
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${layer.name} · ${layer.kind.name}",
                        Modifier.weight(1f),
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text("${clockTime(layer.startMs)}–${clockTime(layer.endMs)}", color = Muted, fontSize = 11.sp)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    ActionIcon(Glyph.Up, "Move ${layer.name} forward", width = 34) {
                        edit.updateLayer(layer.id) { it.copy(zIndex = it.zIndex + 1) }?.let(change)
                    }
                    ActionIcon(Glyph.Down, "Move ${layer.name} backward", width = 34) {
                        edit.updateLayer(layer.id) { it.copy(zIndex = it.zIndex - 1) }?.let(change)
                    }
                    ActionIcon(if (layer.visible) Glyph.Eye else Glyph.Hidden, "Toggle visibility", width = 34) {
                        edit.updateLayer(layer.id) { it.copy(visible = !it.visible) }?.let(change)
                    }
                    TextButton(onClick = {
                        val modes = BlendMode.entries
                        val next = modes[(modes.indexOf(layer.blendMode) + 1) % modes.size]
                        edit.updateLayer(layer.id) { it.copy(blendMode = next) }?.let(change)
                    }) { Text("Blend: ${layer.blendMode.name}", fontSize = 11.sp) }
                    Spacer(Modifier.weight(1f))
                    ActionIcon(Glyph.Delete, "Delete ${layer.name}", width = 34) {
                        edit.removeLayer(layer.id)?.let {
                            change(it)
                            if (panelCtx.selectedLayerId == layer.id) panelCtx.selectLayer(null)
                        }
                    }
                }
                if (isSelected) {
                    if (layer.kind == LayerKind.Text) {
                        OutlinedTextField(
                            value = layer.text,
                            onValueChange = { txt ->
                                if (txt.length <= 200) edit.updateLayer(layer.id) { it.copy(text = txt) }?.let(change)
                            },
                            label = { Text("Overlay text") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        ChipRow(TitleAnimation.entries, layer.textAnimation, { it.name }) { anim ->
                            edit.updateLayer(layer.id) { it.copy(textAnimation = anim) }?.let(change)
                        }
                    } else if (layer.kind == LayerKind.Shape) {
                        ChipRow(ShapeKind.entries, layer.shapeKind, { it.name }) { kind ->
                            edit.updateLayer(layer.id) { it.copy(shapeKind = kind) }?.let(change)
                        }
                    } else if (layer.kind == LayerKind.Audio) {
                        FloatRow("Volume", layer.volume * 100f, 0f..200f, { "${it.roundToInt()}%" }) { vol ->
                            edit.updateLayer(layer.id) { it.copy(volume = vol / 100f) }?.let(change)
                        }
                        FloatRow("Fade In", layer.fadeInMs / 1000f, 0f..5f, { "%.1fs".format(java.util.Locale.US, it) }) { s ->
                            edit.updateLayer(layer.id) { it.copy(fadeInMs = (s * 1000).roundToInt()) }?.let(change)
                        }
                        FloatRow("Fade Out", layer.fadeOutMs / 1000f, 0f..5f, { "%.1fs".format(java.util.Locale.US, it) }) { s ->
                            edit.updateLayer(layer.id) { it.copy(fadeOutMs = (s * 1000).roundToInt()) }?.let(change)
                        }
                    }
                    if (layer.kind != LayerKind.Audio && layer.kind != LayerKind.Effect) {
                        FloatRow("Scale", layer.transform.scale, 0.2f..2.5f, { "${(it * 100).roundToInt()}%" }) { s ->
                            edit.updateLayer(layer.id) { it.copy(transform = it.transform.copy(scale = s)) }?.let(change)
                        }
                        FloatRow("Opacity", layer.transform.opacity, 0f..1f, { "${(it * 100).roundToInt()}%" }) { o ->
                            edit.updateLayer(layer.id) { it.copy(transform = it.transform.copy(opacity = o)) }?.let(change)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FloatRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    format: (Float) -> String,
    onChange: (Float) -> Unit
) {
    val (name, number) = with(LocalDensity.current) {
        12.sp.toDp().let { (it * 6.2f).coerceAtLeast(74.dp) to (it * 4.0f).coerceAtLeast(48.dp) }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(name), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            modifier = Modifier.weight(1f).semantics { contentDescription = label }
        )
        Text(
            format(value),
            Modifier.width(number),
            color = Accent,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.End
        )
    }
}

@Composable
private fun PanelLabel(text: String) {
    Text(
        text,
        Modifier.padding(top = 6.dp, bottom = 2.dp).semantics { heading() },
        color = Muted,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold
    )
}

@Composable
private fun <T> ChipRow(items: List<T>, chosen: T, label: (T) -> String, pick: (T) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEach { item ->
            val on = item == chosen
            FilterChip(
                on,
                { pick(item) },
                { Text(label(item), fontSize = 12.sp) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedLabelColor = Accent,
                    selectedContainerColor = AccentSoft
                ),
                leadingIcon = if (on) {{ Mark(Glyph.Check, 14, Accent) }} else null
            )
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
            Image(
                image,
                edit.title,
                Modifier.align(BiasAlignment(col - 1f, row - 1f))
                    .padding(horizontal = (w * .06f).toDp(), vertical = (h * .09f).toDp())
                    .size(image.width.toDp(), image.height.toDp())
                    .graphicsLayer {
                        alpha = frame.alpha
                        scaleX = frame.scale
                        scaleY = frame.scale
                        translationY = -frame.rise * h
                    }
            )
        }
    }
}

/** Renders active overlay layers (Text, Stickers, Shapes, Keyed/Masked Images) in the live preview. */
@Composable
internal fun LayerPreview(edit: Edit, position: () -> Long) {
    val hasVisuals = edit.layers.any {
        it.visible && it.kind != LayerKind.Audio && it.kind != LayerKind.Video && it.kind != LayerKind.Effect
    }
    if (!hasVisuals) return
    val context = LocalContext.current
    val art = remember(context) { LayerArt(context.applicationContext) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = constraints.maxWidth.coerceAtMost(720)
        val h = constraints.maxHeight.coerceAtMost(720)
        if (w <= 0 || h <= 0) return@BoxWithConstraints
        val bucket by remember(position, edit.layers) {
            derivedStateOf {
                val ms = position().coerceAtLeast(0L)
                val animated = edit.layers.any {
                    it.keyframes.isNotEmpty() || (it.kind == LayerKind.Text && it.textAnimation != TitleAnimation.None)
                }
                if (animated) ms / 40L else ms / 200L
            }
        }
        val composite = remember(edit, w, h, bucket) {
            art.renderComposite(edit, w, h, position().coerceAtLeast(0L)).asImageBitmap()
        }
        Image(composite, null, Modifier.fillMaxSize())
    }
}

private fun shapeLabel(s: MaskShape) = when (s) {
    MaskShape.LinearGradient -> "Linear"
    else -> s.name
}

private fun transitionLabel(t: TransitionType) = when (t) {
    TransitionType.CrossFade -> "Crossfade"
    TransitionType.DipToBlack -> "Dip to Black"
    TransitionType.SlideLeft -> "Slide Left"
    TransitionType.SlideRight -> "Slide Right"
    TransitionType.WipeLeft -> "Wipe"
    TransitionType.ZoomIn -> "Zoom"
    TransitionType.None -> "None"
}

private fun propertyLabel(p: KeyframeProperty) = when (p) {
    KeyframeProperty.PositionX -> "Pos X"
    KeyframeProperty.PositionY -> "Pos Y"
    else -> p.name
}

private fun propertyRange(p: KeyframeProperty): ClosedFloatingPointRange<Float> = when (p) {
    KeyframeProperty.PositionX, KeyframeProperty.PositionY -> -1f..1f
    KeyframeProperty.Scale -> 0.2f..2.5f
    KeyframeProperty.Rotation -> -180f..180f
    KeyframeProperty.Opacity -> 0f..1f
    KeyframeProperty.Volume -> 0f..2f
    KeyframeProperty.Brightness, KeyframeProperty.Contrast, KeyframeProperty.Saturation -> -100f..100f
}

private fun defaultPropertyValue(edit: Edit, p: KeyframeProperty): Float = when (p) {
    KeyframeProperty.PositionX -> 0f
    KeyframeProperty.PositionY -> 0f
    KeyframeProperty.Scale -> 1f
    KeyframeProperty.Rotation -> 0f
    KeyframeProperty.Opacity -> 1f
    KeyframeProperty.Volume -> edit.videoGain / 100f
    KeyframeProperty.Brightness -> edit.brightness.toFloat()
    KeyframeProperty.Contrast -> edit.contrast.toFloat()
    KeyframeProperty.Saturation -> edit.saturation.toFloat()
}

private fun formatPropertyValue(p: KeyframeProperty, v: Float): String = when (p) {
    KeyframeProperty.PositionX, KeyframeProperty.PositionY -> "${(v * 100).roundToInt()}%"
    KeyframeProperty.Scale, KeyframeProperty.Opacity, KeyframeProperty.Volume -> "${(v * 100).roundToInt()}%"
    KeyframeProperty.Rotation -> "${v.roundToInt()}°"
    KeyframeProperty.Brightness, KeyframeProperty.Contrast, KeyframeProperty.Saturation -> "${v.roundToInt()}"
}
