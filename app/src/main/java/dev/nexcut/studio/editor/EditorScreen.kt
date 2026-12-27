package dev.nexcut.studio.editor

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.nexcut.studio.*
import dev.nexcut.studio.ui.theme.*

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
    val projects: () -> Unit,
    val info: () -> Unit,
    val undo: () -> Unit,
    val export: () -> Unit,
    val add: () -> Unit,
    val play: () -> Unit,
    val seek: (Long) -> Unit,
    val speed: () -> Unit,
    val fit: () -> Unit,
    val layer: (Glyph) -> Unit,
    val tool: (Glyph) -> Unit,
    val settings: () -> Unit = {},
    val scrubStart: () -> Unit = {},
    val scrub: (Long) -> Unit = seek,
    val scrubEnd: (Long) -> Unit = seek,
    val redo: () -> Unit = {},
    val split: () -> Unit = {},
    val copy: () -> Unit = {},
    val move: (Int) -> Unit = {},
    val delete: () -> Unit = {},
    val trim: (Int, Long, Long) -> Unit = { _, _, _ -> },
    val moveLayer: (String, Long) -> Unit = { _, _ -> },
    val trimLayer: (String, Long, Long) -> Unit = { _, _, _ -> },
)

@Composable
internal fun EditorScreen(
    edit: Edit?,
    name: String,
    saved: String,
    canUndo: Boolean,
    enabled: Boolean,
    playing: Boolean,
    speed: Float,
    position: () -> Long,
    hidden: Set<Glyph>,
    frames: List<Bitmap>,
    wave: Wave?,
    actions: EditorActions,
    rendered: Boolean = false,
    notice: String? = null,
    selected: Glyph = Glyph.Edit,
    canRedo: Boolean = false,
    exportLabel: String = "1080p",
    /** Width divided by height of the picture the player shows. */
    videoAspect: Float = 16f / 9,
    panel: (@Composable () -> Unit)? = null,
    banner: (@Composable () -> Unit)? = null,
    video: @Composable () -> Unit
) {
    var full by rememberSaveable { mutableStateOf(false) }
    var guides by rememberSaveable { mutableStateOf(false) }
    var snapEnabled by rememberSaveable { mutableStateOf(true) }
    var selectedLayerId by rememberSaveable { mutableStateOf<String?>(null) }
    val bridge = LocalStudioBridge.current
    BackHandler(full) { full = false }

    val panelContext = remember(position, actions.seek, snapEnabled, selectedLayerId) {
        EditorPanelContext(
            positionMs = position,
            seekTo = actions.seek,
            snapEnabled = snapEnabled,
            toggleSnap = { snapEnabled = !snapEnabled },
            selectedLayerId = selectedLayerId,
            selectLayer = { selectedLayerId = it }
        )
    }

    CompositionLocalProvider(LocalEditorPanelContext provides panelContext) {
        BoxWithConstraints(Modifier.fillMaxSize().background(Background).safeDrawingPadding().imePadding()) {
            val compact = maxHeight < 460.dp
            val large = LocalDensity.current.fontScale > 1.3f
            val layout = if (full) EditorLayout.Column else editorLayout(maxWidth.value, maxHeight.value)
            val ratio = (if (rendered) null else edit?.canvas?.ratio) ?: videoAspect.coerceIn(.3f, 3f)
            val previewHeight = if (compact) (maxHeight - 180.dp).coerceAtLeast(72.dp)
            else minOf(maxWidth / ratio, maxHeight * if (ratio < 1f) .44f else .40f)

            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                if (!full) Header(name, saved, edit != null && enabled, exportLabel, actions)
                if (!full && banner != null) banner()
                if (!full && bridge.missingSourceOffer != null && edit != null) {
                    val offer = bridge.missingSourceOffer
                    Row(
                        Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(SurfaceColor)
                            .border(1.dp, Danger.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Mark(Glyph.Warning, 18, Danger)
                        Text(
                            offer.message,
                            Modifier.weight(1f).padding(horizontal = 8.dp),
                            color = Danger,
                            fontSize = 12.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        TextButton(onClick = offer.relink, enabled = enabled) {
                            Text("Relink", color = Accent, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                if (edit == null) {
                    Column(
                        Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Mark(Glyph.Video, 48, Accent)
                        Text("Start a project", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(16.dp))
                        Text(notice ?: "Choose a video to edit on this device.", textAlign = TextAlign.Center, color = Muted)
                        Button(
                            actions.add,
                            enabled = enabled,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = OnAccent),
                            modifier = Modifier.padding(top = 20.dp)
                        ) { Text("Open video") }
                        TextButton(actions.projects, enabled = enabled) { Text("Projects & recovery") }
                        TextButton(actions.settings) { Text("Settings & account") }
                        Text("Cutvia Mobile ${BuildConfig.VERSION_NAME}", color = Muted, fontSize = 12.sp)
                    }
                } else {

                val previewBox: @Composable (Modifier) -> Unit = { modifier ->
                    BoxWithConstraints(
                        modifier.background(Color.Black),
                        contentAlignment = Alignment.Center
                    ) {
                        val wide = minOf(maxWidth, maxHeight * ratio)
                        Box(Modifier.size(wide, wide / ratio).clipToBounds(), contentAlignment = Alignment.Center) {
                            if (rendered || Glyph.Video !in hidden) video()
                            if (!rendered) LayerPreview(edit, position)
                            if (!rendered && Glyph.Text !in hidden && edit.title.isNotBlank()) TitlePreview(edit, position)
                            if (guides) SafeGuides()
                        }
                        Hud(edit, position, rendered, ratio, guides, { guides = !guides }, full, { full = !full }, actions.fit)
                    }
                }

                val playback: @Composable () -> Unit = {
                    Playback(playing, speed, position, edit, enabled && !rendered, actions)
                }
                val noticeText: @Composable () -> Unit = {
                    if (notice != null) Text(notice, Modifier.padding(horizontal = 16.dp, vertical = 6.dp), color = Mint, fontSize = 13.sp)
                }

                val timeline: @Composable () -> Unit = {
                    val canSplit by remember(edit, position) {
                        derivedStateOf { position().let { at -> edit.split(edit.clipAt(at), at) != null } }
                    }
                    val at by remember(edit, position) { derivedStateOf { edit.clipAt(position()) } }
                    Timeline(
                        edit = edit,
                        position = position,
                        seek = actions.seek,
                        frames = frames,
                        wave = wave,
                        scrubStart = actions.scrubStart,
                        scrub = actions.scrub,
                        scrubEnd = actions.scrubEnd,
                        tools = TimelineTools(
                            canSplit = canSplit,
                            split = actions.split,
                            canDelete = edit.clips.size > 1,
                            delete = actions.delete,
                            canCopy = edit.clips.size < MAX_CLIPS,
                            copy = actions.copy,
                            canMoveEarlier = at > 0,
                            canMoveLater = at < edit.clips.lastIndex,
                            move = actions.move,
                            canUndo = canUndo,
                            undo = actions.undo,
                            canRedo = canRedo,
                            redo = actions.redo,
                            add = actions.tool,
                            trim = actions.trim,
                            hidden = hidden,
                            toggle = actions.layer,
                            editable = enabled && !rendered,
                            snapEnabled = snapEnabled,
                            toggleSnap = { snapEnabled = !snapEnabled },
                            selectTransition = { clipIdx ->
                                actions.seek(edit.clipStart(clipIdx))
                                actions.tool(Glyph.Mask)
                            },
                            moveLayer = actions.moveLayer,
                            trimLayer = actions.trimLayer,
                            selectLayer = { id ->
                                selectedLayerId = id
                                actions.tool(Glyph.Layers)
                            },
                            selectedLayerId = selectedLayerId
                        ),
                        low = layout == EditorLayout.Side
                    )
                }

                val stage: @Composable (Modifier) -> Unit = { modifier ->
                    BoxWithConstraints(modifier) {
                        val stageWidth = maxWidth
                        val reserve = if (large) 92.dp else 68.dp
                        val height = (maxHeight - reserve).coerceAtLeast(90.dp)
                        Column(
                            Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            previewBox(
                                Modifier.fillMaxWidth()
                                    .height(minOf(height, maxOf(stageWidth / ratio, 160.dp)))
                                    .clip(RoundedCornerShape(16.dp))
                            )
                            Box(Modifier.widthIn(max = 720.dp)) { playback() }
                        }
                    }
                }

                when (layout) {
                    EditorLayout.Wide -> {
                        Row(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 14.dp)) {
                            stage(Modifier.weight(1f).fillMaxHeight())
                            if (panel != null) {
                                Column(
                                    Modifier.width(380.dp).fillMaxHeight().padding(start = 12.dp, bottom = 8.dp)
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(SurfaceColor)
                                        .border(1.dp, Outline, RoundedCornerShape(18.dp))
                                        .verticalScroll(key(selected) { rememberScrollState() })
                                ) {
                                    noticeText()
                                    panel()
                                }
                            }
                        }
                        if (panel == null) noticeText()
                        timeline()
                        ToolBar(selected, actions.tool)
                    }
                    EditorLayout.Side -> Row(Modifier.weight(1f).fillMaxWidth()) {
                        stage(Modifier.weight(1f).fillMaxHeight().padding(start = 14.dp, end = 6.dp))
                        Column(Modifier.weight(1f).fillMaxHeight()) {
                            Column(
                                Modifier.weight(1f).fillMaxWidth()
                                    .verticalScroll(key(selected, panel != null) { rememberScrollState() })
                            ) {
                                noticeText()
                                if (panel != null) panel() else timeline()
                            }
                            ToolBar(selected, actions.tool)
                        }
                    }
                    EditorLayout.Column -> {
                        val preview = if (full) Modifier.weight(1f).fillMaxWidth()
                        else Modifier.fillMaxWidth().height(previewHeight)
                            .padding(horizontal = 10.dp)
                            .clip(RoundedCornerShape(16.dp))
                        previewBox(preview)
                        if (!compact || full) playback()
                        if (!full) {
                            Column(
                                Modifier.weight(1f).fillMaxWidth()
                                    .verticalScroll(key(selected, panel != null) { rememberScrollState() })
                            ) {
                                if (compact) playback()
                                HorizontalDivider(color = Outline)
                                noticeText()
                                if (panel != null) {
                                    panel()
                                } else {
                                    timeline()
                                    Spacer(Modifier.height(if (large) 16.dp else 4.dp))
                                }
                            }
                            ToolBar(selected, actions.tool)
                        }
                    }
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
    Text(
        androidx.compose.ui.text.buildAnnotatedString {
            append(elapsed)
            pushStyle(androidx.compose.ui.text.SpanStyle(color = Muted))
            append(" / $total")
            pop()
        },
        modifier.semantics { contentDescription = "$elapsed of $total" },
        color = Ink,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium
    )
}

@Composable
private fun BadgeText(label: String, on: Boolean = false) {
    Text(
        label,
        Modifier.background(Color(0xB80C1018), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        color = if (on) Accent else Color.White,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1
    )
}

/** Facts and switches that sit on top of the preview: frame shape, clip, color, guides, fit and fullscreen. */
@Composable
private fun BoxScope.Hud(
    edit: Edit,
    position: () -> Long,
    rendered: Boolean,
    ratio: Float,
    guides: Boolean,
    toggleGuides: () -> Unit,
    full: Boolean,
    toggleFull: () -> Unit,
    fit: () -> Unit
) {
    val clip by remember(edit, position) { derivedStateOf { edit.clipAt(position()) + 1 } }
    Row(Modifier.align(Alignment.TopStart).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        BadgeText(
            when {
                rendered -> "Rendered"
                edit.canvas.ratio != null -> edit.canvas.label
                else -> aspectLabel(ratio)
            },
            rendered
        )
        if (!rendered && edit.clips.size > 1) BadgeText("Clip $clip/${edit.clips.size}")
        if (!rendered && !ColorMath.isNeutral(edit)) {
            BadgeText(if (edit.look == Look.None) "Adjusted" else edit.look.name, true)
        }
        if (!rendered && edit.mask.isActive) BadgeText("Mask", true)
    }
    if (!rendered && edit.canvas.ratio != null) {
        Box(
            Modifier.align(Alignment.TopEnd).sizeIn(minWidth = 54.dp, minHeight = 44.dp)
                .clickable(role = Role.Button, onClick = fit)
                .semantics { contentDescription = "Video fit" },
            contentAlignment = Alignment.Center
        ) {
            BadgeText(if (edit.fillCanvas) "Fill" else "Fit")
        }
    }
    Row(
        Modifier.align(Alignment.BottomEnd).padding(6.dp)
            .background(Color(0xB80C1018), RoundedCornerShape(12.dp))
    ) {
        HudIcon(Glyph.Guides, if (guides) "Hide safe area guides" else "Show safe area guides", toggleGuides)
        HudIcon(Glyph.Full, if (full) "Exit fullscreen" else "Fullscreen", toggleFull)
    }
}

@Composable
private fun HudIcon(icon: Glyph, label: String, action: () -> Unit) {
    Box(
        Modifier.size(40.dp).clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = action)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        Mark(icon, 20, Color.White)
    }
}

/** "16:9" for common shapes, otherwise a decimal such as "1.90:1". */
internal fun aspectLabel(ratio: Float): String =
    listOf("9:16" to 9f / 16, "16:9" to 16f / 9, "1:1" to 1f, "4:5" to .8f, "4:3" to 4f / 3, "3:4" to .75f, "21:9" to 21f / 9)
        .firstOrNull { kotlin.math.abs(it.second - ratio) < .015f }?.first ?: "%.2f:1".format(java.util.Locale.ROOT, ratio)

/** Title-safe box and thirds, for the editor only. Never exported. */
@Composable
private fun SafeGuides() {
    val accent = Accent
    Canvas(Modifier.fillMaxSize()) {
        val line = Color.White.copy(.35f)
        for (i in 1..2) {
            drawLine(line, Offset(size.width * i / 3, 0f), Offset(size.width * i / 3, size.height), 1.dp.toPx())
            drawLine(line, Offset(0f, size.height * i / 3), Offset(size.width, size.height * i / 3), 1.dp.toPx())
        }
        drawRect(
            accent.copy(.85f),
            Offset(size.width * .06f, size.height * .06f),
            Size(size.width * .88f, size.height * .88f),
            style = Stroke(1.dp.toPx())
        )
    }
}

@Composable
private fun Header(name: String, saved: String, ready: Boolean, exportLabel: String, actions: EditorActions) =
    BoxWithConstraints {
        val large = LocalDensity.current.fontScale > 1.3f
        val chip = maxWidth / LocalDensity.current.fontScale >= 350.dp
        Row(
            Modifier.fillMaxWidth().heightIn(min = 58.dp).padding(start = 4.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ActionIcon(Glyph.Back, "Back to home", action = actions.projects)
            Column(
                Modifier.weight(1f).heightIn(min = 44.dp).clickable(onClick = actions.info)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    name,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    saved,
                    color = Muted,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    maxLines = if (large) 2 else 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (chip) {
                Box(
                    Modifier.heightIn(min = 44.dp).clickable(enabled = ready, onClick = actions.export)
                        .semantics { contentDescription = "Export size $exportLabel. Change in export settings" },
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        Modifier.clip(RoundedCornerShape(12.dp))
                            .background(SurfaceColor)
                            .border(1.dp, Outline, RoundedCornerShape(12.dp))
                            .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(exportLabel, color = if (ready) Ink else Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Mark(Glyph.Down, 15, Muted)
                    }
                }
            }
            Spacer(Modifier.width(6.dp))
            Box(
                Modifier.heightIn(min = 44.dp).clickable(enabled = ready, onClick = actions.export),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "Export",
                    color = if (ready) OnAccent else Muted,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    modifier = Modifier.clip(RoundedCornerShape(14.dp))
                        .background(if (ready) Accent else Outline)
                        .padding(horizontal = if (large) 10.dp else 16.dp, vertical = 8.dp)
                )
            }
            ActionIcon(Glyph.More, "Settings and account", action = actions.settings)
        }
    }

@Composable
private fun Playback(
    playing: Boolean,
    speed: Float,
    position: () -> Long,
    edit: Edit,
    editable: Boolean,
    actions: EditorActions
) {
    val length = edit.effectiveLength.coerceAtLeast(1L)
    val progress by remember(position, length) {
        derivedStateOf { (position().toFloat() / length).coerceIn(0f, 1f) }
    }
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp).height(4.dp).clip(CircleShape).background(Outline)) {
            Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(Accent))
        }
        val stacked = LocalDensity.current.fontScale > 1.3f
        if (stacked) TimeReadout(position, length, Modifier.fillMaxWidth().padding(top = 4.dp).wrapContentWidth())
        Box(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
            if (!stacked) TimeReadout(position, length, Modifier.align(Alignment.CenterStart))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionIcon(Glyph.Prev, "Back five seconds") { actions.seek((position() - 5000).coerceAtLeast(0)) }
                Box(
                    Modifier.size(44.dp).clip(CircleShape).background(Accent)
                        .clickable(role = Role.Button, onClick = actions.play)
                        .semantics { contentDescription = if (playing) "Pause" else "Play" },
                    contentAlignment = Alignment.Center
                ) {
                    Mark(if (playing) Glyph.Pause else Glyph.Play, 20, OnAccent)
                }
                ActionIcon(Glyph.Next, "Forward five seconds") { actions.seek((position() + 5000).coerceAtMost(length - 1)) }
            }
            Box(
                Modifier.align(Alignment.CenterEnd).heightIn(min = 44.dp)
                    .clickable(enabled = editable, onClick = actions.speed)
                    .semantics { contentDescription = "Preview speed ${speed}x" },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    speed.toString().removeSuffix(".0") + "x",
                    modifier = Modifier.clip(RoundedCornerShape(10.dp))
                        .background(SurfaceColor)
                        .border(1.dp, Outline, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
