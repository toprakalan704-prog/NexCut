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

internal data class Wave(val peaks: FloatArray, val length: Long)

@Composable
internal fun Timeline(edit: Edit, position: () -> Long, seek: (Long) -> Unit,
                      frames: List<Bitmap>, wave: Wave?,
                      scrubStart: () -> Unit = {}, scrub: (Long) -> Unit = seek,
                      scrubEnd: (Long) -> Unit = seek) {
    var zoom by rememberSaveable { mutableFloatStateOf(1f) }
    val length = edit.length
    val density = LocalDensity.current
    val go by rememberUpdatedState(seek)
    val dragStart by rememberUpdatedState(scrubStart)
    val drag by rememberUpdatedState(scrub)
    val dragEnd by rememberUpdatedState(scrubEnd)
    val shape = RoundedCornerShape(5.dp)
    HorizontalDivider(color = Outline)
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 13.dp)) {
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
                val ticks = (width.value / (95 * density.fontScale)).toInt().coerceAtLeast(1)
                val step = listOf(1,2,5,10,15,30,60,120,300,600,1200,3600).firstOrNull {
                    it * 1000L * (ticks + 1) >= length
                }?.times(1000L) ?: (length / ticks)
                Box(Modifier.fillMaxWidth().height((31*density.fontScale.coerceAtLeast(1f)).dp)) {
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
                if (edit.title.isNotBlank()) Row(Modifier.fillMaxWidth().padding(start = 8.dp, bottom = 5.dp)
                    .background(BrandPurple, shape).heightIn(min = 30.dp).padding(horizontal = 7.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Mark(Glyph.Text, 17, Color.White)
                    Text(edit.title, Modifier.padding(start = 6.dp), color = Color.White,
                        fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Box(Modifier.fillMaxWidth().height(36.dp)) {
                    Row(Modifier.fillMaxSize().clip(shape).background(SurfaceColor)
                        .border(2.dp, if (edit.extraClips.isEmpty()) Gold else Outline, shape).padding(3.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Mark(Glyph.Video, 18)
                        Spacer(Modifier.width(5.dp))
                        if (frames.isEmpty()) Text("Video", fontSize = 12.sp)
                        frames.forEach { Image(it.asImageBitmap(), null, Modifier.weight(1f).fillMaxHeight(), contentScale = ContentScale.Crop) }
                    }
                    // Cuts between clips, and an outline on the clip under the playhead (the one Split and Trim act on).
                    if (edit.extraClips.isNotEmpty()) Canvas(Modifier.matchParentSize()
                        .semantics { contentDescription = "${edit.clips.size} clips" }) {
                        val selected = edit.clipAt(position())
                        val from = edit.clipStart(selected).toFloat() / length * size.width
                        val to = (edit.clipStart(selected) + edit.clips[selected].length).toFloat() / length * size.width
                        drawRect(Gold, Offset(from, 0f), androidx.compose.ui.geometry.Size(to - from, size.height),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
                        edit.cuts.forEach { cut ->
                            val x = cut.toFloat() / length * size.width
                            drawLine(Background, Offset(x, 0f), Offset(x, size.height), 4.dp.toPx())
                            drawLine(Ink, Offset(x, 0f), Offset(x, size.height), 1.5.dp.toPx())
                        }
                    }
                }
                if (edit.audio != null) {
                    Spacer(Modifier.height(3.dp))
                    Row(Modifier.fillMaxWidth().height(34.dp).clip(shape).background(Color(0xFF0C2F40))
                        .padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Mark(Glyph.Audio, 19)
                        Spacer(Modifier.width(4.dp))
                        if (wave == null) Text("Music", fontSize = 12.sp)
                        else Canvas(Modifier.fillMaxSize()) {
                            val count = (size.width / 1.5.dp.toPx()).toInt().coerceAtLeast(1)
                            repeat(count) { i ->
                                val ms = length * i / count
                                val bin = ((ms % wave.length) * wave.peaks.size / wave.length).toInt()
                                val h = (wave.peaks[bin] * size.height * .47f).coerceAtLeast(1f)
                                val x = size.width * i / count
                                drawLine(Cyan, Offset(x, center.y-h), Offset(x, center.y+h), 1.dp.toPx())
                            }
                        }
                    }
                }
                Spacer(Modifier.height(3.dp))
            }
            Canvas(Modifier.matchParentSize()) {
                val x = (position().toFloat()/length * pixels * zoom - shift).coerceIn(0f, size.width)
                drawLine(Gold, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
                val r = 7.dp.toPx()
                drawPath(Path().apply {
                    moveTo(x-r,0f);lineTo(x+r,0f);lineTo(x+r,r*1.35f);lineTo(x,r*2.3f);lineTo(x-r,r*1.35f);close()
                }, Gold)
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        ActionIcon(Glyph.Minus, "Zoom out") { zoom = (zoom - .5f).coerceAtLeast(1f) }
        @OptIn(ExperimentalMaterial3Api::class)
        Slider(zoom, { zoom = it }, Modifier.weight(1f).height(44.dp).semantics { contentDescription = "Timeline zoom" },
            valueRange = 1f..6f,
            thumb = { Box(Modifier.size(16.dp).background(Ink, CircleShape)) },
            track = {
                Box(Modifier.fillMaxWidth().height(4.dp).background(Outline, CircleShape)) {
                    Box(Modifier.fillMaxWidth((zoom-1)/5f).fillMaxHeight().background(Primary, CircleShape))
                }
            })
        ActionIcon(Glyph.Plus, "Zoom in") { zoom = (zoom + .5f).coerceAtMost(6f) }
        ActionIcon(Glyph.Full, "Show whole timeline") { zoom = 1f }
    }
}
