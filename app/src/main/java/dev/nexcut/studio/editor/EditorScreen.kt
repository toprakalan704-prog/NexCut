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
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextAlign

/** How the editor uses the window. Column is the phone layout; the others need landscape room. */
internal enum class EditorLayout { Column, Side, Wide }

/** Picks the layout from the window size in dp (after system bars). */
internal fun editorLayout(width: Float, height: Float): EditorLayout = when {
    width <= height -> EditorLayout.Column
    width >= 720f && height >= 560f -> EditorLayout.Wide
    width >= 560f -> EditorLayout.Side
    else -> EditorLayout.Column
}

internal data class EditorActions(
    val projects: () -> Unit, val info: () -> Unit, val undo: () -> Unit,
    val export: () -> Unit, val add: () -> Unit, val play: () -> Unit,
    val seek: (Long) -> Unit, val speed: () -> Unit, val fit: () -> Unit,
    val layer: (Glyph) -> Unit, val tool: (Glyph) -> Unit,
    val settings: () -> Unit = {},
    val scrubStart: () -> Unit = {}, val scrub: (Long) -> Unit = seek,
    val scrubEnd: (Long) -> Unit = seek,
    val redo: () -> Unit = {}, val split: () -> Unit = {},
    val delete: () -> Unit = {}, val trim: (Int, Long, Long) -> Unit = { _, _, _ -> },
)

@Composable
internal fun EditorScreen(
    edit: Edit?, name: String, saved: String, canUndo: Boolean, enabled: Boolean,
    playing: Boolean, speed: Float, fill: Boolean, position: () -> Long,
    hidden: Set<Glyph>, frames: List<Bitmap>, wave: Wave?, actions: EditorActions,
    rendered: Boolean = false, notice: String? = null, selected: Glyph = Glyph.Edit,
    canRedo: Boolean = false, exportLabel: String = "1080p",
    panel: (@Composable () -> Unit)? = null,
    banner: (@Composable () -> Unit)? = null,
    video: @Composable () -> Unit
) {
    var full by rememberSaveable { mutableStateOf(false) }
    BackHandler(full) { full = false }
    BoxWithConstraints(Modifier.fillMaxSize().background(Background).safeDrawingPadding().imePadding()) {
        val compact = maxHeight < 460.dp
        val large = LocalDensity.current.fontScale > 1.3f
        val layout = if (full) EditorLayout.Column else editorLayout(maxWidth.value, maxHeight.value)
        val previewHeight = minOf(maxWidth * 9 / 16,
            if (compact) (maxHeight - 180.dp).coerceAtLeast(72.dp) else maxHeight * .36f)
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            if (!full) Header(name, saved, edit != null && enabled, exportLabel, actions)
            if (!full && banner != null) banner()
            if (edit == null) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(24.dp),
                    verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Mark(Glyph.Video, 48, Primary)
                    Text("Start a project", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(16.dp))
                    Text(notice ?: "Choose a video to edit on this device.", textAlign = TextAlign.Center, color = Muted)
                    Button(actions.add, enabled = enabled, modifier = Modifier.padding(top = 20.dp)) { Text("Open video") }
                    TextButton(actions.projects, enabled = enabled) { Text("Projects & recovery") }
                    TextButton(actions.settings) { Text("Settings & account") }
                    Text("NexCut Mobile  ${BuildConfig.VERSION_NAME}", color = Muted, fontSize = 12.sp)
                }
                return@Column
            }
            val previewBox: @Composable (Modifier) -> Unit = { modifier ->
                Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
                    if (rendered || Glyph.Video !in hidden) video()
                    if (!rendered && Glyph.Text !in hidden && edit.title.isNotBlank()) {
                        TitlePreview(edit, position)
                    }
                    Box(Modifier.align(Alignment.TopStart).padding(8.dp)) { BadgeText("16:9") }
                    Box(Modifier.align(Alignment.TopEnd).sizeIn(minWidth = 54.dp, minHeight = 44.dp)
                        .clickable(onClick = actions.fit), contentAlignment = Alignment.Center) {
                        BadgeText(if (fill) "Fill" else "Fit")
                    }
                    Box(Modifier.align(Alignment.BottomEnd)) {
                        ActionIcon(Glyph.Full, if (full) "Exit fullscreen" else "Fullscreen") { full = !full }
                    }
                }
            }
            val playback: @Composable () -> Unit = { Playback(playing, speed, position, edit, enabled && !rendered, actions) }
            val noticeText: @Composable () -> Unit = {
                if (notice != null) Text(notice, Modifier.padding(horizontal = 16.dp, vertical = 6.dp), color = Lavender)
            }
            val timeline: @Composable () -> Unit = {
                // Derived so the playhead clock does not recompose the whole editor on every tick.
                val canSplit by remember(edit, position) {
                    derivedStateOf { position().let { at -> edit.split(edit.clipAt(at), at) != null } }
                }
                Timeline(edit, position, actions.seek, frames, wave,
                    actions.scrubStart, actions.scrub, actions.scrubEnd,
                    TimelineTools(
                        canSplit = canSplit, split = actions.split,
                        canDelete = edit.clips.size > 1, delete = actions.delete,
                        canUndo = canUndo, undo = actions.undo, canRedo = canRedo, redo = actions.redo,
                        trim = actions.trim, hidden = hidden, toggle = actions.layer,
                        editable = enabled && !rendered))
            }
            // Preview sized to its pane: as wide as fits, never taller than the space above the transport row.
            val stage: @Composable (Modifier) -> Unit = { modifier ->
                BoxWithConstraints(modifier) {
                    val reserve = if (large) 92.dp else 64.dp
                    val width = minOf(maxWidth, (maxHeight - reserve).coerceAtLeast(90.dp) * 16 / 9)
                    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center) {
                        previewBox(Modifier.width(width).aspectRatio(16f / 9).clip(RoundedCornerShape(10.dp)))
                        Box(Modifier.width(maxOf(width, 320.dp).coerceAtMost(this@BoxWithConstraints.maxWidth))) { playback() }
                    }
                }
            }
            when (layout) {
                // Landscape tablet or desktop window: the inspector opens beside the preview,
                // so the timeline stays visible while a tool is in use.
                EditorLayout.Wide -> {
                    Row(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 13.dp)) {
                        stage(Modifier.weight(1f).fillMaxHeight())
                        if (panel != null) Column(Modifier.width(380.dp).fillMaxHeight().padding(start = 12.dp, bottom = 8.dp)
                            .clip(RoundedCornerShape(12.dp)).background(SurfaceColor)
                            .verticalScroll(key(selected) { rememberScrollState() })) {
                            noticeText()
                            panel()
                        }
                    }
                    if (panel == null) noticeText()
                    timeline()
                    ToolBar(selected, actions.tool)
                }
                // Phone on its side: preview on the left; timeline or tool and the tool bar on the right.
                EditorLayout.Side -> Row(Modifier.weight(1f).fillMaxWidth()) {
                    stage(Modifier.weight(1f).fillMaxHeight().padding(start = 13.dp, end = 6.dp))
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(key(selected, panel != null) { rememberScrollState() })) {
                            noticeText()
                            if (panel != null) panel() else timeline()
                        }
                        ToolBar(selected, actions.tool)
                    }
                }
                EditorLayout.Column -> {
                    val preview = if (full) Modifier.weight(1f).fillMaxWidth()
                        else Modifier.padding(horizontal = 13.dp).widthIn(max = previewHeight * 16 / 9)
                            .fillMaxWidth().aspectRatio(16f/9).clip(RoundedCornerShape(10.dp))
                    previewBox(preview)
                    if (!compact || full) playback()
                    if (!full) {
                        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(key(selected, panel != null) { rememberScrollState() })) {
                            if (compact) playback()
                            HorizontalDivider(color = Outline)
                            noticeText()
                            if (panel != null) panel()
                            else {
                                timeline()
                                Spacer(Modifier.height(if (large) 16.dp else 2.dp))
                            }
                        }
                        ToolBar(selected, actions.tool)
                    }
                }
            }
        }
    }
}

@Composable
private fun TimeReadout(position: () -> Long, length: Long, modifier: Modifier) {
    val elapsed by remember(position) { derivedStateOf { clockTime(position()) } }
    val total = clockTime(length)
    Text(androidx.compose.ui.text.buildAnnotatedString {
        append(elapsed)
        pushStyle(androidx.compose.ui.text.SpanStyle(color = Muted)); append(" / $total"); pop()
    }, modifier.semantics { contentDescription = "$elapsed of $total" }, color = Ink, fontSize = 13.sp)
}

@Composable
private fun BadgeText(label: String) {
    Text(label, Modifier.background(Color.Black.copy(.64f), RoundedCornerShape(7.dp))
        .padding(horizontal = 9.dp, vertical = 4.dp), color = Color.White, fontSize = 13.sp)
}

@Composable
private fun Header(name: String, saved: String, ready: Boolean, exportLabel: String, actions: EditorActions) {
    val large = LocalDensity.current.fontScale > 1.3f
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 3.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        ActionIcon(Glyph.Back, "Back to home", action = actions.projects)
        Column(Modifier.weight(1f).heightIn(min = 44.dp).clickable(onClick = actions.info)
            .padding(horizontal = 7.dp, vertical = 4.dp), verticalArrangement = Arrangement.Center) {
            Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(saved, color = Muted, fontSize = 12.sp, lineHeight = 16.sp, maxLines = if (large) 2 else 1,
                overflow = TextOverflow.Ellipsis)
        }
        // The size chip and Export both open the export sheet; the chip shows the current output size.
        if (!large) Box(Modifier.heightIn(min = 44.dp).clickable(enabled = ready, onClick = actions.export)
            .semantics { contentDescription = "Export size $exportLabel. Change in export settings" },
            contentAlignment = Alignment.Center) {
            Row(Modifier.border(1.dp, Outline, RoundedCornerShape(8.dp)).padding(start = 10.dp, end = 4.dp, top = 5.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(exportLabel, color = if (ready) Ink else Muted, fontSize = 13.sp)
                Mark(Glyph.Down, 16, Muted)
            }
        }
        Spacer(Modifier.width(6.dp))
        Box(Modifier.heightIn(min = 44.dp).clickable(enabled = ready, onClick = actions.export),
            contentAlignment = Alignment.Center) {
            Text("Export", color = if (ready) OnGold else Muted, fontWeight = FontWeight.Bold,
                modifier = Modifier.background(if (ready) Gold else Outline, RoundedCornerShape(8.dp))
                    .padding(horizontal = if (large) 9.dp else 15.dp, vertical = 8.dp))
        }
        ActionIcon(Glyph.More, "Settings and account", action = actions.settings)
    }
}

@Composable
private fun Playback(playing: Boolean, speed: Float, position: () -> Long, edit: Edit, editable: Boolean, actions: EditorActions) {
    val length = edit.length
    // With large text the time gets its own line so it never runs under the transport buttons.
    val stacked = LocalDensity.current.fontScale > 1.3f
    if (stacked) TimeReadout(position, length, Modifier.fillMaxWidth().padding(top = 4.dp).wrapContentWidth())
    Box(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
        if (!stacked) TimeReadout(position, length, Modifier.align(Alignment.CenterStart))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ActionIcon(Glyph.Prev, "Back five seconds") { actions.seek((position()-5000).coerceAtLeast(0)) }
            Box(Modifier.size(52.dp).clip(CircleShape).background(Action).clickable(onClick = actions.play)
                .semantics { contentDescription = if (playing) "Pause" else "Play" }, contentAlignment = Alignment.Center) {
                Mark(if (playing) Glyph.Pause else Glyph.Play, 26, Color.White)
            }
            ActionIcon(Glyph.Next, "Forward five seconds") { actions.seek((position()+5000).coerceAtMost(length - 1)) }
        }
        Box(Modifier.align(Alignment.CenterEnd).heightIn(min = 44.dp)
            .clickable(onClick = actions.speed).semantics { contentDescription = "Playback speed ${speed}x" },
            contentAlignment = Alignment.Center) {
            Text(speed.toString().removeSuffix(".0")+"x", modifier = Modifier.background(Raised, RoundedCornerShape(8.dp))
                .padding(horizontal = 10.dp, vertical = 5.dp), fontSize = 14.sp)
        }
    }
}
