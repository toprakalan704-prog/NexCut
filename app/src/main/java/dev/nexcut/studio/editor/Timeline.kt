package dev.nexcut.studio.editor

import android.graphics.Bitmap
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.nexcut.studio.*
import dev.nexcut.studio.ui.theme.*
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

internal data class Wave(val peaks: FloatArray, val length: Long)

/** Commands around the timeline. Each control is enabled only when it can act on the current edit. */
internal data class TimelineTools(
    val canSplit: Boolean = false,
    val split: () -> Unit = {},
    val canDelete: Boolean = false,
    val delete: () -> Unit = {},
    val canCopy: Boolean = false,
    val copy: () -> Unit = {},
    val canMoveEarlier: Boolean = false,
    val canMoveLater: Boolean = false,
    val move: (Int) -> Unit = {},
    val canUndo: Boolean = false,
    val undo: () -> Unit = {},
    val canRedo: Boolean = false,
    val redo: () -> Unit = {},
    /** New in and out points (source time) for a clip, from the trim handles. */
    val trim: (Int, Long, Long) -> Unit = { _, _, _ -> },
    val hidden: Set<Glyph> = emptySet(),
    val toggle: (Glyph) -> Unit = {},
    val editable: Boolean = true,
    /** Opens the tool that fills an empty lane. */
    val add: (Glyph) -> Unit = {},
    val snapEnabled: Boolean = true,
    val toggleSnap: () -> Unit = {},
    val selectTransition: (Int) -> Unit = {},
    val moveLayer: (String, Long) -> Unit = { _, _ -> },
    val trimLayer: (String, Long, Long) -> Unit = { _, _, _ -> },
    val selectLayer: (String) -> Unit = {},
    val selectedLayerId: String? = null
)

private val TitleHeight = 36.dp
private val LayerHeight = 34.dp
private val VideoHeight = 64.dp
private val AudioHeight = 46.dp
private val LaneGap = 5.dp

/** Shortest clip the trim handles allow; easier to grab again than the engine's minimum. */
private const val MIN_TRIM_MS = MIN_CLIP_MS * 5

@Composable
internal fun Timeline(
    edit: Edit,
    position: () -> Long,
    seek: (Long) -> Unit,
    frames: List<Bitmap>,
    wave: Wave?,
    scrubStart: () -> Unit = {},
    scrub: (Long) -> Unit = seek,
    scrubEnd: (Long) -> Unit = seek,
    tools: TimelineTools = TimelineTools(),
    low: Boolean = false
) {
    val TitleLane = if (low) 28.dp else TitleHeight
    val LayerLane = if (low) 26.dp else LayerHeight
    val VideoLane = if (low) 48.dp else VideoHeight
    val AudioLane = if (low) 32.dp else AudioHeight
    var zoom by rememberSaveable { mutableFloatStateOf(1f) }
    val length = edit.effectiveLength.coerceAtLeast(1L)
    val density = LocalDensity.current
    val go by rememberUpdatedState(seek)
    val dragStart by rememberUpdatedState(scrubStart)
    val drag by rememberUpdatedState(scrub)
    val dragEnd by rememberUpdatedState(scrubEnd)
    val shape = RoundedCornerShape(10.dp)
    val rulerHeight = (30 * density.fontScale.coerceAtLeast(1f)).dp
    var activeSnap by remember { mutableStateOf<SnapPoint?>(null) }

    HorizontalDivider(color = Outline)

    // Edit bar: clip commands, history, magnetic snap toggle, and zoom.
    BoxWithConstraints(Modifier.fillMaxWidth().background(SurfaceColor)) {
        val narrow = maxWidth < 440.dp
        val w = if (narrow) 36 else 42
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).widthIn(min = maxWidth)
                .padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ActionIcon(Glyph.Split, "Split clip at playhead", tools.editable && tools.canSplit, w, tools.split)
            ActionIcon(Glyph.Delete, "Delete clip at playhead", tools.editable && tools.canDelete, w, tools.delete)
            ActionIcon(Glyph.Copy, "Duplicate clip at playhead", tools.editable && tools.canCopy, w, tools.copy)
            ActionIcon(Glyph.Earlier, "Move clip earlier", tools.editable && tools.canMoveEarlier, w) { tools.move(-1) }
            ActionIcon(Glyph.Later, "Move clip later", tools.editable && tools.canMoveLater, w) { tools.move(1) }
            Box(Modifier.padding(horizontal = 4.dp).size(1.dp, 22.dp).background(Outline))
            ActionIcon(Glyph.Undo, "Undo", tools.editable && tools.canUndo, w, tools.undo)
            ActionIcon(Glyph.Redo, "Redo", tools.editable && tools.canRedo, w, tools.redo)
            Box(Modifier.padding(horizontal = 4.dp).size(1.dp, 22.dp).background(Outline))
            Row(
                Modifier.height(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (tools.snapEnabled) NavyDeep else Color.Transparent)
                    .border(
                        1.dp,
                        if (tools.snapEnabled) Accent.copy(alpha = 0.65f) else Outline,
                        RoundedCornerShape(10.dp)
                    )
                    .clickable(role = Role.Switch, onClick = tools.toggleSnap)
                    .semantics {
                        contentDescription = "Magnetic snap"
                        stateDescription = if (tools.snapEnabled) "On" else "Off"
                    }
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Mark(Glyph.Snap, 16, if (tools.snapEnabled) Accent else Muted)
                if (!narrow) {
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "Snap",
                        color = if (tools.snapEnabled) Accent else Muted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            Spacer(Modifier.weight(1f).widthIn(min = 6.dp))
            ActionIcon(Glyph.Minus, "Zoom out", zoom > 1f, w) { zoom = (zoom - .5f).coerceAtLeast(1f) }
            if (!narrow) {
                Text(
                    "${(zoom * 10).roundToInt() / 10f}×".replace(".0×", "×"),
                    Modifier.widthIn(min = 30.dp),
                    color = Muted,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center
                )
            }
            ActionIcon(Glyph.Plus, "Zoom in", zoom < 6f, w) { zoom = (zoom + .5f).coerceAtMost(6f) }
            if (!narrow) ActionIcon(Glyph.Full, "Show whole timeline", zoom > 1f, w) { zoom = 1f }
        }
    }

    val visibleLayers = remember(edit.layers) {
        edit.layers.sortedByDescending { it.zIndex }
    }

    Row(Modifier.fillMaxWidth().padding(top = 2.dp, end = 12.dp)) {
        // Lane headers stay put while the lanes scroll.
        Column(Modifier.width(44.dp).padding(start = 4.dp)) {
            Spacer(Modifier.height(rulerHeight))
            visibleLayers.forEach { layer ->
                val layerIcon = when (layer.kind) {
                    LayerKind.Text -> Glyph.Text
                    LayerKind.Audio -> Glyph.Audio
                    LayerKind.Video -> Glyph.Video
                    LayerKind.Image, LayerKind.Shape -> Glyph.Layers
                }
                Box(
                    Modifier.fillMaxWidth().height(LayerLane).clip(RoundedCornerShape(8.dp))
                        .background(if (tools.selectedLayerId == layer.id) NavyDeep else SurfaceColor)
                        .clickable { tools.selectLayer(layer.id) }
                        .semantics { contentDescription = "Layer ${layer.name}" },
                    contentAlignment = Alignment.Center
                ) {
                    Mark(
                        if (!layer.visible) Glyph.Hidden else layerIcon,
                        16,
                        if (tools.selectedLayerId == layer.id) Accent else if (layer.visible) Ink else Muted
                    )
                }
                Spacer(Modifier.height(LaneGap))
            }
            if (edit.title.isNotBlank()) LaneHeader(Glyph.Text, "Text", TitleLane, Accent, tools)
            else AddLane(Glyph.Text, null, TitleLane, tools)
            Spacer(Modifier.height(LaneGap))
            LaneHeader(Glyph.Video, "Video", VideoLane, Ink, tools)
            Spacer(Modifier.height(LaneGap))
            if (edit.audio != null) LaneHeader(Glyph.Audio, "Music", AudioLane, Sky, tools)
            else AddLane(Glyph.Audio, null, AudioLane, tools)
        }

        BoxWithConstraints(Modifier.weight(1f)) {
            val pixels = with(density) { maxWidth.toPx() }
            val width = maxWidth * zoom
            val thresholdMs = remember(pixels, zoom, length) {
                TimelineSnap.thresholdMsForZoom(pixels * zoom, length, snapPx = 12f)
            }
            val shift by remember(length, pixels, zoom) {
                derivedStateOf { ((position().toFloat() / length * zoom - .5f).coerceIn(0f, zoom - 1f) * pixels).roundToInt() }
            }
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                    .semantics {
                        contentDescription = "Timeline"
                        progressBarRangeInfo = ProgressBarRangeInfo(position().toFloat() / length, 0f..1f)
                        setProgress { go(timelinePosition(it, 1f, length)); true }
                    }
                    .pointerInput(length, zoom, tools.snapEnabled) {
                        detectTapGestures { offset ->
                            val raw = timelinePosition(offset.x + shift, pixels * zoom, length)
                            val target = if (tools.snapEnabled) {
                                TimelineSnap.snap(raw, TimelineSnap.snapPoints(edit), thresholdMs).timeMs
                            } else raw
                            go(target)
                        }
                    }
                    .pointerInput(length, zoom, tools.snapEnabled) {
                        var start = 0f
                        var last = 0L
                        detectHorizontalDragGestures(
                            onDragStart = { start = shift.toFloat(); last = position(); dragStart() },
                            onDragEnd = { activeSnap = null; dragEnd(last) },
                            onDragCancel = { activeSnap = null; dragEnd(last) }
                        ) { change, _ ->
                            change.consume()
                            val raw = timelinePosition(change.position.x + start, pixels * zoom, length)
                            val snapped = if (tools.snapEnabled) {
                                val pts = TimelineSnap.snapPoints(edit).filter { it.kind != SnapTargetKind.Playhead }
                                TimelineSnap.snap(raw, pts, thresholdMs)
                            } else SnapResult(raw, null)
                            activeSnap = snapped.snappedTo
                            last = snapped.timeMs
                            drag(last)
                        }
                    }
            ) {
                Column(
                    Modifier.wrapContentWidth(Alignment.Start, unbounded = true).width(width)
                        .offset { IntOffset(-shift, 0) }
                ) {
                    Ruler(length, width, rulerHeight)

                    visibleLayers.forEach { layer ->
                        LayerLaneBar(
                            layer = layer,
                            edit = edit,
                            timelineLength = length,
                            totalWidth = width,
                            height = LayerLane,
                            selected = tools.selectedLayerId == layer.id,
                            snapEnabled = tools.snapEnabled,
                            snapThresholdMs = thresholdMs,
                            position = position,
                            onSnapChange = { activeSnap = it },
                            tools = tools
                        )
                        Spacer(Modifier.height(LaneGap))
                    }

                    if (edit.title.isNotBlank()) {
                        Row(
                            Modifier.fillMaxWidth().height(TitleLane)
                                .clip(shape)
                                .background(Accent)
                                .clickable(enabled = tools.editable) { tools.add(Glyph.Text) }
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Mark(Glyph.Text, 15, OnAccent)
                            Text(
                                edit.title,
                                Modifier.padding(start = 6.dp),
                                color = OnAccent,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        AddLane(Glyph.Text, "Add text", TitleLane, tools)
                    }
                    Spacer(Modifier.height(LaneGap))

                    VideoTrack(
                        edit = edit,
                        position = position,
                        frames = frames,
                        shape = shape,
                        width = width,
                        timelineLength = length,
                        height = VideoLane,
                        snapThresholdMs = thresholdMs,
                        onSnapChange = { activeSnap = it },
                        tools = tools
                    )
                    Spacer(Modifier.height(LaneGap))

                    if (edit.audio == null) {
                        AddLane(Glyph.Audio, "Add music", AudioLane, tools)
                    } else {
                        Box(
                            Modifier.fillMaxWidth().height(AudioLane).clip(shape)
                                .background(NavyDeep)
                                .border(1.dp, Outline, shape)
                                .padding(horizontal = 6.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (wave == null) {
                                Text("Music", fontSize = 12.sp, color = Sky, fontWeight = FontWeight.Medium)
                            } else {
                                val sky = Sky
                                Canvas(Modifier.fillMaxSize()) {
                                    val count = (size.width / 2.dp.toPx()).toInt().coerceAtLeast(1)
                                    repeat(count) { i ->
                                        val ms = length * i / count
                                        val bin = ((ms % wave.length) * wave.peaks.size / wave.length).toInt()
                                        val h = (wave.peaks[bin] * size.height * .42f).coerceAtLeast(1.5f)
                                        val x = size.width * i / count
                                        drawLine(sky, Offset(x, center.y - h), Offset(x, center.y + h), 1.3.dp.toPx())
                                    }
                                }
                            }
                            if (edit.duckMusic) {
                                Text(
                                    "Ducking",
                                    Modifier.align(Alignment.TopEnd).padding(top = 3.dp, end = 4.dp)
                                        .background(SurfaceColor.copy(alpha = 0.85f), RoundedCornerShape(6.dp))
                                        .padding(horizontal = 5.dp, vertical = 1.dp),
                                    color = Accent,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }

                // Active snap feedback guide line + playhead indicator.
                val snapPoint = activeSnap
                val mint = Mint
                val accent = Accent
                Canvas(Modifier.matchParentSize()) {
                    if (snapPoint != null && tools.snapEnabled) {
                        val sx = (snapPoint.timeMs.toFloat() / length * pixels * zoom - shift).coerceIn(0f, size.width)
                        drawLine(mint, Offset(sx, 0f), Offset(sx, size.height), 1.5.dp.toPx())
                    }
                    val x = (position().toFloat() / length * pixels * zoom - shift).coerceIn(0f, size.width)
                    drawLine(accent, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
                    val r = 6.5.dp.toPx()
                    drawPath(
                        Path().apply {
                            moveTo(x - r, 0f)
                            lineTo(x + r, 0f)
                            lineTo(x + r, r * 1.25f)
                            lineTo(x, r * 2.15f)
                            lineTo(x - r, r * 1.25f)
                            close()
                        },
                        accent
                    )
                }

                if (snapPoint != null && tools.snapEnabled) {
                    Text(
                        "Snap · ${snapPoint.label}",
                        Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = 6.dp)
                            .background(SurfaceColor.copy(alpha = 0.92f), RoundedCornerShape(6.dp))
                            .border(1.dp, Mint.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        color = Mint,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun LayerLaneBar(
    layer: Layer,
    edit: Edit,
    timelineLength: Long,
    totalWidth: Dp,
    height: Dp,
    selected: Boolean,
    snapEnabled: Boolean,
    snapThresholdMs: Long,
    position: () -> Long,
    onSnapChange: (SnapPoint?) -> Unit,
    tools: TimelineTools
) {
    val density = LocalDensity.current
    val widthPx = with(density) { totalWidth.toPx() }.coerceAtLeast(1f)
    val msPerPx = timelineLength.toFloat() / widthPx
    var dragOffsetMs by remember(layer) { mutableLongStateOf(0L) }
    val displayStart = (layer.startMs + dragOffsetMs).coerceAtLeast(0L)
    val startPx = displayStart.toFloat() / timelineLength * widthPx
    val barWidthPx = (layer.lengthMs.toFloat() / timelineLength * widthPx).coerceAtLeast(with(density) { 44.dp.toPx() })
    val barWidthDp = with(density) { barWidthPx.toDp() }
    val barBg = when (layer.kind) {
        LayerKind.Text -> Accent.copy(alpha = 0.85f)
        LayerKind.Audio -> NavyDeep
        LayerKind.Shape -> Navy
        LayerKind.Image, LayerKind.Video -> SurfaceColor
    }
    val barFg = if (layer.kind == LayerKind.Text) OnAccent else Ink

    Box(Modifier.fillMaxWidth().height(height)) {
        Box(
            Modifier.offset { IntOffset(startPx.roundToInt(), 0) }
                .width(barWidthDp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(8.dp))
                .background(barBg)
                .border(
                    width = if (selected) 1.5.dp else 1.dp,
                    color = if (selected) Accent else Outline,
                    shape = RoundedCornerShape(8.dp)
                )
                .clickable(enabled = tools.editable) { tools.selectLayer(layer.id) }
                .pointerInput(layer, timelineLength, totalWidth, snapEnabled) {
                    if (!tools.editable) return@pointerInput
                    var rawDelta = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { rawDelta = 0f; dragOffsetMs = 0L },
                        onDragCancel = { dragOffsetMs = 0L; onSnapChange(null) },
                        onDragEnd = {
                            val nextStart = (layer.startMs + dragOffsetMs).coerceAtLeast(0L)
                            dragOffsetMs = 0L
                            onSnapChange(null)
                            if (nextStart != layer.startMs) tools.moveLayer(layer.id, nextStart)
                        }
                    ) { change, dx ->
                        change.consume()
                        rawDelta += dx
                        val candidateStart = (layer.startMs + (rawDelta * msPerPx).roundToLong()).coerceAtLeast(0L)
                        if (snapEnabled) {
                            val pts = TimelineSnap.snapPoints(edit, playheadMs = position(), excludeLayerId = layer.id)
                            val snapStart = TimelineSnap.snap(candidateStart, pts, snapThresholdMs)
                            val snapEnd = TimelineSnap.snap(candidateStart + layer.lengthMs, pts, snapThresholdMs)
                            val useEnd = snapEnd.snappedTo != null && (
                                snapStart.snappedTo == null ||
                                    abs(snapEnd.timeMs - (candidateStart + layer.lengthMs)) < abs(snapStart.timeMs - candidateStart)
                                )
                            if (useEnd) {
                                onSnapChange(snapEnd.snappedTo)
                                dragOffsetMs = (snapEnd.timeMs - layer.lengthMs).coerceAtLeast(0L) - layer.startMs
                            } else {
                                onSnapChange(snapStart.snappedTo)
                                dragOffsetMs = snapStart.timeMs - layer.startMs
                            }
                        } else {
                            onSnapChange(null)
                            dragOffsetMs = candidateStart - layer.startMs
                        }
                    }
                }
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    layer.name,
                    color = barFg,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (layer.keyframes.isNotEmpty()) {
                    Mark(Glyph.Keyframe, 10, if (layer.kind == LayerKind.Text) OnAccent else Accent)
                }
                if (layer.speed != 1f) {
                    Text(
                        "${layer.speed}x",
                        color = barFg.copy(alpha = 0.85f),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun Ruler(length: Long, width: Dp, height: Dp) {
    val density = LocalDensity.current
    val ticks = (width.value / (95 * density.fontScale)).toInt().coerceAtLeast(1)
    val step = listOf(1, 2, 5, 10, 15, 30, 60, 120, 300, 600, 1200, 3600).firstOrNull {
        it * 1000L * (ticks + 1) >= length
    }?.times(1000L) ?: (length / ticks)
    Box(Modifier.fillMaxWidth().height(height)) {
        val muted = Muted
        Canvas(Modifier.fillMaxSize()) {
            repeat((length / (step / 4).coerceAtLeast(1L)).toInt() + 1) { i ->
                val x = i * step.toFloat() / 4 / length * size.width
                drawLine(muted.copy(.55f), Offset(x, 4.dp.toPx()), Offset(x, (if (i % 4 == 0) 10 else 7).dp.toPx()))
            }
        }
        for (n in 0..(length / step.coerceAtLeast(1L)).toInt()) {
            val x = width * (n * step.toFloat() / length)
            if (x < width - (33 * density.fontScale).dp) {
                Text(clockTime(n * step), Modifier.offset(x, 10.dp), fontSize = 11.sp, color = Muted)
            }
        }
    }
}

/** An empty lane that opens its tool. Without a [label] it is only the icon beside the lane. */
@Composable
private fun AddLane(icon: Glyph, label: String?, height: Dp, tools: TimelineTools) {
    val base = Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(10.dp))
        .background(SurfaceColor)
        .border(1.dp, Outline.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
    if (label == null) {
        Box(base, contentAlignment = Alignment.Center) { Mark(icon, 16, Muted.copy(alpha = .7f)) }
    } else {
        Row(
            base.clickable(enabled = tools.editable, role = Role.Button) { tools.add(icon) }.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Mark(Glyph.Plus, 15, Accent)
            Text(label, Modifier.padding(start = 6.dp), color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun LaneHeader(icon: Glyph, label: String, height: Dp, tint: Color, tools: TimelineTools) {
    val off = icon in tools.hidden
    Box(
        Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(10.dp))
            .background(SurfaceColor)
            .border(1.dp, Outline, RoundedCornerShape(10.dp))
            .clickable(role = Role.Switch) { tools.toggle(icon) }
            .semantics {
                contentDescription = "$label in preview"
                stateDescription = if (off) "Hidden" else "Shown"
            },
        contentAlignment = Alignment.Center
    ) {
        Mark(if (off) Glyph.Hidden else icon, 17, if (off) Muted else tint)
    }
}

/**
 * Filmstrip with the clip under the playhead outlined in Cobalt-Indigo, transition chips at cuts,
 * clip speed badges, keyframe diamonds, and magnetic-snap trim handles.
 */
@Composable
private fun VideoTrack(
    edit: Edit,
    position: () -> Long,
    frames: List<Bitmap>,
    shape: RoundedCornerShape,
    width: Dp,
    timelineLength: Long,
    height: Dp,
    snapThresholdMs: Long,
    onSnapChange: (SnapPoint?) -> Unit,
    tools: TimelineTools
) {
    val density = LocalDensity.current
    val selected by remember(edit, position) { derivedStateOf { edit.clipAt(position()) } }
    val clip = edit.clips[selected]
    var moving by remember(edit) { mutableStateOf<Pair<Int, Long>?>(null) }
    val widthPx = with(density) { width.toPx() }.coerceAtLeast(1f)
    val msPerPx = timelineLength.toFloat() / widthPx
    val trackFraction = (edit.length.toFloat() / timelineLength).coerceIn(0.05f, 1f)

    fun target(side: Int, deltaSourceMs: Long): Long {
        val raw = if (side == 0) clip.start + deltaSourceMs else clip.end + deltaSourceMs
        if (tools.snapEnabled) {
            val clipStartTimeline = edit.clipStart(selected)
            val snapPts = TimelineSnap.snapPoints(edit, playheadMs = position())
            val candidateTimeline = if (side == 0) {
                clipStartTimeline + ((raw - clip.start) / clip.speed.toDouble()).roundToLong()
            } else {
                clipStartTimeline + ((raw - clip.start) / clip.speed.toDouble()).roundToLong()
            }
            val snapped = TimelineSnap.snap(candidateTimeline, snapPts, snapThresholdMs)
            onSnapChange(snapped.snappedTo)
            val adjustedSource = if (snapped.snappedTo != null) {
                val deltaTimeline = snapped.timeMs - candidateTimeline
                raw + (deltaTimeline * clip.speed.toDouble()).roundToLong()
            } else raw
            val trimmed = TimelineSnap.preciseTrimRange(
                clip = clip,
                minLengthMs = MIN_TRIM_MS,
                maxDurationMs = edit.duration,
                requestedStart = if (side == 0) adjustedSource else clip.start,
                requestedEnd = if (side == 1) adjustedSource else clip.end
            )
            return if (side == 0) trimmed.start else trimmed.end
        } else {
            onSnapChange(null)
            return if (side == 0) raw.coerceIn(0, clip.end - MIN_TRIM_MS)
            else raw.coerceIn(clip.start + MIN_TRIM_MS, edit.duration)
        }
    }

    val from = edit.clipStart(selected).toFloat() / timelineLength * widthPx
    val to = from + clip.length.toFloat() / timelineLength * widthPx
    val pending = moving
    val newFrom = if (pending?.first == 0) {
        from + ((target(0, pending.second) - clip.start) / clip.speed.toDouble()).toFloat() / msPerPx
    } else from
    val newTo = if (pending?.first == 1) {
        to + ((target(1, pending.second) - clip.end) / clip.speed.toDouble()).toFloat() / msPerPx
    } else to

    val keyframeTimes = remember(edit.keyframes) {
        edit.keyframes.flatMap { it.keyframes }.map { it.timeMs }.distinct().sorted()
    }

    Box(Modifier.fillMaxWidth().height(height)) {
        Row(
            Modifier.fillMaxWidth(trackFraction).fillMaxHeight()
                .clip(shape)
                .background(SurfaceColor)
        ) {
            if (frames.isEmpty()) Text("Video", Modifier.padding(8.dp), fontSize = 12.sp)
            frames.forEach {
                Image(it.asImageBitmap(), null, Modifier.weight(1f).fillMaxHeight(), contentScale = ContentScale.Crop)
            }
        }
        val bg = Background
        val accent = Accent
        val onAccent = OnAccent
        Canvas(Modifier.matchParentSize().semantics { contentDescription = "${edit.clips.size} clips" }) {
            edit.cuts.forEach { cut ->
                val x = cut.toFloat() / timelineLength * size.width
                drawLine(bg, Offset(x, 0f), Offset(x, size.height), 4.dp.toPx())
            }
            if (pending != null) {
                drawRect(Color.Black.copy(.55f), Offset(from, 0f), Size(to - from, size.height))
            }
            drawRect(
                accent,
                Offset(newFrom, 1.dp.toPx()),
                Size((newTo - newFrom).coerceAtLeast(4f), size.height - 2.dp.toPx()),
                style = Stroke(2.5.dp.toPx())
            )
            // Draw keyframe diamonds along the bottom of the video track.
            val diamondR = 4.dp.toPx()
            val cy = size.height - diamondR - 3.dp.toPx()
            keyframeTimes.forEach { t ->
                val kx = (t.toFloat() / timelineLength * size.width).coerceIn(diamondR, size.width - diamondR)
                val diamond = Path().apply {
                    moveTo(kx, cy - diamondR)
                    lineTo(kx + diamondR, cy)
                    lineTo(kx, cy + diamondR)
                    lineTo(kx - diamondR, cy)
                    close()
                }
                drawPath(diamond, accent)
                drawPath(diamond, onAccent, style = Stroke(1.dp.toPx()))
            }
        }

        // Clip speed badges.
        edit.clips.forEachIndexed { idx, part ->
            if (part.speed != 1f) {
                val cx = edit.clipStart(idx).toFloat() / timelineLength * widthPx
                Text(
                    "${part.speed.toString().removeSuffix(".0")}x",
                    Modifier.offset { IntOffset((cx + 12.dp.toPx()).roundToInt(), 4.dp.roundToPx()) }
                        .background(SurfaceColor.copy(alpha = 0.88f), RoundedCornerShape(6.dp))
                        .border(1.dp, Accent.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                    color = Accent,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // Transition chips at every cut between clips.
        edit.cuts.forEachIndexed { cutIdx, cutMs ->
            val targetClipIndex = cutIdx + 1
            val tr = edit.clips.getOrNull(targetClipIndex)?.transitionIn
            val hasTransition = tr != null && tr.type != TransitionType.None && tr.durationMs > 0L
            val cutX = cutMs.toFloat() / timelineLength * widthPx
            Box(
                Modifier.offset { IntOffset((cutX - 13.dp.toPx()).roundToInt(), ((height - 26.dp) / 2).roundToPx()) }
                    .size(26.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (hasTransition) Accent else SurfaceColor.copy(alpha = 0.92f))
                    .border(1.dp, if (hasTransition) OnAccent else Outline, RoundedCornerShape(8.dp))
                    .clickable(enabled = tools.editable) { tools.selectTransition(targetClipIndex) }
                    .semantics {
                        contentDescription = if (hasTransition) "Transition ${tr.type.name}" else "Add transition"
                    },
                contentAlignment = Alignment.Center
            ) {
                Mark(Glyph.Transition, 14, if (hasTransition) OnAccent else Ink)
            }
        }

        if (tools.editable) {
            listOf(0, 1).forEach { side ->
                val edge = if (side == 0) newFrom else newTo
                val label = if (side == 0) "start" else "end"
                val name = if (edit.clips.size > 1) "clip ${selected + 1}" else "video"
                Box(
                    Modifier.offset { IntOffset((edge - 14.dp.toPx() + if (side == 0) 5.dp.toPx() else -5.dp.toPx()).roundToInt(), 0) }
                        .width(28.dp).fillMaxHeight()
                        .pointerInput(edit, selected, side, width, tools.snapEnabled) {
                            var delta = 0f
                            detectHorizontalDragGestures(
                                onDragStart = { delta = 0f; moving = side to 0L },
                                onDragCancel = { moving = null; onSnapChange(null) },
                                onDragEnd = {
                                    val value = target(side, (delta * msPerPx * clip.speed).toLong())
                                    moving = null
                                    onSnapChange(null)
                                    if (side == 0 && value != clip.start) tools.trim(selected, value, clip.end)
                                    if (side == 1 && value != clip.end) tools.trim(selected, clip.start, value)
                                }
                            ) { change, dx ->
                                change.consume()
                                delta += dx
                                moving = side to (delta * msPerPx * clip.speed).toLong()
                            }
                        }
                        .semantics {
                            contentDescription = "Trim $label of $name"
                            stateDescription = clockTime(if (side == 0) clip.start else clip.end)
                            customActions = listOf(
                                CustomAccessibilityAction("One second earlier") {
                                    val v = target(side, -1000)
                                    if (side == 0) tools.trim(selected, v, clip.end) else tools.trim(selected, clip.start, v)
                                    true
                                },
                                CustomAccessibilityAction("One second later") {
                                    val v = target(side, 1000)
                                    if (side == 0) tools.trim(selected, v, clip.end) else tools.trim(selected, clip.start, v)
                                    true
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        Modifier.width(10.dp).fillMaxHeight().background(Accent, RoundedCornerShape(4.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(Modifier.size(2.dp, 16.dp).background(OnAccent, RoundedCornerShape(1.dp)))
                    }
                }
            }
        }
        if (pending != null) {
            val value = target(pending.first, pending.second)
            Text(
                (if (pending.first == 0) "In " else "Out ") + clockTime(value) + " · " +
                    clockTime(if (pending.first == 0) clip.end - value else value - clip.start),
                Modifier.align(Alignment.TopCenter).padding(top = 4.dp)
                    .background(Color.Black.copy(.78f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                color = Accent,
                fontSize = 12.sp
            )
        }
    }
}
