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
import androidx.compose.ui.draw.clipToBounds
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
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
    val copy: () -> Unit = {}, val move: (Int) -> Unit = {},
    val delete: () -> Unit = {}, val trim: (Int, Long, Long) -> Unit = { _, _, _ -> },
)

@Composable
internal fun EditorScreen(
    edit: Edit?, name: String, saved: String, canUndo: Boolean, enabled: Boolean,
    playing: Boolean, speed: Float, position: () -> Long,
    hidden: Set<Glyph>, frames: List<Bitmap>, wave: Wave?, actions: EditorActions,
    rendered: Boolean = false, notice: String? = null, selected: Glyph = Glyph.Edit,
    canRedo: Boolean = false, exportLabel: String = "1080p",
    /** Width divided by height of the picture the player shows. */
    videoAspect: Float = 16f / 9,
    panel: (@Composable () -> Unit)? = null,
    banner: (@Composable () -> Unit)? = null,
    video: @Composable () -> Unit
) {
    var full by rememberSaveable { mutableStateOf(false) }
    var guides by rememberSaveable { mutableStateOf(false) }
    BackHandler(full) { full = false }
    BoxWithConstraints(Modifier.fillMaxSize().background(Background).safeDrawingPadding().imePadding()) {
        val compact = maxHeight < 460.dp
        val large = LocalDensity.current.fontScale > 1.3f
        val layout = if (full) EditorLayout.Column else editorLayout(maxWidth.value, maxHeight.value)
        // The frame has the shape of the export: the chosen canvas, or the video's own shape.
        val ratio = (if (rendered) null else edit?.canvas?.ratio) ?: videoAspect.coerceIn(.3f, 3f)
        val previewHeight = if (compact) (maxHeight - 180.dp).coerceAtLeast(72.dp)
            else minOf(maxWidth / ratio, maxHeight * if (ratio < 1f) .46f else .44f)
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            if (!full) Header(name, saved, edit != null && enabled, exportLabel, actions)
            if (!full && banner != null) banner()
            if (edit == null) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(24.dp),
                    verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Mark(Glyph.Video, 48, Accent)
                    Text("Start a project", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(16.dp))
                    Text(notice ?: "Choose a video to edit on this device.", textAlign = TextAlign.Center, color = Muted)
                    Button(actions.add, enabled = enabled, modifier = Modifier.padding(top = 20.dp)) { Text("Open video") }
                    TextButton(actions.projects, enabled = enabled) { Text("Projects & recovery") }
                    TextButton(actions.settings) { Text("Settings & account") }
                    Text("Cutvia Mobile  ${BuildConfig.VERSION_NAME}", color = Muted, fontSize = 12.sp)
                }
                return@Column
            }
            val previewBox: @Composable (Modifier) -> Unit = { modifier ->
                BoxWithConstraints(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
                    val wide = minOf(maxWidth, maxHeight * ratio)
                    Box(Modifier.size(wide, wide / ratio).clipToBounds(), contentAlignment = Alignment.Center) {
                        if (rendered || Glyph.Video !in hidden) video()
                        if (!rendered && Glyph.Text !in hidden && edit.title.isNotBlank()) TitlePreview(edit, position)
                        if (guides) SafeGuides()
                    }
                    Hud(edit, position, rendered, ratio, guides, { guides = !guides }, full, { full = !full }, actions.fit)
                }
            }
            val playback: @Composable () -> Unit = { Playback(playing, speed, position, edit, enabled && !rendered, actions) }
            val noticeText: @Composable () -> Unit = {
                if (notice != null) Text(notice, Modifier.padding(horizontal = 16.dp, vertical = 6.dp), color = Mint)
            }
            val timeline: @Composable () -> Unit = {
                // Derived so the playhead clock does not recompose the whole editor on every tick.
                val canSplit by remember(edit, position) {
                    derivedStateOf { position().let { at -> edit.split(edit.clipAt(at), at) != null } }
                }
                val at by remember(edit, position) { derivedStateOf { edit.clipAt(position()) } }
                Timeline(edit, position, actions.seek, frames, wave,
                    actions.scrubStart, actions.scrub, actions.scrubEnd,
                    TimelineTools(
                        canSplit = canSplit, split = actions.split,
                        canDelete = edit.clips.size > 1, delete = actions.delete,
                        canCopy = edit.clips.size < MAX_CLIPS, copy = actions.copy,
                        canMoveEarlier = at > 0, canMoveLater = at < edit.clips.lastIndex, move = actions.move,
                        canUndo = canUndo, undo = actions.undo, canRedo = canRedo, redo = actions.redo,
                        add = actions.tool,
                        trim = actions.trim, hidden = hidden, toggle = actions.layer,
                        editable = enabled && !rendered), low = layout == EditorLayout.Side)
            }
            // Preview sized to its pane: as wide as fits, never taller than the space above the transport row.
            val stage: @Composable (Modifier) -> Unit = { modifier ->
                BoxWithConstraints(modifier) {
                    val reserve = if (large) 92.dp else 64.dp
                    val height = (maxHeight - reserve).coerceAtLeast(90.dp)
                    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center) {
                        previewBox(Modifier.fillMaxWidth().height(minOf(height, maxOf(this@BoxWithConstraints.maxWidth / ratio, 160.dp)))
                            .clip(RoundedCornerShape(12.dp)))
                        Box(Modifier.widthIn(max = 720.dp)) { playback() }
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
                        else Modifier.fillMaxWidth().height(previewHeight)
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
private fun BadgeText(label: String, on: Boolean = false) {
    Text(label, Modifier.background(Background.copy(.72f), RoundedCornerShape(8.dp))
        .padding(horizontal = 8.dp, vertical = 4.dp), color = if (on) Accent else Color.White,
        fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
}

/** Facts and switches that sit on top of the preview: frame shape, clip, color, guides, fit and fullscreen. */
@Composable
private fun BoxScope.Hud(edit: Edit, position: () -> Long, rendered: Boolean, ratio: Float, guides: Boolean,
                         toggleGuides: () -> Unit, full: Boolean, toggleFull: () -> Unit, fit: () -> Unit) {
    val clip by remember(edit, position) { derivedStateOf { edit.clipAt(position()) + 1 } }
    Row(Modifier.align(Alignment.TopStart).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        BadgeText(when {
            rendered -> "Rendered"
            edit.canvas.ratio != null -> edit.canvas.label
            else -> aspectLabel(ratio)
        }, rendered)
        if (!rendered && edit.clips.size > 1) BadgeText("Clip $clip/${edit.clips.size}")
        if (!rendered && !ColorMath.isNeutral(edit)) BadgeText(if (edit.look == Look.None) "Adjusted" else edit.look.name, true)
    }
    if (!rendered && edit.canvas.ratio != null) Box(Modifier.align(Alignment.TopEnd).sizeIn(minWidth = 54.dp, minHeight = 44.dp)
        .clickable(role = Role.Button, onClick = fit).semantics { contentDescription = "Video fit" }, contentAlignment = Alignment.Center) {
        BadgeText(if (edit.fillCanvas) "Fill" else "Fit")
    }
    Row(Modifier.align(Alignment.BottomEnd).padding(6.dp).background(Background.copy(.72f), RoundedCornerShape(10.dp))) {
        ActionIcon(Glyph.Guides, if (guides) "Hide safe area guides" else "Show safe area guides", action = toggleGuides)
        ActionIcon(Glyph.Full, if (full) "Exit fullscreen" else "Fullscreen", action = toggleFull)
    }
}

/** "16:9" for common shapes, otherwise a decimal such as "1.90:1". */
internal fun aspectLabel(ratio: Float): String =
    listOf("9:16" to 9f / 16, "16:9" to 16f / 9, "1:1" to 1f, "4:5" to .8f, "4:3" to 4f / 3, "3:4" to .75f, "21:9" to 21f / 9)
        .firstOrNull { kotlin.math.abs(it.second - ratio) < .015f }?.first ?: "%.2f:1".format(java.util.Locale.ROOT, ratio)

/** Title-safe box and thirds, for the editor only. Never exported. */
@Composable
private fun SafeGuides() {
    Canvas(Modifier.fillMaxSize()) {
        val line = Color.White.copy(.35f)
        for (i in 1..2) {
            drawLine(line, Offset(size.width * i / 3, 0f), Offset(size.width * i / 3, size.height), 1.dp.toPx())
            drawLine(line, Offset(0f, size.height * i / 3), Offset(size.width, size.height * i / 3), 1.dp.toPx())
        }
        drawRect(Accent.copy(.8f), Offset(size.width * .06f, size.height * .06f), Size(size.width * .88f, size.height * .88f),
            style = Stroke(1.dp.toPx()))
    }
}

@Composable
private fun Header(name: String, saved: String, ready: Boolean, exportLabel: String, actions: EditorActions) = BoxWithConstraints {
    val large = LocalDensity.current.fontScale > 1.3f
    // On a narrow phone with larger text the size chip gives its place to the project name. Export shows the size too.
    val chip = maxWidth / LocalDensity.current.fontScale >= 350.dp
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
        if (chip) Box(Modifier.heightIn(min = 44.dp).clickable(enabled = ready, onClick = actions.export)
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
            Text("Export", color = if (ready) OnAccent else Muted, fontWeight = FontWeight.Bold,
                modifier = Modifier.background(if (ready) Accent else Outline, RoundedCornerShape(8.dp))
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
    Box(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
        if (!stacked) TimeReadout(position, length, Modifier.align(Alignment.CenterStart))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ActionIcon(Glyph.Prev, "Back five seconds") { actions.seek((position()-5000).coerceAtLeast(0)) }
            Box(Modifier.size(48.dp).clip(CircleShape).background(Color.White).clickable(role = Role.Button, onClick = actions.play)
                .semantics { contentDescription = if (playing) "Pause" else "Play" }, contentAlignment = Alignment.Center) {
                Mark(if (playing) Glyph.Pause else Glyph.Play, 24, Background)
            }
            ActionIcon(Glyph.Next, "Forward five seconds") { actions.seek((position()+5000).coerceAtMost(length - 1)) }
        }
        Box(Modifier.align(Alignment.CenterEnd).heightIn(min = 44.dp)
            .clickable(onClick = actions.speed).semantics { contentDescription = "Preview speed ${speed}x" },
            contentAlignment = Alignment.Center) {
            Text(speed.toString().removeSuffix(".0")+"x", modifier = Modifier.background(Raised, RoundedCornerShape(8.dp))
                .padding(horizontal = 10.dp, vertical = 5.dp), fontSize = 14.sp)
        }
    }
}
