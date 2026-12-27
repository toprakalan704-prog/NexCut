package dev.nexcut.studio.editor

import androidx.compose.foundation.*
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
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
import kotlin.math.roundToInt

private val colorNames = listOf("White", "Lavender", "Blue", "Pink", "Mint", "Amber")
private val positionNames = listOf(
    "Top left", "Top", "Top right", "Left", "Center", "Right",
    "Bottom left", "Bottom", "Bottom right"
)

@Composable
internal fun TextPanel(edit: Edit, change: (Edit) -> Unit) {
    OutlinedTextField(
        edit.title,
        { if (it.length <= 120) change(edit.copy(title = it)) },
        label = { Text("Title") },
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    )
    PanelLabel("Style")
    ChipRow(TitleStyle.entries, edit.titleStyle, { it.name }) { change(edit.copy(titleStyle = it)) }
    PanelLabel("Color")
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        titleColors.forEachIndexed { i, argb ->
            val chosen = edit.titleColor == argb
            Box(
                Modifier.size(44.dp).clip(CircleShape)
                    .selectable(chosen, role = Role.RadioButton) { change(edit.copy(titleColor = argb)) }
                    .semantics { contentDescription = colorNames[i] },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier.size(30.dp).clip(CircleShape).background(Color(argb))
                        .border(if (chosen) 3.dp else 1.dp, if (chosen) Accent else Outline, CircleShape)
                )
            }
        }
    }
    PanelLabel("Position")
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (row in 0..2) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (col in 0..2) {
                val p = row * 3 + col
                val chosen = edit.titlePosition == p
                Box(
                    Modifier.size(width = 52.dp, height = 34.dp).clip(RoundedCornerShape(8.dp))
                        .background(if (chosen) NavyDeep else SurfaceColor)
                        .border(1.dp, if (chosen) Accent else Outline, RoundedCornerShape(8.dp))
                        .selectable(chosen, role = Role.RadioButton) { change(edit.copy(titlePosition = p)) }
                        .semantics { contentDescription = positionNames[p] },
                    contentAlignment = BiasAlignment(col - 1f, row - 1f)
                ) {
                    Box(
                        Modifier.padding(6.dp).size(width = 16.dp, height = 4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (chosen) Accent else Muted)
                    )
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
    OutlinedButton(music, shape = RoundedCornerShape(12.dp)) {
        Text(if (edit.audio == null) "Add music" else "Replace music")
    }
    Text("Original video sound · ${edit.videoGain}%", fontWeight = FontWeight.Medium)
    Slider(edit.videoGain.toFloat(), { change(edit.copy(videoGain = it.toInt())) }, valueRange = 0f..100f)
    if (edit.audio != null) {
        Text("Music · ${edit.audioGain}%", fontWeight = FontWeight.Medium)
        Slider(edit.audioGain.toFloat(), { change(edit.copy(audioGain = it.toInt())) }, valueRange = 0f..100f)
        Row {
            TextButton({ change(edit.copy(audio = null)) }) { Text("Remove music") }
            TextButton({ change(edit.copy(videoGain = 0)) }) { Text("Mute original sound") }
        }
        Row(
            Modifier.fillMaxWidth()
                .toggleable(edit.duckMusic, role = Role.Switch, onValueChange = { change(edit.copy(duckMusic = it)) })
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("Auto-duck music", fontWeight = FontWeight.Medium)
                Text("Lowers music automatically when the video has sound.", color = Muted, fontSize = 12.sp)
            }
            Switch(edit.duckMusic, null)
        }
    }
    PanelLabel("Fade in and out")
    ChipRow(fadeChoices, edit.fadeMs, { if (it == 0) "Off" else "${it / 1000f}".removeSuffix(".0") + "s" }) {
        change(edit.copy(fadeMs = it))
    }
    Row(
        Modifier.fillMaxWidth()
            .toggleable(edit.autoLevel, role = Role.Switch, onValueChange = { change(edit.copy(autoLevel = it)) })
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text("Auto Level", fontWeight = FontWeight.Medium)
            Text("Evens out quiet and loud parts of the mix.", color = Muted, fontSize = 12.sp)
        }
        Switch(edit.autoLevel, null)
    }
    Text("Fade and Auto Level are applied when you export.", color = Muted, fontSize = 13.sp)
}

/** Shape of the exported video. The preview frame changes with it. */
@Composable
internal fun CanvasPanel(edit: Edit, change: (Edit) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        dev.nexcut.studio.Canvas.entries.forEach { item ->
            val on = edit.canvas == item
            Column(
                Modifier.width(74.dp).clip(RoundedCornerShape(14.dp))
                    .background(if (on) NavyDeep else SurfaceColor)
                    .border(if (on) 2.dp else 1.dp, if (on) Accent else Outline, RoundedCornerShape(14.dp))
                    .selectable(on, role = Role.RadioButton) { change(edit.copy(canvas = item)) }
                    .padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val shape = item.ratio ?: 1.5f
                Box(Modifier.height(28.dp), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier.size(
                            if (shape >= 1f) 32.dp else 28.dp * shape,
                            if (shape >= 1f) 32.dp / shape else 28.dp
                        ).border(2.dp, if (on) Accent else Muted, RoundedCornerShape(4.dp))
                    )
                }
                Text(item.label, fontSize = 12.sp, color = if (on) Accent else Ink, fontWeight = FontWeight.Medium)
            }
        }
    }
    if (edit.canvas.ratio != null) {
        Row(
            Modifier.fillMaxWidth()
                .toggleable(edit.fillCanvas, role = Role.Switch, onValueChange = { change(edit.copy(fillCanvas = it)) })
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("Fill the frame", fontWeight = FontWeight.Medium)
                Text(
                    if (edit.fillCanvas) "Crops the edges of your video."
                    else "Shows the whole video with black bars.",
                    color = Muted,
                    fontSize = 13.sp
                )
            }
            Switch(edit.fillCanvas, null)
        }
    } else {
        Text("The export keeps your video's own shape.", color = Muted, fontSize = 13.sp)
    }
}

/** Looks and sliders. The preview and the export use the same color math. */
@Composable
internal fun AdjustPanel(edit: Edit, change: (Edit) -> Unit) {
    PanelLabel("Look")
    ChipRow(Look.entries, edit.look, { it.name }) { change(edit.copy(look = it)) }
    Amount("Brightness", edit.brightness) { change(edit.copy(brightness = it)) }
    Amount("Contrast", edit.contrast) { change(edit.copy(contrast = it)) }
    Amount("Saturation", edit.saturation) { change(edit.copy(saturation = it)) }
    if (!ColorMath.isNeutral(edit)) {
        TextButton({ change(edit.copy(look = Look.None, brightness = 0, contrast = 0, saturation = 0)) }) {
            Text("Reset color")
        }
    }
}

/** Mask shapes, blend modes, and cut transitions between clips. */
@Composable
internal fun MaskAndTransitionPanel(edit: Edit, clipIndex: Int, change: (Edit) -> Unit) {
    val mask = edit.mask
    PanelLabel("Frame Mask")
    ChipRow(MaskShape.entries, mask.shape, { shapeLabel(it) }) { shape ->
        change(edit.copy(mask = mask.copy(shape = shape)))
    }
    if (mask.isActive) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(SurfaceColor)
                .border(1.dp, Outline, RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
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
                    .toggleable(mask.inverted, role = Role.Switch) {
                        change(edit.copy(mask = mask.copy(inverted = it)))
                    }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Invert mask", Modifier.weight(1f), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Switch(mask.inverted, null)
            }
        }
    }

    PanelLabel("Blend Mode")
    ChipRow(BlendMode.entries, edit.blendMode, { it.name }) { mode ->
        change(edit.copy(blendMode = mode))
    }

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
        Text("Split a clip on the timeline to add cut transitions.", color = Muted, fontSize = 12.sp)
    }
}

/** Keyframes & Easing Curve Editor matching the One UI mockup. */
@Composable
internal fun KeyframesPanel(
    edit: Edit,
    change: (Edit) -> Unit,
    positionMs: () -> Long,
    seek: (Long) -> Unit,
    snapEnabled: Boolean,
    onToggleSnap: () -> Unit
) {
    var selectedProperty by rememberSaveable { mutableStateOf(KeyframeProperty.Scale) }
    var selectedEasing by rememberSaveable { mutableStateOf(EasingType.EaseInOut) }
    var bezier by remember { mutableStateOf(CubicBezierCurve.EaseInOut) }

    val nowMs = positionMs().coerceIn(0L, edit.effectiveLength)
    val track = edit.keyframes.firstOrNull { it.property == selectedProperty }
    val nearbyKf = track?.keyframes?.firstOrNull { abs(it.timeMs - nowMs) <= 60L }

    LaunchedEffect(nearbyKf) {
        if (nearbyKf != null) {
            selectedEasing = nearbyKf.easing
            if (nearbyKf.bezier != null) bezier = nearbyKf.bezier!!
        }
    }

    val currentValue = remember(edit, selectedProperty, nowMs) {
        defaultPropertyValue(edit, selectedProperty).let { base ->
            track?.evaluate(nowMs, base) ?: base
        }
    }

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Keyframes & Easing", Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 15.sp)
        FilledTonalButton(
            onClick = {
                val targetTime = nearbyKf?.timeMs ?: nowMs
                val kf = Keyframe(
                    timeMs = targetTime,
                    value = currentValue,
                    easing = selectedEasing,
                    bezier = if (selectedEasing == EasingType.CubicBezier) bezier else null
                )
                change(edit.withKeyframe(selectedProperty, kf))
            },
            shape = RoundedCornerShape(12.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Text(if (nearbyKf != null) "Update" else "+ Keyframe", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
        if (nearbyKf != null) {
            TextButton(onClick = { change(edit.withoutKeyframe(selectedProperty, nearbyKf.timeMs)) }) {
                Text("Remove", color = Danger, fontSize = 12.sp)
            }
        }
    }

    // Easing curve preview card (matching android-keyframes.png)
    Box(
        Modifier.fillMaxWidth().height(126.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceColor)
            .border(1.dp, Outline, RoundedCornerShape(16.dp))
            .padding(14.dp)
    ) {
        EasingCurveCanvas(selectedEasing, bezier, Modifier.fillMaxSize())
    }

    // Easing pills + Snap chip
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        EasingType.entries.forEach { easing ->
            val on = selectedEasing == easing
            FilterChip(
                selected = on,
                onClick = {
                    selectedEasing = easing
                    if (easing == EasingType.CubicBezier) {
                        bezier = CubicBezierCurve.EaseInOut
                    }
                    if (nearbyKf != null) {
                        change(
                            edit.withKeyframe(
                                selectedProperty,
                                nearbyKf.copy(
                                    easing = easing,
                                    bezier = if (easing == EasingType.CubicBezier) bezier else null
                                )
                            )
                        )
                    }
                },
                label = { Text(easingLabel(easing), fontSize = 12.sp) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedLabelColor = OnAccent,
                    selectedContainerColor = Accent
                )
            )
        }
        FilterChip(
            selected = snapEnabled,
            onClick = onToggleSnap,
            label = { Text("Snap", fontSize = 12.sp) },
            colors = FilterChipDefaults.filterChipColors(
                selectedLabelColor = Accent,
                selectedContainerColor = NavyDeep
            )
        )
    }

    if (selectedEasing == EasingType.CubicBezier) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                FloatRow("P1 X", bezier.x1, 0f..1f, { "%.2f".format(java.util.Locale.US, it) }) { x1 ->
                    val next = bezier.copy(x1 = x1)
                    bezier = next
                    if (nearbyKf != null) change(edit.withKeyframe(selectedProperty, nearbyKf.copy(easing = EasingType.CubicBezier, bezier = next)))
                }
            }
            Column(Modifier.weight(1f)) {
                FloatRow("P2 X", bezier.x2, 0f..1f, { "%.2f".format(java.util.Locale.US, it) }) { x2 ->
                    val next = bezier.copy(x2 = x2)
                    bezier = next
                    if (nearbyKf != null) change(edit.withKeyframe(selectedProperty, nearbyKf.copy(easing = EasingType.CubicBezier, bezier = next)))
                }
            }
        }
    }

    PanelLabel("Property")
    ChipRow(KeyframeProperty.entries, selectedProperty, { propertyLabel(it) }) { selectedProperty = it }

    // Property value slider
    val range = propertyRange(selectedProperty)
    FloatRow(
        propertyLabel(selectedProperty),
        currentValue.coerceIn(range.start, range.endInclusive),
        range,
        { formatPropertyValue(selectedProperty, it) }
    ) { newVal ->
        val targetTime = nearbyKf?.timeMs ?: nowMs
        val kf = Keyframe(
            timeMs = targetTime,
            value = newVal,
            easing = selectedEasing,
            bezier = if (selectedEasing == EasingType.CubicBezier) bezier else null
        )
        change(edit.withKeyframe(selectedProperty, kf))
    }

    // Keyframe diamond bar
    val total = edit.effectiveLength.coerceAtLeast(1L)
    val kfs = track?.keyframes.orEmpty()
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(SurfaceColor)
            .border(1.dp, Outline, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${propertyLabel(selectedProperty)} keyframes", Modifier.weight(1f), fontSize = 12.sp, color = Muted)
            Text("${kfs.size}", fontSize = 12.sp, color = Accent, fontWeight = FontWeight.Bold)
        }
        BoxWithConstraints(Modifier.fillMaxWidth().height(26.dp), contentAlignment = Alignment.CenterStart) {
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
                    val accent = Accent
                    val navy = Navy
                    val onAccent = OnAccent
                    Canvas(Modifier.size(12.dp)) {
                        val r = size.minDimension / 2f
                        val p = Path().apply {
                            moveTo(r, 0f); lineTo(size.width, r); lineTo(r, size.height); lineTo(0f, r); close()
                        }
                        drawPath(p, if (active) accent else navy)
                        drawPath(p, if (active) onAccent else accent, style = Stroke(1.5.dp.toPx()))
                    }
                }
            }
        }
    }
}

@Composable
private fun EasingCurveCanvas(easing: EasingType, bezier: CubicBezierCurve, modifier: Modifier) {
    val gridColor = Outline
    val lineColor = Accent
    val handleColor = Sky
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        for (i in 0..4) {
            val x = w * i / 4f
            val y = h * i / 4f
            drawLine(gridColor, Offset(x, 0f), Offset(x, h), 1.dp.toPx())
            drawLine(gridColor, Offset(0f, y), Offset(w, y), 1.dp.toPx())
        }
        val activeBezier = when (easing) {
            EasingType.Linear -> CubicBezierCurve.Linear
            EasingType.EaseIn -> CubicBezierCurve.EaseIn
            EasingType.EaseOut -> CubicBezierCurve.EaseOut
            EasingType.EaseInOut -> CubicBezierCurve.EaseInOut
            EasingType.CubicBezier -> bezier
        }
        val curve = Path()
        val steps = 40
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            val yVal = Easing.evaluate(t, easing, activeBezier)
            val px = t * w
            val py = (1f - yVal) * h
            if (i == 0) curve.moveTo(px, py) else curve.lineTo(px, py)
        }
        drawPath(curve, lineColor, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))

        // Control handle guides
        val p0 = Offset(0f, h)
        val p1 = Offset(activeBezier.x1 * w, (1f - activeBezier.y1) * h)
        val p2 = Offset(activeBezier.x2 * w, (1f - activeBezier.y2) * h)
        val p3 = Offset(w, 0f)
        drawLine(handleColor.copy(alpha = 0.6f), p0, p1, 1.2.dp.toPx())
        drawLine(handleColor.copy(alpha = 0.6f), p3, p2, 1.2.dp.toPx())
        listOf(p0, p1, p2, p3).forEach { pt ->
            drawCircle(lineColor, 4.5.dp.toPx(), pt)
            drawCircle(Color.White, 2.dp.toPx(), pt)
        }
    }
}

/** Multi-layer manager for Text, Shape, Image, and Audio overlay layers. */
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
        FilledTonalButton(
            onClick = {
                val id = "layer-${UUID.randomUUID().toString().take(8)}"
                val layer = Layer(
                    id = id,
                    kind = LayerKind.Text,
                    name = "Text ${edit.layers.count { it.kind == LayerKind.Text } + 1}",
                    startMs = startAt,
                    endMs = startAt + defaultSpan,
                    zIndex = (edit.layers.maxOfOrNull { it.zIndex } ?: 0) + 1,
                    text = "Caption"
                )
                edit.addLayer(layer)?.let {
                    change(it)
                    panelCtx.selectLayer(id)
                }
            },
            enabled = edit.layers.size < MAX_LAYERS,
            shape = RoundedCornerShape(12.dp)
        ) { Text("+ Text", fontSize = 12.sp) }

        FilledTonalButton(
            onClick = {
                val id = "layer-${UUID.randomUUID().toString().take(8)}"
                val layer = Layer(
                    id = id,
                    kind = LayerKind.Shape,
                    name = "Shape ${edit.layers.count { it.kind == LayerKind.Shape } + 1}",
                    startMs = startAt,
                    endMs = startAt + defaultSpan,
                    zIndex = (edit.layers.maxOfOrNull { it.zIndex } ?: 0) + 1,
                    shapeKind = ShapeKind.RoundedRect
                )
                edit.addLayer(layer)?.let {
                    change(it)
                    panelCtx.selectLayer(id)
                }
            },
            enabled = edit.layers.size < MAX_LAYERS,
            shape = RoundedCornerShape(12.dp)
        ) { Text("+ Shape", fontSize = 12.sp) }

        OutlinedButton(
            onClick = {
                bridge.pickImageLayer?.invoke { uri ->
                    val id = "layer-${UUID.randomUUID().toString().take(8)}"
                    val layer = Layer(
                        id = id,
                        kind = LayerKind.Image,
                        name = "Image ${edit.layers.count { it.kind == LayerKind.Image } + 1}",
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
            shape = RoundedCornerShape(12.dp)
        ) { Text("+ Image", fontSize = 12.sp) }

        OutlinedButton(
            onClick = {
                bridge.pickAudioLayer?.invoke { uri, durMs ->
                    val id = "layer-${UUID.randomUUID().toString().take(8)}"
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
            shape = RoundedCornerShape(12.dp)
        ) { Text("+ Audio", fontSize = 12.sp) }
    }

    if (edit.layers.isEmpty()) {
        Text(
            "No overlay layers yet. Add Text, Shape, Image, or Audio layers to stack above the timeline.",
            color = Muted,
            fontSize = 13.sp,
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
                    .clip(RoundedCornerShape(14.dp))
                    .background(SurfaceColor)
                    .border(
                        if (isSelected) 1.5.dp else 1.dp,
                        if (isSelected) Accent else Outline,
                        RoundedCornerShape(14.dp)
                    )
                    .clickable { panelCtx.selectLayer(layer.id); seek(layer.startMs) }
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${layer.name} · ${layer.kind.name}",
                        Modifier.weight(1f),
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "${clockTime(layer.startMs)}–${clockTime(layer.endMs)}",
                        color = Muted,
                        fontSize = 11.sp
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = { edit.moveLayer(layer.id, (layer.startMs - 500L).coerceAtLeast(0L))?.let(change) },
                        enabled = layer.startMs > 0L,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                    ) { Text("-0.5s", fontSize = 11.sp) }
                    TextButton(
                        onClick = { edit.moveLayer(layer.id, layer.startMs + 500L)?.let(change) },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                    ) { Text("+0.5s", fontSize = 11.sp) }
                    TextButton(
                        onClick = {
                            if (layer.lengthMs > 1000L) edit.trimLayer(layer.id, layer.startMs, layer.endMs - 500L)?.let(change)
                        },
                        enabled = layer.lengthMs > 1000L,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                    ) { Text("Shorter", fontSize = 11.sp) }
                    TextButton(
                        onClick = { edit.trimLayer(layer.id, layer.startMs, layer.endMs + 500L)?.let(change) },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                    ) { Text("Longer", fontSize = 11.sp) }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    ActionIcon(Glyph.Up, "Move ${layer.name} forward", width = 36) {
                        edit.updateLayer(layer.id) { it.copy(zIndex = it.zIndex + 1) }?.let(change)
                    }
                    ActionIcon(Glyph.Down, "Move ${layer.name} backward", width = 36) {
                        edit.updateLayer(layer.id) { it.copy(zIndex = it.zIndex - 1) }?.let(change)
                    }
                    ActionIcon(if (layer.visible) Glyph.Eye else Glyph.Hidden, "Toggle visibility", width = 36) {
                        edit.updateLayer(layer.id) { it.copy(visible = !it.visible) }?.let(change)
                    }
                    TextButton(onClick = {
                        val modes = BlendMode.entries
                        val next = modes[(modes.indexOf(layer.blendMode) + 1) % modes.size]
                        edit.updateLayer(layer.id) { it.copy(blendMode = next) }?.let(change)
                    }) { Text("Blend: ${layer.blendMode.name}", fontSize = 11.sp) }
                    Spacer(Modifier.weight(1f))
                    ActionIcon(Glyph.Delete, "Delete ${layer.name}", width = 36) {
                        edit.removeLayer(layer.id)?.let(change)
                    }
                }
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
                } else if (layer.kind == LayerKind.Shape) {
                    ChipRow(ShapeKind.entries, layer.shapeKind, { it.name }) { kind ->
                        edit.updateLayer(layer.id) { it.copy(shapeKind = kind) }?.let(change)
                    }
                } else if (layer.kind == LayerKind.Audio) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Volume ${(layer.volume * 100).roundToInt()}%", Modifier.weight(1f), fontSize = 12.sp)
                        TextButton(onClick = {
                            edit.updateLayer(layer.id) { it.copy(muted = !it.muted) }?.let(change)
                        }) { Text(if (layer.muted) "Unmute" else "Mute", fontSize = 12.sp) }
                    }
                }
            }
        }
    }
}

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
    PanelLabel("Clip ${idx + 1} Speed (exported)")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(0.25f, 0.5f, 1f, 1.5f, 2f, 4f).forEach { spd ->
            val on = abs(clip.speed - spd) < 0.01f
            FilterChip(
                selected = on,
                onClick = { edit.setClipSpeed(idx, spd)?.let(change) },
                label = { Text("${spd.toString().removeSuffix(".0")}x") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedLabelColor = Accent,
                    selectedContainerColor = NavyDeep
                ),
                leadingIcon = if (on) {{ Mark(Glyph.Check, 16, Accent) }} else null
            )
        }
    }
    FloatRow("Fine speed", clip.speed, MIN_SPEED..MAX_SPEED, { "%.2fx".format(java.util.Locale.US, it) }) { spd ->
        edit.setClipSpeed(idx, (spd * 20f).roundToInt() / 20f)?.let(change)
    }

    PanelLabel("Preview Speed (playback only)")
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        listOf(0.5f, 1f, 1.5f, 2f).forEach { value ->
            FilterChip(
                previewSpeed == value,
                { updatePreviewSpeed(value) },
                { Text(value.toString().removeSuffix(".0") + "x") },
                Modifier.padding(end = 6.dp),
                colors = FilterChipDefaults.filterChipColors(
                    selectedLabelColor = Accent,
                    selectedContainerColor = NavyDeep
                ),
                leadingIcon = if (value == previewSpeed) {{ Mark(Glyph.Check, 16, Accent) }} else null
            )
        }
    }
}

@Composable
private fun Amount(label: String, value: Int, change: (Int) -> Unit) {
    val (name, number) = with(LocalDensity.current) {
        13.sp.toDp().let { (it * 5.9f).coerceAtLeast(84.dp) to (it * 3f).coerceAtLeast(44.dp) }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(name), fontSize = 13.sp, maxLines = 1)
        Slider(
            value.toFloat(),
            { change(it.toInt()) },
            Modifier.weight(1f).semantics { contentDescription = label },
            valueRange = -100f..100f
        )
        Text(
            if (value > 0) "+$value" else "$value",
            Modifier.width(number),
            color = if (value == 0) Muted else Accent,
            fontSize = 13.sp,
            textAlign = TextAlign.End
        )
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
        12.sp.toDp().let { (it * 6.2f).coerceAtLeast(78.dp) to (it * 4.0f).coerceAtLeast(52.dp) }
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
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.End
        )
    }
}

@Composable
private fun PanelLabel(text: String) {
    Text(text, Modifier.padding(top = 6.dp).semantics { heading() }, color = Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun <T> ChipRow(items: List<T>, chosen: T, label: (T) -> String, pick: (T) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEach { item ->
            val on = item == chosen
            FilterChip(
                on,
                { pick(item) },
                { Text(label(item)) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedLabelColor = Accent,
                    selectedContainerColor = NavyDeep
                ),
                leadingIcon = if (on) {{ Mark(Glyph.Check, 16, Accent) }} else null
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

/** Renders active mask matte and overlay layers (Text, Shape, Image) in the live preview. */
@Composable
internal fun LayerPreview(edit: Edit, position: () -> Long) {
    val hasVisuals = edit.mask.isActive ||
        edit.layers.any { it.visible && it.kind != LayerKind.Audio && it.kind != LayerKind.Video }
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
                if (edit.layers.any { it.keyframes.isNotEmpty() }) ms / 50L else ms / 250L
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

private fun easingLabel(e: EasingType) = when (e) {
    EasingType.Linear -> "Linear"
    EasingType.EaseIn -> "Ease In"
    EasingType.EaseOut -> "Ease Out"
    EasingType.EaseInOut -> "Ease In/Out"
    EasingType.CubicBezier -> "Bezier"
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
