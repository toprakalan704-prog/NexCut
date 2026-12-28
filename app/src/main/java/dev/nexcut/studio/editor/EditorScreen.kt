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
    val appendClip: () -> Unit = {},
    val toggleBeat: () -> Unit = {},
    val deleteLayer: (String) -> Unit = {},
    val splitLayer: (String) -> Unit = {},
    val quickKeyframe: () -> Unit = {}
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
    filterPreviews: Map<Look, Bitmap> = emptyMap(),
    panel: (@Composable () -> Unit)? = null,
    banner: (@Composable () -> Unit)? = null,
    video: @Composable () -> Unit
) {
    var full by rememberSaveable { mutableStateOf(false) }
    var guides by rememberSaveable { mutableStateOf(false) }
    var snapEnabled by rememberSaveable { mutableStateOf(true) }
    var selectedLayerId by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedClipIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    var copiedCurve by remember { mutableStateOf<CubicBezierCurve?>(null) }
    var kfProperty by rememberSaveable { mutableStateOf(KeyframeProperty.Scale) }
    val bridge = LocalStudioBridge.current
    BackHandler(full) { full = false }

    // Clear stale layer/clip selection if the underlying edit removed them.
    LaunchedEffect(edit) {
        if (edit != null) {
            if (selectedLayerId != null && edit.layers.none { it.id == selectedLayerId }) {
                selectedLayerId = null
            }
            if (selectedClipIndex != null && selectedClipIndex !in edit.clips.indices) {
                selectedClipIndex = null
            }
        }
    }

    val panelContext = remember(
        position, actions.seek, snapEnabled, selectedLayerId, selectedClipIndex,
        copiedCurve, filterPreviews, wave, kfProperty
    ) {
        EditorPanelContext(
            positionMs = position,
            seekTo = actions.seek,
            snapEnabled = snapEnabled,
            toggleSnap = { snapEnabled = !snapEnabled },
            selectedLayerId = selectedLayerId,
            selectLayer = { id ->
                selectedLayerId = id
                if (id != null) selectedClipIndex = null
            },
            selectedClipIndex = selectedClipIndex,
            selectClip = { idx ->
                selectedClipIndex = idx
                if (idx != null) selectedLayerId = null
            },
            copiedCurve = copiedCurve,
            copyCurve = { copiedCurve = it },
            filterPreviews = filterPreviews,
            wave = wave,
            openKeyframesFor = { prop ->
                kfProperty = prop
                actions.tool(Glyph.Keyframe)
            },
            initialKeyframeProperty = kfProperty
        )
    }

    val toolbarContext = when {
        selectedLayerId != null -> ToolbarContext.Layer
        selectedClipIndex != null -> ToolbarContext.VideoClip
        else -> ToolbarContext.Project
    }

    CompositionLocalProvider(LocalEditorPanelContext provides panelContext) {
        BoxWithConstraints(Modifier.fillMaxSize().background(Background).safeDrawingPadding().imePadding()) {
            val compact = maxHeight < 460.dp
            val large = LocalDensity.current.fontScale > 1.3f
            val layout = if (full) EditorLayout.Column else editorLayout(maxWidth.value, maxHeight.value)
            val ratio = (if (rendered) null else edit?.canvas?.ratio) ?: videoAspect.coerceIn(.3f, 3f)
            // Keep preview compact when a bottom tool tray is open so Preview + Timeline + Tray stay harmonious.
            val previewHeight = if (compact) (maxHeight - 180.dp).coerceAtLeast(72.dp)
            else if (panel != null) minOf(maxWidth / ratio, maxHeight * 0.30f).coerceAtLeast(148.dp)
            else minOf(maxWidth / ratio, maxHeight * if (ratio < 1f) 0.44f else 0.40f)

            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                if (!full) Header(name, saved, edit != null && enabled, exportLabel, actions)
                if (!full && banner != null) banner()
                if (!full && bridge.missingSourceOffer != null && edit != null) {
                    val offer = bridge.missingSourceOffer
                    Row(
                        Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(SurfaceColor)
                            .border(1.dp, Danger.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 7.dp),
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
                            shape = RoundedCornerShape(12.dp),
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
                        TransportBar(playing, speed, position, edit, enabled && !rendered, actions)
                    }
                    val noticeText: @Composable () -> Unit = {
                        if (notice != null) Text(
                            notice,
                            Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                            color = Mint,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    val canSplitActive by remember(edit, position, selectedLayerId) {
                        derivedStateOf {
                            val at = position()
                            val lid = selectedLayerId
                            if (lid != null) {
                                val l = edit.layers.firstOrNull { it.id == lid }
                                l != null && at - l.startMs >= MIN_CLIP_MS && l.endMs - at >= MIN_CLIP_MS
                            } else {
                                edit.split(edit.clipAt(at), at) != null
                            }
                        }
                    }
                    val canDeleteActive = if (selectedLayerId != null) true else edit.clips.size > 1
                    val atClip by remember(edit, position) { derivedStateOf { edit.clipAt(position()) } }

                    val timeline: @Composable (Boolean) -> Unit = { isLow ->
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
                                canSplit = canSplitActive,
                                split = {
                                    val lid = selectedLayerId
                                    if (lid != null) actions.splitLayer(lid) else actions.split()
                                },
                                canDelete = canDeleteActive,
                                delete = {
                                    val lid = selectedLayerId
                                    if (lid != null) {
                                        actions.deleteLayer(lid)
                                        selectedLayerId = null
                                    } else actions.delete()
                                },
                                canCopy = edit.clips.size < MAX_CLIPS,
                                copy = actions.copy,
                                canMoveEarlier = atClip > 0,
                                canMoveLater = atClip < edit.clips.lastIndex,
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
                                    selectedClipIndex = clipIdx
                                    actions.seek(edit.clipStart(clipIdx))
                                    actions.tool(Glyph.Transition)
                                },
                                moveLayer = actions.moveLayer,
                                trimLayer = actions.trimLayer,
                                selectLayer = { id ->
                                    selectedLayerId = id
                                    selectedClipIndex = null
                                },
                                selectedLayerId = selectedLayerId,
                                selectedClipIndex = selectedClipIndex,
                                selectClip = { idx ->
                                    selectedClipIndex = idx
                                    if (idx != null) selectedLayerId = null
                                },
                                appendClip = actions.appendClip,
                                toggleBeatAtPlayhead = actions.toggleBeat
                            ),
                            low = isLow
                        )
                    }

                    val bottomToolbar: @Composable () -> Unit = {
                        ToolBar(
                            selectedTool = selected,
                            onSelect = actions.tool,
                            context = toolbarContext,
                            onClearSelection = {
                                selectedClipIndex = null
                                selectedLayerId = null
                            },
                            onDirectSplit = {
                                val lid = selectedLayerId
                                if (lid != null) actions.splitLayer(lid) else actions.split()
                            },
                            onDirectDuplicate = actions.copy,
                            onDirectDelete = {
                                val lid = selectedLayerId
                                if (lid != null) {
                                    actions.deleteLayer(lid)
                                    selectedLayerId = null
                                } else actions.delete()
                            },
                            canSplit = canSplitActive,
                            canDelete = canDeleteActive
                        )
                    }

                    val stage: @Composable (Modifier) -> Unit = { modifier ->
                        BoxWithConstraints(modifier) {
                            val stageWidth = maxWidth
                            val reserve = if (large) 80.dp else 56.dp
                            val height = (maxHeight - reserve).coerceAtLeast(90.dp)
                            Column(
                                Modifier.fillMaxSize(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                previewBox(
                                    Modifier.fillMaxWidth()
                                        .height(minOf(height, maxOf(stageWidth / ratio, 160.dp)))
                                        .clip(RoundedCornerShape(12.dp))
                                )
                                Box(Modifier.widthIn(max = 720.dp)) { playback() }
                            }
                        }
                    }

                    when (layout) {
                        EditorLayout.Wide -> {
                            Row(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp)) {
                                stage(Modifier.weight(1f).fillMaxHeight())
                                if (panel != null) {
                                    Column(
                                        Modifier.width(370.dp).fillMaxHeight().padding(start = 10.dp, bottom = 6.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(SurfaceColor)
                                            .border(1.dp, Outline, RoundedCornerShape(14.dp))
                                            .verticalScroll(key(selected) { rememberScrollState() })
                                    ) {
                                        noticeText()
                                        panel()
                                    }
                                }
                            }
                            if (panel == null) noticeText()
                            timeline(false)
                            bottomToolbar()
                        }
                        EditorLayout.Side -> Row(Modifier.weight(1f).fillMaxWidth()) {
                            stage(Modifier.weight(1f).fillMaxHeight().padding(start = 10.dp, end = 6.dp))
                            Column(Modifier.weight(1f).fillMaxHeight()) {
                                Column(
                                    Modifier.weight(1f).fillMaxWidth()
                                        .verticalScroll(key(selected, panel != null) { rememberScrollState() })
                                ) {
                                    noticeText()
                                    if (panel != null) panel() else timeline(true)
                                }
                                bottomToolbar()
                            }
                        }
                        EditorLayout.Column -> {
                            val preview = if (full) Modifier.weight(1f).fillMaxWidth()
                            else Modifier.fillMaxWidth().height(previewHeight)
                                .padding(horizontal = 8.dp)
                                .clip(RoundedCornerShape(12.dp))
                            previewBox(preview)
                            if (!compact || full) playback()
                            if (!full) {
                                Column(
                                    Modifier.weight(1f).fillMaxWidth()
                                        .verticalScroll(key(selected, panel != null) { rememberScrollState() })
                                ) {
                                    if (compact) playback()
                                    noticeText()
                                    if (panel != null) {
                                        // Keep a compact timeline strip visible ABOVE the tool tray so the timeline is NEVER hidden!
                                        timeline(true)
                                        HorizontalDivider(color = Outline)
                                        Box(
                                            Modifier.fillMaxWidth()
                                                .background(SurfaceColor)
                                        ) {
                                            panel()
                                        }
                                    } else {
                                        timeline(false)
                                        Spacer(Modifier.height(if (large) 14.dp else 4.dp))
                                    }
                                }
                                bottomToolbar()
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
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold
    )
}

@Composable
private fun BadgeText(label: String, tint: Color = Color.White) {
    Text(
        label,
        Modifier.background(Color(0xC2090A0E), RoundedCornerShape(6.dp))
            .padding(horizontal = 7.dp, vertical = 3.dp),
        color = tint,
        fontSize = 10.5.sp,
        lineHeight = 13.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1
    )
}

/** Crisp preview HUD badges: ratio, clip count, active look/keyframe/mask/chroma, guides & fullscreen. */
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
    Row(Modifier.align(Alignment.TopStart).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        BadgeText(
            when {
                rendered -> "Rendered"
                edit.canvas.ratio != null -> edit.canvas.label
                else -> aspectLabel(ratio)
            },
            if (rendered) TrackAudio else Color.White
        )
        if (!rendered && edit.clips.size > 1) BadgeText("Clip $clip/${edit.clips.size}")
        if (!rendered && !ColorMath.isNeutral(edit)) {
            BadgeText(if (edit.look == Look.None) "Adjusted" else edit.look.label, Accent)
        }
        if (!rendered && edit.keyframes.isNotEmpty()) BadgeText("◆ Keyframed", TrackKeyframe)
        if (!rendered && edit.chromaKey.enabled) BadgeText("Chroma", TrackAudio)
        if (!rendered && edit.mask.isActive) BadgeText("Mask", TrackFx)
    }
    if (!rendered && edit.canvas.ratio != null) {
        Box(
            Modifier.align(Alignment.TopEnd).sizeIn(minWidth = 50.dp, minHeight = 40.dp)
                .clickable(role = Role.Button, onClick = fit)
                .semantics { contentDescription = "Video fit" },
            contentAlignment = Alignment.Center
        ) {
            BadgeText(if (edit.fillCanvas) "Fill" else "Fit")
        }
    }
    Row(
        Modifier.align(Alignment.BottomEnd).padding(6.dp)
            .background(Color(0xB8090A0E), RoundedCornerShape(10.dp))
    ) {
        HudIcon(Glyph.Guides, if (guides) "Hide safe area guides" else "Show safe area guides", toggleGuides)
        HudIcon(Glyph.Full, if (full) "Exit fullscreen" else "Fullscreen", toggleFull)
    }
}

@Composable
private fun HudIcon(icon: Glyph, label: String, action: () -> Unit) {
    Box(
        Modifier.size(36.dp).clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = action)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        Mark(icon, 18, Color.White)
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
        val chip = maxWidth / LocalDensity.current.fontScale >= 340.dp
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 4.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ActionIcon(Glyph.Back, "Back to home", width = 38, action = actions.projects)
            Column(
                Modifier.weight(1f).heightIn(min = 40.dp).clickable(onClick = actions.info)
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    name,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    saved,
                    color = Muted,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    maxLines = if (large) 2 else 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (chip) {
                Row(
                    Modifier.clip(RoundedCornerShape(10.dp))
                        .background(SurfaceColor)
                        .border(1.dp, Outline, RoundedCornerShape(10.dp))
                        .clickable(enabled = ready, onClick = actions.export)
                        .semantics { contentDescription = "Export size $exportLabel. Change in export settings" }
                        .padding(start = 9.dp, end = 4.dp, top = 5.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(exportLabel, color = if (ready) Ink else Muted, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    Mark(Glyph.Down, 14, Muted)
                }
            }
            Spacer(Modifier.width(6.dp))
            Box(
                Modifier.clip(CircleShape)
                    .background(if (ready) Accent else Outline)
                    .clickable(enabled = ready, onClick = actions.export)
                    .padding(horizontal = if (large) 10.dp else 14.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "Export",
                    color = if (ready) OnAccent else Muted,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.5.sp
                )
            }
            ActionIcon(Glyph.More, "Settings and account", width = 36, action = actions.settings)
        }
    }

/** Sleek transport bar with timecode, Play/Pause, quick ±5s step, and inline '◆+ Keyframe' trigger. */
@Composable
private fun TransportBar(
    playing: Boolean,
    speed: Float,
    position: () -> Long,
    edit: Edit,
    editable: Boolean,
    actions: EditorActions
) {
    val length = edit.effectiveLength.coerceAtLeast(1L)
    val stacked = LocalDensity.current.fontScale > 1.3f
    Column(Modifier.fillMaxWidth().background(Background)) {
        if (stacked) TimeReadout(position, length, Modifier.fillMaxWidth().padding(top = 4.dp).wrapContentWidth())
        Box(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            if (!stacked) TimeReadout(position, length, Modifier.align(Alignment.CenterStart))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionIcon(Glyph.Prev, "Back five seconds", width = 34) { actions.seek((position() - 5000).coerceAtLeast(0)) }
                Box(
                    Modifier.size(38.dp).clip(CircleShape).background(Ink)
                        .clickable(role = Role.Button, onClick = actions.play)
                        .semantics { contentDescription = if (playing) "Pause" else "Play" },
                    contentAlignment = Alignment.Center
                ) {
                    Mark(if (playing) Glyph.Pause else Glyph.Play, 17, Background)
                }
                ActionIcon(Glyph.Next, "Forward five seconds", width = 34) { actions.seek((position() + 5000).coerceAtMost(length - 1)) }
            }
            Row(
                Modifier.align(Alignment.CenterEnd),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Quick Alight-Motion / CapCut Diamond Keyframe trigger right beside transport
                Row(
                    Modifier.height(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(TrackKeyframe.copy(alpha = 0.16f))
                        .border(1.dp, TrackKeyframe.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                        .clickable(enabled = editable, role = Role.Button, onClick = actions.quickKeyframe)
                        .semantics { contentDescription = "Add or edit keyframe" }
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Mark(Glyph.Keyframe, 12, TrackKeyframe)
                    Text("KF", color = TrackKeyframe, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
        }
    }
}
