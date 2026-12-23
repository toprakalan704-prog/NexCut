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

import android.graphics.Bitmap
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.shape.CircleShape
import kotlin.math.roundToInt
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke

internal data class Wave(val peaks: FloatArray, val length: Long)

/** Commands around the timeline. Each control is enabled only when it can act on the current edit. */
internal data class TimelineTools(
    val canSplit: Boolean = false, val split: () -> Unit = {},
    val canDelete: Boolean = false, val delete: () -> Unit = {},
    val canCopy: Boolean = false, val copy: () -> Unit = {},
    val canMoveEarlier: Boolean = false, val canMoveLater: Boolean = false, val move: (Int) -> Unit = {},
    val canUndo: Boolean = false, val undo: () -> Unit = {},
    val canRedo: Boolean = false, val redo: () -> Unit = {},
    /** New in and out points (source time) for a clip, from the trim handles. */
    val trim: (Int, Long, Long) -> Unit = { _, _, _ -> },
    val hidden: Set<Glyph> = emptySet(), val toggle: (Glyph) -> Unit = {},
    val editable: Boolean = true,
    /** Opens the tool that fills an empty lane. */
    val add: (Glyph) -> Unit = {},
)

private val TitleHeight = 40.dp
private val VideoHeight = 64.dp
private val AudioHeight = 48.dp
private val LaneGap = 4.dp
/** Shortest clip the trim handles allow; easier to grab again than the engine's minimum. */
private const val MIN_TRIM_MS = MIN_CLIP_MS * 5

@Composable
internal fun Timeline(edit: Edit, position: () -> Long, seek: (Long) -> Unit,
                      frames: List<Bitmap>, wave: Wave?,
                      scrubStart: () -> Unit = {}, scrub: (Long) -> Unit = seek,
                      scrubEnd: (Long) -> Unit = seek, tools: TimelineTools = TimelineTools(), low: Boolean = false) {
    // A phone on its side has little height: slimmer tracks keep the music track above the tool bar.
    val TitleLane = if (low) 28.dp else TitleHeight
    val VideoLane = if (low) 48.dp else VideoHeight
    val AudioLane = if (low) 32.dp else AudioHeight
    var zoom by rememberSaveable { mutableFloatStateOf(1f) }
    val length = edit.length
    val density = LocalDensity.current
    val go by rememberUpdatedState(seek)
    val dragStart by rememberUpdatedState(scrubStart)
    val drag by rememberUpdatedState(scrub)
    val dragEnd by rememberUpdatedState(scrubEnd)
    val shape = RoundedCornerShape(6.dp)
    val rulerHeight = (31 * density.fontScale.coerceAtLeast(1f)).dp
    HorizontalDivider(color = Outline)
    // Edit bar: clip commands on the left, history in the middle, zoom on the right.
    BoxWithConstraints(Modifier.fillMaxWidth()) {
    val narrow = maxWidth < 440.dp
    val w = if (narrow) 36 else 44
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).widthIn(min = maxWidth).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        ActionIcon(Glyph.Split, "Split clip at playhead", tools.editable && tools.canSplit, w, tools.split)
        ActionIcon(Glyph.Delete, "Delete clip at playhead", tools.editable && tools.canDelete, w, tools.delete)
        ActionIcon(Glyph.Copy, "Duplicate clip at playhead", tools.editable && tools.canCopy, w, tools.copy)
        ActionIcon(Glyph.Earlier, "Move clip earlier", tools.editable && tools.canMoveEarlier, w) { tools.move(-1) }
        ActionIcon(Glyph.Later, "Move clip later", tools.editable && tools.canMoveLater, w) { tools.move(1) }
        Box(Modifier.padding(horizontal = 4.dp).size(1.dp, 24.dp).background(Outline))
        ActionIcon(Glyph.Undo, "Undo", tools.editable && tools.canUndo, w, tools.undo)
        ActionIcon(Glyph.Redo, "Redo", tools.editable && tools.canRedo, w, tools.redo)
        Spacer(Modifier.weight(1f).widthIn(min = 4.dp))
        ActionIcon(Glyph.Minus, "Zoom out", zoom > 1f, w) { zoom = (zoom - .5f).coerceAtLeast(1f) }
        if (!narrow) Text("${(zoom * 10).roundToInt() / 10f}×".replace(".0×", "×"), Modifier.widthIn(min = 32.dp),
            color = Muted, fontSize = 12.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        ActionIcon(Glyph.Plus, "Zoom in", zoom < 6f, w) { zoom = (zoom + .5f).coerceAtMost(6f) }
        if (!narrow) ActionIcon(Glyph.Full, "Show whole timeline", zoom > 1f, w) { zoom = 1f }
    }
    }
    Row(Modifier.fillMaxWidth().padding(end = 13.dp)) {
        // Lane headers stay put while the lanes scroll. Each one shows or hides its layer in the preview only.
        Column(Modifier.width(44.dp).padding(start = 4.dp)) {
            Spacer(Modifier.height(rulerHeight))
            if (edit.title.isNotBlank()) LaneHeader(Glyph.Text, "Text", TitleLane, Mint, tools)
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
            val shift by remember(length, pixels, zoom) {
                derivedStateOf { ((position().toFloat() / length * zoom - .5f).coerceIn(0f, zoom - 1f) * pixels).roundToInt() }
            }
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp))
                .semantics {
                    contentDescription = "Timeline"
                    progressBarRangeInfo = ProgressBarRangeInfo(position().toFloat()/length, 0f..1f)
                    setProgress { go(timelinePosition(it, 1f, length)); true }
                }
                .pointerInput(length, zoom) {
                    detectTapGestures { go(timelinePosition(it.x + shift, pixels * zoom, length)) }
                }.pointerInput(length, zoom) {
                    var start = 0f
                    var last = 0L
                    detectHorizontalDragGestures(
                        onDragStart = { start = shift.toFloat(); last = position(); dragStart() },
                        onDragEnd = { dragEnd(last) },
                        onDragCancel = { dragEnd(last) }
                    ) { change, _ ->
                        change.consume()
                        last = timelinePosition(change.position.x + start, pixels * zoom, length)
                        drag(last)
                    }
                }) {
                Column(Modifier.wrapContentWidth(Alignment.Start, unbounded = true).width(width)
                    .offset { IntOffset(-shift, 0) }) {
                    Ruler(length, width, rulerHeight)
                    if (edit.title.isNotBlank()) {
                        Row(Modifier.fillMaxWidth().height(TitleLane).background(Navy, shape)
                            .padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Mark(Glyph.Text, 16, Color.White)
                            Text(edit.title, Modifier.padding(start = 6.dp), color = Color.White,
                                fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    } else AddLane(Glyph.Text, "Add text", TitleLane, tools)
                    Spacer(Modifier.height(LaneGap))
                    VideoTrack(edit, position, frames, shape, width, VideoLane, tools)
                    Spacer(Modifier.height(LaneGap))
                    if (edit.audio == null) AddLane(Glyph.Audio, "Add music", AudioLane, tools)
                    else {
                        Box(Modifier.fillMaxWidth().height(AudioLane).clip(shape).background(NavyDeep)
                            .padding(horizontal = 4.dp), contentAlignment = Alignment.CenterStart) {
                            if (wave == null) Text("Music", fontSize = 12.sp, color = Sky)
                            else Canvas(Modifier.fillMaxSize()) {
                                val count = (size.width / 1.5.dp.toPx()).toInt().coerceAtLeast(1)
                                repeat(count) { i ->
                                    val ms = length * i / count
                                    val bin = ((ms % wave.length) * wave.peaks.size / wave.length).toInt()
                                    val h = (wave.peaks[bin] * size.height * .45f).coerceAtLeast(1f)
                                    val x = size.width * i / count
                                    drawLine(Sky, Offset(x, center.y-h), Offset(x, center.y+h), 1.dp.toPx())
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }
                Canvas(Modifier.matchParentSize()) {
                    val x = (position().toFloat()/length * pixels * zoom - shift).coerceIn(0f, size.width)
                    drawLine(Accent, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
                    val r = 7.dp.toPx()
                    drawPath(Path().apply {
                        moveTo(x-r,0f);lineTo(x+r,0f);lineTo(x+r,r*1.35f);lineTo(x,r*2.3f);lineTo(x-r,r*1.35f);close()
                    }, Accent)
                }
            }
        }
    }
}

@Composable
private fun Ruler(length: Long, width: Dp, height: Dp) {
    val density = LocalDensity.current
    val ticks = (width.value / (95 * density.fontScale)).toInt().coerceAtLeast(1)
    val step = listOf(1,2,5,10,15,30,60,120,300,600,1200,3600).firstOrNull {
        it * 1000L * (ticks + 1) >= length
    }?.times(1000L) ?: (length / ticks)
    Box(Modifier.fillMaxWidth().height(height)) {
        Canvas(Modifier.fillMaxSize()) {
            repeat((length / (step / 4)).toInt() + 1) { i ->
                val x = i * step.toFloat() / 4 / length * size.width
                drawLine(Muted.copy(.65f), Offset(x, 4.dp.toPx()), Offset(x, (if(i%4 == 0) 10 else 7).dp.toPx()))
            }
        }
        for (n in 0..(length / step).toInt()) {
            val x = width * (n * step.toFloat() / length)
            if (x < width - (33*density.fontScale).dp)
                Text(clockTime(n * step), Modifier.offset(x, 10.dp), fontSize = 12.sp, color = Ink)
        }
    }
}

/** An empty lane that opens its tool. Without a [label] it is only the icon beside the lane. */
@Composable
private fun AddLane(icon: Glyph, label: String?, height: Dp, tools: TimelineTools) {
    val base = Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(6.dp)).background(SurfaceColor.copy(alpha = .6f))
    if (label == null) Box(base, contentAlignment = Alignment.Center) { Mark(icon, 18, Muted.copy(alpha = .6f)) }
    else Row(base.clickable(enabled = tools.editable, role = Role.Button) { tools.add(icon) }.padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Mark(Glyph.Plus, 16, Muted)
        Text(label, Modifier.padding(start = 6.dp), color = Muted, fontSize = 13.sp)
    }
}

@Composable
private fun LaneHeader(icon: Glyph, label: String, height: Dp, tint: Color, tools: TimelineTools) {
    val off = icon in tools.hidden
    Box(Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(6.dp)).background(SurfaceColor)
        .clickable(role = Role.Switch) { tools.toggle(icon) }
        .semantics {
            contentDescription = "$label in preview"
            stateDescription = if (off) "Hidden" else "Shown"
        }, contentAlignment = Alignment.Center) {
        Mark(if (off) Glyph.Hidden else icon, 18, if (off) Muted else tint)
    }
}

/**
 * Filmstrip with the clip under the playhead outlined in green. Its green handles trim that clip:
 * drag to move the in or out point, release to apply (one undo step).
 */
@Composable
private fun VideoTrack(edit: Edit, position: () -> Long, frames: List<Bitmap>,
                       shape: RoundedCornerShape, width: Dp, height: Dp, tools: TimelineTools) {
    val density = LocalDensity.current
    val length = edit.length
    val selected by remember(edit, position) { derivedStateOf { edit.clipAt(position()) } }
    val clip = edit.clips[selected]
    // Drag in progress: which end (0 = in, 1 = out) and how far it moved, in milliseconds of source time.
    var moving by remember(edit) { mutableStateOf<Pair<Int, Long>?>(null) }
    val widthPx = with(density) { width.toPx() }
    val msPerPx = length / widthPx
    fun target(side: Int, delta: Long) = if (side == 0) (clip.start + delta).coerceIn(0, clip.end - MIN_TRIM_MS)
        else (clip.end + delta).coerceIn(clip.start + MIN_TRIM_MS, edit.duration)
    val from = edit.clipStart(selected).toFloat() / length * widthPx
    val to = from + clip.length.toFloat() / length * widthPx
    val pending = moving
    val newFrom = if (pending?.first == 0) from + (target(0, pending.second) - clip.start) / msPerPx else from
    val newTo = if (pending?.first == 1) to + (target(1, pending.second) - clip.end) / msPerPx else to
    Box(Modifier.fillMaxWidth().height(height)) {
        Row(Modifier.fillMaxSize().clip(shape).background(SurfaceColor)) {
            if (frames.isEmpty()) Text("Video", Modifier.padding(8.dp), fontSize = 12.sp)
            frames.forEach { Image(it.asImageBitmap(), null, Modifier.weight(1f).fillMaxHeight(), contentScale = ContentScale.Crop) }
        }
        Canvas(Modifier.matchParentSize().semantics { contentDescription = "${edit.clips.size} clips" }) {
            edit.cuts.forEach { cut ->
                val x = cut.toFloat() / length * size.width
                drawLine(Background, Offset(x, 0f), Offset(x, size.height), 4.dp.toPx())
            }
            // Dim what a pending trim removes, then outline the clip as it will be.
            if (pending != null) {
                drawRect(Color.Black.copy(.55f), Offset(from, 0f), Size(to - from, size.height))
            }
            drawRect(Accent, Offset(newFrom, 1.dp.toPx()), Size(newTo - newFrom, size.height - 2.dp.toPx()),
                style = Stroke(2.5.dp.toPx()))
        }
        if (tools.editable) {
            listOf(0, 1).forEach { side ->
                val edge = if (side == 0) newFrom else newTo
                val label = if (side == 0) "start" else "end"
                val name = if (edit.clips.size > 1) "clip ${selected + 1}" else "video"
                Box(Modifier.offset { IntOffset((edge - 14.dp.toPx() + if (side == 0) 5.dp.toPx() else -5.dp.toPx()).roundToInt(), 0) }
                    .width(28.dp).fillMaxHeight()
                    .pointerInput(edit, selected, side, width) {
                        var delta = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { delta = 0f; moving = side to 0L },
                            onDragCancel = { moving = null },
                            onDragEnd = {
                                val value = target(side, (delta * msPerPx).toLong())
                                moving = null
                                if (side == 0 && value != clip.start) tools.trim(selected, value, clip.end)
                                if (side == 1 && value != clip.end) tools.trim(selected, clip.start, value)
                            }
                        ) { change, dx ->
                            change.consume()
                            delta += dx
                            moving = side to (delta * msPerPx).toLong()
                        }
                    }
                    .semantics {
                        contentDescription = "Trim $label of $name"
                        stateDescription = clockTime(if (side == 0) clip.start else clip.end)
                        customActions = listOf(
                            CustomAccessibilityAction("One second earlier") {
                                val v = target(side, -1000)
                                if (side == 0) tools.trim(selected, v, clip.end) else tools.trim(selected, clip.start, v); true
                            },
                            CustomAccessibilityAction("One second later") {
                                val v = target(side, 1000)
                                if (side == 0) tools.trim(selected, v, clip.end) else tools.trim(selected, clip.start, v); true
                            })
                    }, contentAlignment = Alignment.Center) {
                    Box(Modifier.width(10.dp).fillMaxHeight().background(Accent, RoundedCornerShape(3.dp)),
                        contentAlignment = Alignment.Center) {
                        Box(Modifier.size(2.dp, 16.dp).background(OnAccent, RoundedCornerShape(1.dp)))
                    }
                }
            }
        }
        if (pending != null) {
            val value = target(pending.first, pending.second)
            Text((if (pending.first == 0) "In " else "Out ") + clockTime(value) + " · " +
                clockTime(if (pending.first == 0) clip.end - value else value - clip.start),
                Modifier.align(Alignment.TopCenter).padding(top = 4.dp)
                    .background(Color.Black.copy(.75f), RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 2.dp),
                color = Accent, fontSize = 12.sp)
        }
    }
}
