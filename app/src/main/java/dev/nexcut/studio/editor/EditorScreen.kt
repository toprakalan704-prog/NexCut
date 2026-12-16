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

internal data class EditorActions(
    val projects: () -> Unit, val info: () -> Unit, val undo: () -> Unit,
    val export: () -> Unit, val add: () -> Unit, val play: () -> Unit,
    val seek: (Long) -> Unit, val speed: () -> Unit, val fit: () -> Unit,
    val layer: (Glyph) -> Unit, val tool: (Glyph) -> Unit,
    val settings: () -> Unit = {},
    val scrubStart: () -> Unit = {}, val scrub: (Long) -> Unit = seek,
    val scrubEnd: (Long) -> Unit = seek,
    val redo: () -> Unit = {}, val split: () -> Unit = {},
)

@Composable
internal fun EditorScreen(
    edit: Edit?, name: String, saved: String, canUndo: Boolean, enabled: Boolean,
    playing: Boolean, speed: Float, fill: Boolean, position: () -> Long,
    hidden: Set<Glyph>, frames: List<Bitmap>, wave: Wave?, actions: EditorActions,
    rendered: Boolean = false, notice: String? = null, selected: Glyph = Glyph.Edit,
    canRedo: Boolean = false,
    panel: (@Composable () -> Unit)? = null,
    banner: (@Composable () -> Unit)? = null,
    video: @Composable () -> Unit
) {
    var full by rememberSaveable { mutableStateOf(false) }
    BackHandler(full) { full = false }
    BoxWithConstraints(Modifier.fillMaxSize().background(Background).safeDrawingPadding().imePadding()) {
        val compact = maxHeight < 460.dp
        val large = LocalDensity.current.fontScale > 1.3f
        val previewHeight = minOf(maxWidth * 9 / 16,
            if (compact) (maxHeight - 180.dp).coerceAtLeast(72.dp) else maxHeight * .36f)
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            if (!full) Header(name, saved, canUndo && enabled, canRedo && enabled, edit != null, actions)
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
            val preview = if (full) Modifier.weight(1f).fillMaxWidth()
                else Modifier.padding(horizontal = 13.dp).widthIn(max = previewHeight * 16 / 9)
                    .fillMaxWidth().aspectRatio(16f/9).clip(RoundedCornerShape(10.dp))
            Box(preview.background(Color.Black), contentAlignment = Alignment.Center) {
                if (rendered || Glyph.Video !in hidden) video()
                if (!rendered && Glyph.Text !in hidden && edit.title.isNotBlank()) {
                    TitlePreview(edit, position)
                }
                Box(Modifier.align(Alignment.TopStart).padding(8.dp)) { BadgeText("16:9") }
                Box(Modifier.align(Alignment.TopEnd).sizeIn(minWidth = 54.dp, minHeight = 44.dp)
                    .clickable(onClick = actions.fit), contentAlignment = Alignment.Center) {
                    BadgeText(if (fill) "Fill" else "Fit")
                }
                Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(.62f))))
                    .padding(start = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                    TimeReadout(position, edit.length, Modifier.weight(1f))
                    ActionIcon(Glyph.Full, if (full) "Exit fullscreen" else "Fullscreen") { full = !full }
                }
            }
            if (!compact || full) Playback(playing, speed, position, edit, enabled && !rendered, actions)
            if (!full) {
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(key(selected, panel != null) { rememberScrollState() })) {
                    if (compact) Playback(playing, speed, position, edit, enabled && !rendered, actions)
                    HorizontalDivider(color = Outline)
                    if (notice != null) Text(notice, Modifier.padding(horizontal = 16.dp, vertical = 6.dp), color = Lavender)
                    if (panel != null) panel()
                    else {
                        LayersList(edit, hidden, actions.layer, actions.tool)
                        Timeline(edit, position, actions.seek, frames, wave,
                            actions.scrubStart, actions.scrub, actions.scrubEnd)
                        Box(Modifier.padding(horizontal = 13.dp).fillMaxWidth().heightIn(min = 44.dp)
                            .clip(RoundedCornerShape(8.dp)).background(Color(0xFF25232D))
                            .border(1.dp, Outline, RoundedCornerShape(8.dp)).clickable(enabled = enabled, onClick = actions.add)
                            .padding(6.dp), contentAlignment = Alignment.Center) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Mark(Glyph.Plus, 19)
                                Text("Add clip", modifier = Modifier.padding(start = 6.dp))
                            }
                        }
                        Spacer(Modifier.height(if (large) 16.dp else 2.dp))
                    }
                }
                ToolBar(selected, actions.tool)
            }
        }
    }
}

@Composable
private fun TimeReadout(position: () -> Long, length: Long, modifier: Modifier) {
    val elapsed by remember(position) { derivedStateOf { clockTime(position()) } }
    Text("$elapsed / ${clockTime(length)}", modifier, color = Color.White, fontSize = 13.sp)
}

@Composable
private fun BadgeText(label: String) {
    Text(label, Modifier.background(Color.Black.copy(.64f), RoundedCornerShape(7.dp))
        .padding(horizontal = 9.dp, vertical = 4.dp), color = Color.White, fontSize = 13.sp)
}

@Composable
private fun Header(name: String, saved: String, undo: Boolean, redo: Boolean, ready: Boolean, actions: EditorActions) {
    val large = LocalDensity.current.fontScale > 1.3f
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 3.dp, end = 13.dp),
        verticalAlignment = Alignment.CenterVertically) {
        ActionIcon(Glyph.Back, "Back to projects", action = actions.projects)
        Column(Modifier.weight(1f).heightIn(min = 44.dp).clickable(onClick = actions.info)
            .padding(horizontal = 7.dp, vertical = 4.dp), verticalArrangement = Arrangement.Center) {
            Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(saved, color = Muted, fontSize = 12.sp, lineHeight = 16.sp, maxLines = if (large) 2 else 1,
                overflow = TextOverflow.Ellipsis)
        }
        ActionIcon(Glyph.Undo, "Undo", undo, actions.undo)
        ActionIcon(Glyph.Redo, "Redo", redo, actions.redo)
        Box(Modifier.heightIn(min = 44.dp).clickable(enabled = ready, onClick = actions.export),
            contentAlignment = Alignment.Center) {
            Text("Export", color = Color.White, fontWeight = FontWeight.Medium,
                modifier = Modifier.background(if (ready) Action else Outline, RoundedCornerShape(8.dp))
                    .padding(horizontal = if (large) 9.dp else 17.dp, vertical = 8.dp))
        }
        ActionIcon(Glyph.More, "Settings and account", action = actions.settings)
    }
}

@Composable
private fun Playback(playing: Boolean, speed: Float, position: () -> Long, edit: Edit, editable: Boolean, actions: EditorActions) {
    val length = edit.length
    val canSplit by remember(edit, position) {
        derivedStateOf { position().let { at -> edit.split(edit.clipAt(at), at) != null } }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().heightIn(min = 60.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.align(Alignment.CenterStart).padding(start = if (maxWidth > 410.dp && LocalDensity.current.fontScale < 1.3f) maxWidth / 6 else 8.dp)) {
            ActionIcon(Glyph.Split, "Split clip at playhead", editable && canSplit, actions.split)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            ActionIcon(Glyph.Prev, "Back five seconds") { actions.seek((position()-5000).coerceAtLeast(0)) }
            Box(Modifier.size(48.dp).clip(CircleShape).background(Action).clickable(onClick = actions.play)
                .semantics { contentDescription = if (playing) "Pause" else "Play" }, contentAlignment = Alignment.Center) {
                Mark(if (playing) Glyph.Pause else Glyph.Play, 28, Color.White)
            }
            ActionIcon(Glyph.Next, "Forward five seconds") { actions.seek((position()+5000).coerceAtMost(length - 1)) }
        }
        Box(Modifier.align(Alignment.CenterEnd).padding(end = if (maxWidth > 410.dp && LocalDensity.current.fontScale < 1.3f) maxWidth / 6 else 8.dp).heightIn(min = 44.dp)
            .clickable(onClick = actions.speed), contentAlignment = Alignment.Center) {
            Text(speed.toString().removeSuffix(".0")+"x", modifier = Modifier.background(SurfaceColor, RoundedCornerShape(8.dp))
                .padding(horizontal = 10.dp, vertical = 5.dp), fontSize = 14.sp)
        }
    }
}
