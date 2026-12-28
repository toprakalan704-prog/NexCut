package dev.nexcut.studio.editor

import android.graphics.Bitmap
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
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
    val selectedLayerId: String? = null,
    val selectedClipIndex: Int? = null,
    val selectClip: (Int?) -> Unit = {},
    val appendClip: () -> Unit = {},
    val toggleBeatAtPlayhead: () -> Unit = {}
)

private val TitleHeight = 30.dp
private val LayerHeight = 30.dp
private val VideoHeight = 58.dp
private val AudioHeight = 40.dp
private val LaneGap = 5.dp

/** Shortest clip the trim handles allow; easier to grab again than the engine's minimum. */
private const val MIN_TRIM_MS = MIN_CLIP_MS * 5

/**
 * Multi-track timeline with a FIXED CENTER PLAYHEAD while tracks slide smoothly underneath.
 * Supports two-finger pinch-to-zoom, real sequential filmstrips, audio waveforms with fades and
 * beat markers, '+' append button at clip end, tap-to-select clip/layer contextual tools,
 * direct drag/trim handles, and magnetic snapping with haptic feedback.
 */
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
    val titleLane = if (low) 24.dp else TitleHeight
    val layerLane = if (low) 24.dp else LayerHeight
    val videoLane = if (low) 46.dp else VideoHeight
    val audioLane = if (low) 30.dp else AudioHeight
    var zoom by rememberSaveable { mutableFloatStateOf(1.25f) }
    val length = edit.effectiveLength.coerceAtLeast(1L)
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val go by rememberUpdatedState(seek)
    val dragStart by rememberUpdatedState(scrubStart)
    val drag by rememberUpdatedState(scrub)
    val dragEnd by rememberUpdatedState(scrubEnd)
    val latestEdit by rememberUpdatedState(edit)
    val shape = RoundedCornerShape(9.dp)
    val rulerHeight = (24 * density.fontScale.coerceAtLeast(1f)).dp
    var activeSnap by remember { mutableStateOf<SnapPoint?>(null) }

    // Compact timeline utility strip: Snap, Undo/Redo, Split, Beat Marker, Zoom readout & Fit
    Row(
        Modifier.fillMaxWidth()
            .background(SurfaceColor)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        ActionIcon(Glyph.Undo, "Undo", tools.editable && tools.canUndo, 32, tools.undo)
        ActionIcon(Glyph.Redo, "Redo", tools.editable && tools.canRedo, 32, tools.redo)
        Box(Modifier.size(1.dp, 18.dp).background(Outline))
        ActionIcon(Glyph.Split, "Split at playhead", tools.editable && tools.canSplit, 32, tools.split)
        if (edit.clips.size > 1) {
            ActionIcon(Glyph.Earlier, "Move clip earlier", tools.editable && tools.canMoveEarlier, 30) { tools.move(-1) }
            ActionIcon(Glyph.Later, "Move clip later", tools.editable && tools.canMoveLater, 30) { tools.move(1) }
        }
        Box(Modifier.size(1.dp, 18.dp).background(Outline))

        // Magnetic Snap pill
        Row(
            Modifier.height(30.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(if (tools.snapEnabled) AccentSoft else Raised)
                .border(1.dp, if (tools.snapEnabled) Accent.copy(alpha = 0.65f) else Outline, RoundedCornerShape(8.dp))
                .clickable(role = Role.Switch, onClick = tools.toggleSnap)
                .semantics {
                    contentDescription = "Magnetic snap"
                    stateDescription = if (tools.snapEnabled) "On" else "Off"
                }
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Mark(Glyph.Snap, 14, if (tools.snapEnabled) Accent else Muted)
            Text("Snap", color = if (tools.snapEnabled) Accent else Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }

        // Beat marker quick toggle
        Row(
            Modifier.height(30.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(if (edit.beatMarkersMs.isNotEmpty()) TrackKeyframe.copy(alpha = 0.14f) else Raised)
                .border(1.dp, if (edit.beatMarkersMs.isNotEmpty()) TrackKeyframe.copy(alpha = 0.55f) else Outline, RoundedCornerShape(8.dp))
                .clickable(enabled = tools.editable, role = Role.Button) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    tools.toggleBeatAtPlayhead()
                }
                .semantics { contentDescription = "Toggle beat marker at playhead" }
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Mark(Glyph.Beat, 14, TrackKeyframe)
            Text(
                if (edit.beatMarkersMs.isEmpty()) "Beat" else "Beats ${edit.beatMarkersMs.size}",
                color = TrackKeyframe,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        Spacer(Modifier.width(4.dp))
        ActionIcon(Glyph.Minus, "Zoom out", zoom > 0.5f, 32) { zoom = (zoom - 0.35f).coerceAtLeast(0.5f) }
        Text(
            "${(zoom * 10).roundToInt() / 10f}×".replace(".0×", "×"),
            color = Muted,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(min = 28.dp)
        )
        ActionIcon(Glyph.Plus, "Zoom in", zoom < 8f, 30) { zoom = (zoom + 0.35f).coerceAtMost(8f) }
        if (abs(zoom - 1f) > 0.1f) {
            Box(
                Modifier.height(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Raised)
                    .border(1.dp, Outline, RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button) { zoom = 1f }
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("Fit", color = Ink, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
    HorizontalDivider(color = Outline)

    val visibleLayers = remember(edit.layers) {
        edit.layers.sortedByDescending { it.zIndex }
    }

    Row(Modifier.fillMaxWidth().background(Background)) {
        // Left fixed lane labels (V1, T1, FX, ST, A1)
        Column(
            Modifier.width(42.dp).background(SurfaceColor).padding(horizontal = 4.dp, vertical = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(rulerHeight))
            visibleLayers.forEach { layer ->
                val (tag, tint) = layerBadgeMeta(layer.kind)
                val isSelected = tools.selectedLayerId == layer.id
                Box(
                    Modifier.fillMaxWidth().height(layerLane)
                        .clip(RoundedCornerShape(7.dp))
                        .background(if (isSelected) tint.copy(alpha = 0.22f) else Raised)
                        .border(1.dp, if (isSelected) tint else Outline, RoundedCornerShape(7.dp))
                        .clickable { tools.selectLayer(layer.id) }
                        .semantics { contentDescription = "Layer ${layer.name}" },
                    contentAlignment = Alignment.Center
                ) {
                    if (!layer.visible) {
                        Mark(Glyph.Hidden, 14, Muted)
                    } else {
                        Text(tag, color = tint, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
                Spacer(Modifier.height(LaneGap))
            }
            if (edit.title.isNotBlank()) {
                LaneTag("T1", "Text", titleLane, TrackText, Glyph.Text, tools)
            } else {
                EmptyLaneTag("T1", titleLane, Glyph.Text, tools)
            }
            Spacer(Modifier.height(LaneGap))
            LaneTag("V1", "Video", videoLane, Ink, Glyph.Video, tools)
            Spacer(Modifier.height(LaneGap))
            if (edit.audio != null) {
                LaneTag("A1", "Audio", audioLane, TrackAudio, Glyph.Audio, tools)
            } else {
                EmptyLaneTag("A1", audioLane, Glyph.Audio, tools)
            }
            Spacer(Modifier.height(6.dp))
        }

        // Sliding multi-track viewport with FIXED CENTER PLAYHEAD & two-finger pinch-to-zoom
        BoxWithConstraints(Modifier.weight(1f).background(Background)) {
            val viewportPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
            val halfViewportDp = maxWidth / 2f
            val baseTrackPx = (viewportPx * 0.82f).coerceAtLeast(160f)
            val trackWidthPx = (baseTrackPx * zoom).coerceAtLeast(120f)
            val trackWidthDp = with(density) { trackWidthPx.toDp() }
            val thresholdMs = remember(trackWidthPx, length) {
                TimelineSnap.thresholdMsForZoom(trackWidthPx, length, snapPx = 12f)
            }

            // Offset puts current playhead position() ALWAYS at the horizontal center of the viewport!
            val slideOffsetPx by remember(length, trackWidthPx) {
                derivedStateOf {
                    val frac = (position().toFloat() / length).coerceIn(0f, 1f)
                    -(frac * trackWidthPx).roundToInt()
                }
            }

            Box(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(4.dp))
                    .semantics {
                        contentDescription = "Timeline"
                        progressBarRangeInfo = ProgressBarRangeInfo(position().toFloat() / length, 0f..1f)
                        setProgress { go(timelinePosition(it, 1f, length)); true }
                    }
                    // Two-finger pinch-to-zoom + pan directly on the timeline
                    .pointerInput(length, tools.snapEnabled) {
                        detectTransformGestures { _, pan, gestureZoom, _ ->
                            if (abs(gestureZoom - 1f) > 0.005f) {
                                zoom = (zoom * gestureZoom).coerceIn(0.5f, 8f)
                            } else if (abs(pan.x) > 0.5f) {
                                val currentTrackPx = (baseTrackPx * zoom).coerceAtLeast(120f)
                                val deltaMs = (-pan.x / currentTrackPx * length).roundToLong()
                                val raw = (position() + deltaMs).coerceIn(0L, length)
                                val snapped = if (tools.snapEnabled) {
                                    val pts = TimelineSnap.snapPoints(latestEdit).filter { it.kind != SnapTargetKind.Playhead }
                                    TimelineSnap.snap(raw, pts, TimelineSnap.thresholdMsForZoom(currentTrackPx, length, 10f))
                                } else SnapResult(raw, null)
                                val hitSnap = snapped.snappedTo
                                if (hitSnap != null && activeSnap?.timeMs != hitSnap.timeMs) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                activeSnap = hitSnap
                                drag(snapped.timeMs)
                            }
                        }
                    }
                    // Tap empty background deselects active clip/layer back to project tools
                    .pointerInput(length) {
                        detectTapGestures { offset ->
                            val currentTrackPx = (baseTrackPx * zoom).coerceAtLeast(120f)
                            val dxFromCenter = offset.x - viewportPx / 2f
                            val deltaMs = (dxFromCenter / currentTrackPx * length).roundToLong()
                            val target = (position() + deltaMs).coerceIn(0L, length)
                            go(target)
                            tools.selectClip(null)
                        }
                    }
            ) {
                Column(
                    Modifier.wrapContentWidth(Alignment.Start, unbounded = true)
                        .offset { IntOffset(slideOffsetPx, 0) }
                        .padding(start = halfViewportDp, end = halfViewportDp)
                ) {
                    RulerWithBeats(length, trackWidthDp, rulerHeight, edit.beatMarkersMs)

                    // Multi-track layers (Text, Stickers, Effects, Image/Overlay, Audio)
                    visibleLayers.forEach { layer ->
                        LayerLaneBar(
                            layer = layer,
                            edit = edit,
                            timelineLength = length,
                            totalWidth = trackWidthDp,
                            height = layerLane,
                            selected = tools.selectedLayerId == layer.id,
                            snapEnabled = tools.snapEnabled,
                            snapThresholdMs = thresholdMs,
                            position = position,
                            onSnapChange = { pt ->
                                if (pt != null && activeSnap?.timeMs != pt.timeMs) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                activeSnap = pt
                            },
                            tools = tools
                        )
                        Spacer(Modifier.height(LaneGap))
                    }

                    // Primary Text lane
                    if (edit.title.isNotBlank()) {
                        Row(
                            Modifier.width(trackWidthDp).height(titleLane)
                                .clip(shape)
                                .background(TrackTextBg)
                                .border(1.dp, TrackText, shape)
                                .clickable(enabled = tools.editable) { tools.add(Glyph.Text) }
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Mark(Glyph.Text, 13, TrackText)
                            Text(
                                "${edit.title} · ${edit.titleAnimation.name}",
                                Modifier.padding(start = 6.dp),
                                color = TrackText,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        AddLaneStrip(Glyph.Text, "+ Add text", titleLane, trackWidthDp, TrackText, tools)
                    }
                    Spacer(Modifier.height(LaneGap))

                    // Main Video Track (V1) with Filmstrip, Transitions, Keyframe Diamonds, Trim Handles & trailing '+' button
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        VideoTrack(
                            edit = edit,
                            position = position,
                            frames = frames,
                            shape = shape,
                            width = trackWidthDp,
                            timelineLength = length,
                            height = videoLane,
                            snapThresholdMs = thresholdMs,
                            onSnapChange = { pt ->
                                if (pt != null && activeSnap?.timeMs != pt.timeMs) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                activeSnap = pt
                            },
                            tools = tools
                        )
                        if (tools.editable && edit.clips.size < MAX_CLIPS) {
                            Spacer(Modifier.width(8.dp))
                            Box(
                                Modifier.size(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Ink)
                                    .clickable(role = Role.Button, onClick = tools.appendClip)
                                    .semantics { contentDescription = "Append video clip" },
                                contentAlignment = Alignment.Center
                            ) {
                                Mark(Glyph.Plus, 18, Background)
                            }
                        }
                    }
                    Spacer(Modifier.height(LaneGap))

                    // Audio / Music Track (A1) with Real Waveform, Visual Fade Ramps & Beat Marker Diamonds
                    if (edit.audio == null) {
                        AddLaneStrip(Glyph.Audio, "+ Add audio", audioLane, trackWidthDp, TrackAudio, tools)
                    } else {
                        AudioWaveformBar(
                            edit = edit,
                            wave = wave,
                            length = length,
                            width = trackWidthDp,
                            height = audioLane,
                            shape = shape,
                            onTap = { if (tools.editable) tools.add(Glyph.Audio) }
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                }

                // Active snap indicator + FIXED CENTER PLAYHEAD
                val snapPoint = activeSnap
                val audioMint = TrackAudio
                val accent = Accent
                val playheadInk = Ink
                Canvas(Modifier.matchParentSize()) {
                    val centerX = size.width / 2f
                    if (snapPoint != null && tools.snapEnabled) {
                        val deltaPx = ((snapPoint.timeMs - position()).toFloat() / length) * trackWidthPx
                        val sx = (centerX + deltaPx).coerceIn(0f, size.width)
                        drawLine(audioMint, Offset(sx, 0f), Offset(sx, size.height), 1.5.dp.toPx())
                    }
                    // Fixed center playhead line + coral crown pointer
                    drawLine(playheadInk, Offset(centerX, 0f), Offset(centerX, size.height), 2.dp.toPx())
                    val r = 6.dp.toPx()
                    drawPath(
                        Path().apply {
                            moveTo(centerX - r, 0f)
                            lineTo(centerX + r, 0f)
                            lineTo(centerX, r * 1.45f)
                            close()
                        },
                        accent
                    )
                }

                if (snapPoint != null && tools.snapEnabled) {
                    Text(
                        "Snap · ${snapPoint.label}",
                        Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = 6.dp)
                            .background(SurfaceColor.copy(alpha = 0.94f), RoundedCornerShape(6.dp))
                            .border(1.dp, TrackAudio.copy(alpha = 0.65f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        color = TrackAudio,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun AudioWaveformBar(
    edit: Edit,
    wave: Wave?,
    length: Long,
    width: Dp,
    height: Dp,
    shape: RoundedCornerShape,
    onTap: () -> Unit
) {
    val audioColor = TrackAudio
    val audioBg = TrackAudioBg
    val beatColor = TrackKeyframe
    val fadeInFrac = (edit.effectiveFadeInMs.toFloat() / length).coerceIn(0f, 0.45f)
    val fadeOutFrac = (edit.effectiveFadeOutMs.toFloat() / length).coerceIn(0f, 0.45f)

    Box(
        Modifier.width(width).height(height)
            .clip(shape)
            .background(audioBg)
            .border(1.dp, audioColor.copy(alpha = 0.7f), shape)
            .clickable(onClick = onTap),
        contentAlignment = Alignment.CenterStart
    ) {
        if (wave == null) {
            Text(
                "Audio track",
                Modifier.padding(horizontal = 10.dp),
                fontSize = 11.5.sp,
                color = audioColor,
                fontWeight = FontWeight.SemiBold
            )
        } else {
            Canvas(Modifier.fillMaxSize().padding(horizontal = 2.dp)) {
                val count = (size.width / 3.dp.toPx()).toInt().coerceAtLeast(1)
                repeat(count) { i ->
                    val ms = length * i / count
                    val bin = ((ms % wave.length) * wave.peaks.size / wave.length).toInt().coerceIn(wave.peaks.indices)
                    val h = (wave.peaks[bin] * size.height * 0.42f).coerceAtLeast(1.5f)
                    val x = size.width * i / count
                    drawLine(audioColor.copy(alpha = 0.9f), Offset(x, center.y - h), Offset(x, center.y + h), 1.6.dp.toPx())
                }
                // Visual fade-in ramp
                if (fadeInFrac > 0.005f) {
                    val fx = size.width * fadeInFrac
                    drawPath(
                        Path().apply {
                            moveTo(0f, 0f); lineTo(fx, 0f); lineTo(0f, size.height); close()
                        },
                        Color.Black.copy(alpha = 0.35f)
                    )
                    drawLine(audioColor, Offset(0f, size.height), Offset(fx, 0f), 1.5.dp.toPx())
                }
                // Visual fade-out ramp
                if (fadeOutFrac > 0.005f) {
                    val fx = size.width * (1f - fadeOutFrac)
                    drawPath(
                        Path().apply {
                            moveTo(fx, 0f); lineTo(size.width, 0f); lineTo(size.width, size.height); close()
                        },
                        Color.Black.copy(alpha = 0.35f)
                    )
                    drawLine(audioColor, Offset(fx, 0f), Offset(size.width, size.height), 1.5.dp.toPx())
                }
                // Beat marker diamonds
                val r = 4.dp.toPx()
                edit.beatMarkersMs.forEach { beatMs ->
                    if (beatMs in 0L..length) {
                        val bx = (beatMs.toFloat() / length) * size.width
                        val d = Path().apply {
                            moveTo(bx, 2.dp.toPx())
                            lineTo(bx + r, 2.dp.toPx() + r)
                            lineTo(bx, 2.dp.toPx() + r * 2f)
                            lineTo(bx - r, 2.dp.toPx() + r)
                            close()
                        }
                        drawPath(d, beatColor)
                    }
                }
            }
        }
        Row(
            Modifier.align(Alignment.TopEnd).padding(top = 3.dp, end = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (edit.effectiveFadeInMs > 0 || edit.effectiveFadeOutMs > 0) {
                Text(
                    "Fade",
                    Modifier.background(SurfaceColor.copy(alpha = 0.85f), RoundedCornerShape(5.dp))
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                    color = audioColor,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            if (edit.duckMusic) {
                Text(
                    "Duck",
                    Modifier.background(SurfaceColor.copy(alpha = 0.85f), RoundedCornerShape(5.dp))
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                    color = Accent,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun layerBadgeMeta(kind: LayerKind): Pair<String, Color> = when (kind) {
    LayerKind.Text -> "T" to TrackText
    LayerKind.Sticker -> "ST" to TrackSticker
    LayerKind.Effect -> "FX" to TrackFx
    LayerKind.Audio -> "A" to TrackAudio
    LayerKind.Shape, LayerKind.Image, LayerKind.Video -> "OV" to TrackSticker
}

@Composable
private fun layerColors(kind: LayerKind): Pair<Color, Color> = when (kind) {
    LayerKind.Text -> TrackTextBg to TrackText
    LayerKind.Sticker -> TrackStickerBg to TrackSticker
    LayerKind.Effect -> TrackFxBg to TrackFx
    LayerKind.Audio -> TrackAudioBg to TrackAudio
    LayerKind.Shape, LayerKind.Image, LayerKind.Video -> AccentSoft to Accent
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
    var trimStartDeltaMs by remember(layer) { mutableLongStateOf(0L) }
    var trimEndDeltaMs by remember(layer) { mutableLongStateOf(0L) }

    val displayStart = (layer.startMs + dragOffsetMs + trimStartDeltaMs).coerceAtLeast(0L)
    val displayEnd = (layer.endMs + dragOffsetMs + trimEndDeltaMs).coerceAtLeast(displayStart + MIN_TRIM_MS)
    val startPx = displayStart.toFloat() / timelineLength * widthPx
    val barWidthPx = ((displayEnd - displayStart).toFloat() / timelineLength * widthPx)
        .coerceAtLeast(with(density) { 48.dp.toPx() })
    val barWidthDp = with(density) { barWidthPx.toDp() }
    val (barBg, barAccent) = layerColors(layer.kind)

    Box(Modifier.width(totalWidth).height(height)) {
        Box(
            Modifier.offset { IntOffset(startPx.roundToInt(), 0) }
                .width(barWidthDp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(8.dp))
                .background(barBg)
                .border(
                    width = if (selected) 1.8.dp else 1.dp,
                    color = if (selected) barAccent else barAccent.copy(alpha = 0.55f),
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
        ) {
            Row(
                Modifier.fillMaxSize().padding(horizontal = if (selected) 12.dp else 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    layer.name,
                    color = barAccent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (layer.keyframes.isNotEmpty()) {
                    Mark(Glyph.Keyframe, 10, TrackKeyframe)
                }
            }

            // Left & right trim handles when layer is selected
            if (selected && tools.editable) {
                Box(
                    Modifier.align(Alignment.CenterStart).width(14.dp).fillMaxHeight()
                        .background(barAccent, RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp))
                        .pointerInput(layer, timelineLength, totalWidth) {
                            var raw = 0f
                            detectHorizontalDragGestures(
                                onDragStart = { raw = 0f; trimStartDeltaMs = 0L },
                                onDragCancel = { trimStartDeltaMs = 0L },
                                onDragEnd = {
                                    val ns = (layer.startMs + trimStartDeltaMs).coerceIn(0L, layer.endMs - MIN_TRIM_MS)
                                    trimStartDeltaMs = 0L
                                    if (ns != layer.startMs) tools.trimLayer(layer.id, ns, layer.endMs)
                                }
                            ) { change, dx ->
                                change.consume()
                                raw += dx
                                val ns = (layer.startMs + (raw * msPerPx).roundToLong()).coerceIn(0L, layer.endMs - MIN_TRIM_MS)
                                trimStartDeltaMs = ns - layer.startMs
                            }
                        }
                )
                Box(
                    Modifier.align(Alignment.CenterEnd).width(14.dp).fillMaxHeight()
                        .background(barAccent, RoundedCornerShape(topEnd = 8.dp, bottomEnd = 8.dp))
                        .pointerInput(layer, timelineLength, totalWidth) {
                            var raw = 0f
                            detectHorizontalDragGestures(
                                onDragStart = { raw = 0f; trimEndDeltaMs = 0L },
                                onDragCancel = { trimEndDeltaMs = 0L },
                                onDragEnd = {
                                    val ne = (layer.endMs + trimEndDeltaMs).coerceAtLeast(layer.startMs + MIN_TRIM_MS)
                                    trimEndDeltaMs = 0L
                                    if (ne != layer.endMs) tools.trimLayer(layer.id, layer.startMs, ne)
                                }
                            ) { change, dx ->
                                change.consume()
                                raw += dx
                                val ne = (layer.endMs + (raw * msPerPx).roundToLong()).coerceAtLeast(layer.startMs + MIN_TRIM_MS)
                                trimEndDeltaMs = ne - layer.endMs
                            }
                        }
                )
            }
        }
    }
}

@Composable
private fun RulerWithBeats(length: Long, width: Dp, height: Dp, beats: List<Long>) {
    val density = LocalDensity.current
    val ticks = (width.value / (82 * density.fontScale)).toInt().coerceAtLeast(1)
    val step = listOf(1, 2, 5, 10, 15, 30, 60, 120, 300, 600, 1200, 3600).firstOrNull {
        it * 1000L * (ticks + 1) >= length
    }?.times(1000L) ?: (length / ticks)
    Box(Modifier.width(width).height(height)) {
        val muted = Muted
        val beatTint = TrackKeyframe
        Canvas(Modifier.fillMaxSize()) {
            repeat((length / (step / 4).coerceAtLeast(1L)).toInt() + 1) { i ->
                val x = i * step.toFloat() / 4 / length * size.width
                val h = if (i % 4 == 0) 9.dp.toPx() else 5.dp.toPx()
                drawLine(muted.copy(alpha = 0.5f), Offset(x, size.height - h), Offset(x, size.height), 1.dp.toPx())
            }
            // Small amber beat pips along ruler edge
            beats.forEach { b ->
                if (b in 0L..length) {
                    val bx = (b.toFloat() / length) * size.width
                    drawCircle(beatTint, 2.5.dp.toPx(), Offset(bx, size.height - 3.dp.toPx()))
                }
            }
        }
        for (n in 0..(length / step.coerceAtLeast(1L)).toInt()) {
            val x = width * (n * step.toFloat() / length)
            if (x < width - (28 * density.fontScale).dp) {
                Text(clockTime(n * step), Modifier.offset(x + 2.dp, 2.dp), fontSize = 10.sp, color = Muted)
            }
        }
    }
}

@Composable
private fun AddLaneStrip(icon: Glyph, label: String, height: Dp, width: Dp, tint: Color, tools: TimelineTools) {
    Row(
        Modifier.width(width).height(height).clip(RoundedCornerShape(8.dp))
            .background(SurfaceColor)
            .border(1.dp, Outline.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
            .clickable(enabled = tools.editable, role = Role.Button) { tools.add(icon) }
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun EmptyLaneTag(tag: String, height: Dp, icon: Glyph, tools: TimelineTools) {
    Box(
        Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(7.dp))
            .background(SurfaceColor)
            .border(1.dp, Outline.copy(alpha = 0.65f), RoundedCornerShape(7.dp))
            .clickable(enabled = tools.editable) { tools.add(icon) },
        contentAlignment = Alignment.Center
    ) {
        Text(tag, color = Muted.copy(alpha = 0.7f), fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun LaneTag(tag: String, label: String, height: Dp, tint: Color, icon: Glyph, tools: TimelineTools) {
    val off = icon in tools.hidden
    Box(
        Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(7.dp))
            .background(if (off) SurfaceColor else Raised)
            .border(1.dp, Outline, RoundedCornerShape(7.dp))
            .clickable(role = Role.Switch) { tools.toggle(icon) }
            .semantics {
                contentDescription = "$label in preview"
                stateDescription = if (off) "Hidden" else "Shown"
            },
        contentAlignment = Alignment.Center
    ) {
        if (off) Mark(Glyph.Hidden, 14, Muted)
        else Text(tag, color = tint, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
    }
}

/**
 * Real thumbnail filmstrip with tap-to-select clip highlight (Coral), Amber keyframe diamonds,
 * transition chips at every cut, speed/curve badges, and magnetic-snap trim handles.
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
    val activeClipIndex by remember(edit, position, tools.selectedClipIndex) {
        derivedStateOf { (tools.selectedClipIndex ?: edit.clipAt(position())).coerceIn(0, edit.clips.lastIndex) }
    }
    val clip = edit.clips[activeClipIndex]
    val clipLimit = clip.effectiveSourceDuration(edit)
    var moving by remember(edit) { mutableStateOf<Pair<Int, Long>?>(null) }
    val widthPx = with(density) { width.toPx() }.coerceAtLeast(1f)
    val msPerPx = timelineLength.toFloat() / widthPx
    val trackFraction = (edit.length.toFloat() / timelineLength).coerceIn(0.05f, 1f)

    fun target(side: Int, deltaSourceMs: Long): Long {
        val raw = if (side == 0) clip.start + deltaSourceMs else clip.end + deltaSourceMs
        if (tools.snapEnabled) {
            val clipStartTimeline = edit.clipStart(activeClipIndex)
            val snapPts = TimelineSnap.snapPoints(edit, playheadMs = position())
            val candidateTimeline = clipStartTimeline + ((raw - clip.start) / clip.speed.toDouble()).roundToLong()
            val snapped = TimelineSnap.snap(candidateTimeline, snapPts, snapThresholdMs)
            onSnapChange(snapped.snappedTo)
            val adjustedSource = if (snapped.snappedTo != null) {
                val deltaTimeline = snapped.timeMs - candidateTimeline
                raw + (deltaTimeline * clip.speed.toDouble()).roundToLong()
            } else raw
            val trimmed = TimelineSnap.preciseTrimRange(
                clip = clip,
                minLengthMs = MIN_TRIM_MS,
                maxDurationMs = clipLimit,
                requestedStart = if (side == 0) adjustedSource else clip.start,
                requestedEnd = if (side == 1) adjustedSource else clip.end
            )
            return if (side == 0) trimmed.start else trimmed.end
        } else {
            onSnapChange(null)
            return if (side == 0) raw.coerceIn(0, clip.end - MIN_TRIM_MS)
            else raw.coerceIn(clip.start + MIN_TRIM_MS, clipLimit)
        }
    }

    val from = edit.clipStart(activeClipIndex).toFloat() / timelineLength * widthPx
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

    Box(
        Modifier.width(width).height(height)
            .pointerInput(edit, widthPx, timelineLength) {
                detectTapGestures { offset ->
                    val clickedMs = ((offset.x / widthPx) * timelineLength).roundToLong().coerceIn(0L, edit.length)
                    val idx = edit.clipAt(clickedMs)
                    tools.selectClip(if (tools.selectedClipIndex == idx) null else idx)
                }
            }
    ) {
        Row(
            Modifier.fillMaxWidth(trackFraction).fillMaxHeight()
                .clip(shape)
                .background(SurfaceColor)
        ) {
            if (frames.isEmpty()) {
                Box(Modifier.fillMaxSize().background(Raised), contentAlignment = Alignment.CenterStart) {
                    Text("Video clip", Modifier.padding(horizontal = 10.dp), fontSize = 11.5.sp, color = Muted)
                }
            } else {
                frames.forEach {
                    Image(it.asImageBitmap(), null, Modifier.weight(1f).fillMaxHeight(), contentScale = ContentScale.Crop)
                }
            }
        }
        val bg = Background
        val accent = Accent
        val kfColor = TrackKeyframe
        val isClipExplicitlySelected = tools.selectedClipIndex != null
        Canvas(Modifier.matchParentSize().semantics { contentDescription = "${edit.clips.size} clips" }) {
            edit.cuts.forEach { cut ->
                val x = cut.toFloat() / timelineLength * size.width
                drawLine(bg, Offset(x, 0f), Offset(x, size.height), 4.dp.toPx())
            }
            if (pending != null) {
                drawRect(Color.Black.copy(.55f), Offset(from, 0f), Size(to - from, size.height))
            }
            drawRect(
                if (isClipExplicitlySelected) accent else accent.copy(alpha = 0.72f),
                Offset(newFrom, 1.dp.toPx()),
                Size((newTo - newFrom).coerceAtLeast(4f), size.height - 2.dp.toPx()),
                style = Stroke(if (isClipExplicitlySelected) 2.5.dp.toPx() else 1.5.dp.toPx())
            )
            // Amber keyframe diamonds along the bottom edge of the clip
            val diamondR = 4.5.dp.toPx()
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
                drawPath(diamond, kfColor)
                drawPath(diamond, Color.Black, style = Stroke(1.dp.toPx()))
            }
        }

        // Clip speed / curve badges
        edit.clips.forEachIndexed { idx, part ->
            val label = when {
                part.speedCurve.isActive -> "Curve · ${part.speedCurve.preset.label}"
                part.speed != 1f -> "${part.speed.toString().removeSuffix(".0")}×"
                else -> null
            }
            if (label != null) {
                val cx = edit.clipStart(idx).toFloat() / timelineLength * widthPx
                Text(
                    label,
                    Modifier.offset { IntOffset((cx + 12.dp.toPx()).roundToInt(), 4.dp.roundToPx()) }
                        .background(Color(0xD0090A0E), RoundedCornerShape(6.dp))
                        .border(1.dp, Accent.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                    color = Accent,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // Transition chips at every cut between clips
        edit.cuts.forEachIndexed { cutIdx, cutMs ->
            val targetClipIndex = cutIdx + 1
            val tr = edit.clips.getOrNull(targetClipIndex)?.transitionIn
            val hasTransition = tr != null && tr.type != TransitionType.None && tr.durationMs > 0L
            val cutX = cutMs.toFloat() / timelineLength * widthPx
            Box(
                Modifier.offset { IntOffset((cutX - 13.dp.toPx()).roundToInt(), ((height - 26.dp) / 2).roundToPx()) }
                    .size(26.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(if (hasTransition) Accent else SurfaceColor.copy(alpha = 0.94f))
                    .border(1.dp, if (hasTransition) OnAccent else Outline, RoundedCornerShape(7.dp))
                    .clickable(enabled = tools.editable) { tools.selectTransition(targetClipIndex) }
                    .semantics {
                        contentDescription = if (hasTransition) "Transition ${tr.type.name}" else "Add transition"
                    },
                contentAlignment = Alignment.Center
            ) {
                Mark(Glyph.Transition, 13, if (hasTransition) OnAccent else Ink)
            }
        }

        // Draggable left & right trim handles on the active clip
        if (tools.editable) {
            listOf(0, 1).forEach { side ->
                val edge = if (side == 0) newFrom else newTo
                val label = if (side == 0) "start" else "end"
                val name = if (edit.clips.size > 1) "clip ${activeClipIndex + 1}" else "video"
                Box(
                    Modifier.offset { IntOffset((edge - 14.dp.toPx() + if (side == 0) 5.dp.toPx() else -5.dp.toPx()).roundToInt(), 0) }
                        .width(28.dp).fillMaxHeight()
                        .pointerInput(edit, activeClipIndex, side, width, tools.snapEnabled) {
                            var delta = 0f
                            detectHorizontalDragGestures(
                                onDragStart = { delta = 0f; moving = side to 0L },
                                onDragCancel = { moving = null; onSnapChange(null) },
                                onDragEnd = {
                                    val value = target(side, (delta * msPerPx * clip.speed).toLong())
                                    moving = null
                                    onSnapChange(null)
                                    if (side == 0 && value != clip.start) tools.trim(activeClipIndex, value, clip.end)
                                    if (side == 1 && value != clip.end) tools.trim(activeClipIndex, clip.start, value)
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
                                    if (side == 0) tools.trim(activeClipIndex, v, clip.end) else tools.trim(activeClipIndex, clip.start, v)
                                    true
                                },
                                CustomAccessibilityAction("One second later") {
                                    val v = target(side, 1000)
                                    if (side == 0) tools.trim(activeClipIndex, v, clip.end) else tools.trim(activeClipIndex, clip.start, v)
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
                    .background(Color.Black.copy(.82f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                color = Accent,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
