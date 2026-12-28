package dev.nexcut.studio.editor

import android.graphics.Bitmap
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.nexcut.studio.BuildConfig
import dev.nexcut.studio.Canvas as ExportCanvas
import dev.nexcut.studio.clockTime
import dev.nexcut.studio.ui.theme.*

/** A saved local project as the Home screen lists it. */
internal data class ProjectCard(
    val id: String,
    val name: String,
    val saved: String,
    val length: Long?,
    val clips: Int,
    val revisions: Int,
    val current: Boolean = false,
    val aspectLabel: String = "16:9",
    val layerCount: Int = 0,
    val hasKeyframes: Boolean = false,
    val hasBeats: Boolean = false
)

internal data class HomeActions(
    val create: () -> Unit,
    val open: (String) -> Unit,
    val resume: () -> Unit,
    val revisions: (String) -> Unit,
    val duplicate: (String) -> Unit,
    val delete: (String) -> Unit,
    val settings: () -> Unit,
    val relink: (String) -> Unit = {},
    val createWithCanvas: (ExportCanvas) -> Unit = { create() }
)

/**
 * Obsidian Signal Home Screen:
 * Quick-start aspect ratio selector (9:16, 16:9, 1:1, 4:5), large real-thumbnail project cards,
 * crash recovery, and source relinking. Free, offline, zero watermarks, zero ads.
 */
@Composable
internal fun HomeScreen(
    projects: List<ProjectCard>?,
    covers: Map<String, Bitmap>,
    enabled: Boolean,
    notice: String?,
    actions: HomeActions,
    banner: (@Composable () -> Unit)? = null,
    recovery: RecoveryOffer? = null,
    missingSource: MissingSourceOffer? = null,
) {
    val bridge = LocalStudioBridge.current
    val activeRecovery = recovery ?: bridge.recoveryOffer
    val activeMissing = missingSource ?: bridge.missingSourceOffer
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var showAll by rememberSaveable { mutableStateOf(false) }

    val filtered = remember(projects, query) {
        if (projects == null) null
        else if (query.isBlank()) projects
        else projects.filter { it.name.contains(query.trim(), ignoreCase = true) }
    }
    val visibleProjects = remember(filtered, showAll) {
        if (filtered == null || showAll || query.isNotBlank()) filtered else filtered.take(8)
    }
    val currentProject = remember(projects) { projects?.firstOrNull { it.current } }

    BoxWithConstraints(
        Modifier.fillMaxSize().background(Background).safeDrawingPadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        val columns = if (maxWidth >= 760.dp) 2 else 1
        LazyColumn(
            Modifier.widthIn(max = if (columns == 2) 1120.dp else 640.dp).fillMaxSize(),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            // Top bar with Cutvia brand mark, theme switch, search, settings, and crisp + New pill
            item {
                Row(
                    Modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp, top = 12.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BrandMark(26)
                    Spacer(Modifier.width(9.dp))
                    Text(
                        "Cutvia",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.5).sp
                    )
                    Spacer(Modifier.weight(1f))
                    ActionIcon(Glyph.Search, if (searching) "Close search" else "Search projects", enabled, width = 38) {
                        searching = !searching
                        if (!searching) query = ""
                    }
                    bridge.toggleTheme?.let { toggle ->
                        ActionIcon(
                            Glyph.Theme,
                            if (bridge.isDarkTheme) "Switch to Light theme" else "Switch to Dark theme",
                            true,
                            width = 38,
                            action = toggle
                        )
                    }
                    ActionIcon(Glyph.More, "Settings and account", width = 38, action = actions.settings)
                    Spacer(Modifier.width(4.dp))
                    Button(
                        onClick = actions.create,
                        enabled = enabled,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = OnAccent),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Mark(Glyph.Plus, 14, OnAccent)
                        Spacer(Modifier.width(5.dp))
                        Text("New", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }

            if (searching) {
                item {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        placeholder = { Text("Search local projects") },
                        trailingIcon = {
                            if (query.isNotEmpty()) {
                                ActionIcon(Glyph.Close, "Clear search") { query = "" }
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }
            }

            if (banner != null) item { banner() }
            if (activeRecovery != null) item { RecoveryCard(activeRecovery, enabled) }
            if (activeMissing != null) item { MissingSourceCard(activeMissing, enabled) }

            // Quick Start by Aspect Ratio strip
            item {
                Row(
                    Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Quick Start",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f).semantics { heading() }
                    )
                    Text("Local · Free", color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
                val ratios = listOf(
                    Triple(ExportCanvas.Tall, "Vertical", 16.dp to 26.dp),
                    Triple(ExportCanvas.Wide, "Widescreen", 28.dp to 16.dp),
                    Triple(ExportCanvas.Square, "Square", 21.dp to 21.dp),
                    Triple(ExportCanvas.Portrait, "Portrait", 18.dp to 23.dp)
                )
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ratios.forEachIndexed { idx, (canvas, sub, boxSize) ->
                        val shape = RoundedCornerShape(14.dp)
                        val featured = idx == 0
                        Column(
                            Modifier.weight(1f)
                                .clip(shape)
                                .background(if (featured) AccentSoft else SurfaceColor)
                                .border(
                                    1.dp,
                                    if (featured) Accent.copy(alpha = 0.65f) else Outline,
                                    shape
                                )
                                .clickable(enabled = enabled, role = Role.Button) {
                                    actions.createWithCanvas(canvas)
                                }
                                .semantics { contentDescription = "New ${canvas.label} $sub project" }
                                .padding(vertical = 12.dp, horizontal = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(Modifier.height(28.dp), contentAlignment = Alignment.Center) {
                                Box(
                                    Modifier.size(boxSize.first, boxSize.second)
                                        .border(
                                            1.8.dp,
                                            if (featured) Accent else Ink.copy(alpha = 0.8f),
                                            RoundedCornerShape(4.dp)
                                        )
                                )
                            }
                            Text(
                                canvas.label,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = if (featured) Accent else Ink
                            )
                            Text(
                                sub,
                                fontSize = 11.sp,
                                color = Muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (currentProject != null) {
                    Row(
                        Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(SurfaceColor)
                            .border(1.dp, Accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                            .clickable(enabled = enabled, onClick = actions.resume)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(Accent))
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "Continue \"${currentProject.name}\"",
                            Modifier.weight(1f),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text("Resume →", color = Accent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }

            if (notice != null) item {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(SurfaceColor)
                        .border(1.dp, Outline, RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(notice, color = Mint, fontSize = 13.sp)
                }
            }

            // Projects header
            item {
                Row(
                    Modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp, top = 18.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Projects",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.semantics { heading() }
                    )
                    if (filtered != null) {
                        Text(
                            "  ${filtered.size}",
                            color = Muted,
                            fontSize = 14.sp,
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                    if (filtered != null && filtered.size > 8 && query.isBlank()) {
                        TextButton(onClick = { showAll = !showAll }) {
                            Text(if (showAll) "Show less" else "See all", color = Accent, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            when {
                visibleProjects == null -> item {
                    LinearProgressIndicator(
                        Modifier.padding(horizontal = 20.dp, vertical = 14.dp).fillMaxWidth(),
                        color = Accent
                    )
                }
                visibleProjects.isEmpty() -> item {
                    Column(
                        Modifier.padding(horizontal = 16.dp).fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(SurfaceColor)
                            .border(1.dp, Outline, RoundedCornerShape(18.dp))
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            Modifier.size(54.dp).clip(RoundedCornerShape(16.dp)).background(AccentSoft),
                            contentAlignment = Alignment.Center
                        ) {
                            Mark(Glyph.Video, 28, Accent)
                        }
                        Text(
                            if (query.isBlank()) "Start your first edit" else "No matching projects",
                            Modifier.padding(top = 12.dp),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            if (query.isBlank()) "Pick an aspect ratio above or tap New to edit videos locally on this device."
                            else "Try a different project title.",
                            Modifier.padding(top = 4.dp),
                            color = Muted,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                columns == 1 -> items(visibleProjects.size, key = { visibleProjects[it].id }) { i ->
                    val card = visibleProjects[i]
                    LargeProjectCard(card, covers[card.id], enabled, actions)
                }
                else -> {
                    val rows = visibleProjects.chunked(columns)
                    items(rows.size, key = { rows[it].first().id }) { i ->
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            rows[i].forEach { card ->
                                Box(Modifier.weight(1f)) {
                                    LargeProjectCard(card, covers[card.id], enabled, actions)
                                }
                            }
                            repeat(columns - rows[i].size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }

            item {
                Text(
                    "Offline · No watermark · No ads · Cutvia Mobile ${BuildConfig.VERSION_NAME}",
                    Modifier.fillMaxWidth().padding(top = 20.dp, start = 16.dp, end = 16.dp),
                    color = Muted,
                    fontSize = 11.5.sp,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun LargeProjectCard(card: ProjectCard, cover: Bitmap?, enabled: Boolean, actions: HomeActions) {
    var menu by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)
    val broken = card.length == null
    Column(
        Modifier.padding(horizontal = 16.dp, vertical = 7.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(SurfaceColor)
            .border(
                width = if (card.current) 1.5.dp else 1.dp,
                color = if (card.current) Accent else if (broken) Danger.copy(alpha = 0.55f) else Outline,
                shape = shape
            )
            .clickable(enabled = enabled && !broken) {
                if (card.current) actions.resume() else actions.open(card.id)
            }
    ) {
        // Large real 16:9 thumbnail cover
        Box(
            Modifier.fillMaxWidth().height(168.dp).background(Raised),
            contentAlignment = Alignment.Center
        ) {
            if (cover != null) {
                Image(
                    cover.asImageBitmap(),
                    contentDescription = card.name,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.14f),
                            0.55f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.72f)
                        )
                    )
                )
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Mark(if (broken) Glyph.Warning else Glyph.Video, 30, if (broken) Danger else Muted)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (broken) "Source video unavailable" else "Generating thumbnail…",
                        color = if (broken) Danger else Muted,
                        fontSize = 12.sp
                    )
                }
            }

            // Top overlay chips: aspect ratio & duration
            Row(
                Modifier.align(Alignment.TopStart).fillMaxWidth().padding(10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.clip(RoundedCornerShape(7.dp))
                        .background(if (card.current) Accent else Color(0xBF090A0E))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        if (card.current) "${card.aspectLabel} · Active" else card.aspectLabel,
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                if (card.length != null) {
                    Box(
                        Modifier.clip(RoundedCornerShape(7.dp))
                            .background(Color(0xBF090A0E))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            clockTime(card.length),
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Bottom overlay metadata pills (clips, layers, keyframes, beats)
            Row(
                Modifier.align(Alignment.BottomStart).padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (card.clips > 1) OverlayMetaChip("${card.clips} clips")
                if (card.layerCount > 0) OverlayMetaChip("${card.layerCount} layers")
                if (card.hasKeyframes) OverlayMetaChip("Keyframed", TrackKeyframe)
                if (card.hasBeats) OverlayMetaChip("Beat synced", TrackAudio)
            }
        }

        // Card footer
        Row(
            Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    card.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val subtitle = buildList {
                    add(if (card.current) "Open now · ${card.saved}" else card.saved)
                    if (card.revisions > 1) add("${card.revisions} versions")
                    if (broken) add("Relink needed")
                }.joinToString(" · ")
                Text(
                    subtitle,
                    color = if (broken) Danger else Muted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (broken) {
                TextButton(onClick = { actions.relink(card.id) }, enabled = enabled) {
                    Text("Relink", color = Accent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }
            Box {
                ActionIcon(Glyph.More, "More for ${card.name}", enabled, width = 38) { menu = true }
                DropdownMenu(menu, { menu = false }, containerColor = Raised) {
                    if (!broken) {
                        DropdownMenuItem(
                            text = { Text(if (card.current) "Continue editing" else "Open") },
                            onClick = {
                                menu = false
                                if (card.current) actions.resume() else actions.open(card.id)
                            }
                        )
                    }
                    if (card.revisions > 1 || broken) {
                        DropdownMenuItem(
                            text = { Text(if (broken) "Recover earlier version" else "Earlier versions") },
                            onClick = { menu = false; actions.revisions(card.id) }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Relink video") },
                        onClick = { menu = false; actions.relink(card.id) }
                    )
                    if (!broken) {
                        DropdownMenuItem(
                            text = { Text("Duplicate") },
                            onClick = { menu = false; actions.duplicate(card.id) }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Delete", color = Danger) },
                        onClick = { menu = false; actions.delete(card.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun OverlayMetaChip(text: String, tint: Color = Color.White) {
    Box(
        Modifier.clip(RoundedCornerShape(6.dp))
            .background(Color(0xC2090A0E))
            .padding(horizontal = 7.dp, vertical = 2.dp)
    ) {
        Text(text, color = tint, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun RecoveryCard(offer: RecoveryOffer, enabled: Boolean) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(SurfaceColor)
            .border(1.dp, TrackKeyframe.copy(alpha = 0.6f), shape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Mark(Glyph.Star, 18, TrackKeyframe)
            Text(
                "Crash recovery available",
                Modifier.padding(start = 8.dp).weight(1f),
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
        }
        Text(
            "An unsaved snapshot of \"${offer.title}\" was found from your last session.",
            color = Muted,
            fontSize = 12.5.sp
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = offer.restore,
                enabled = enabled,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = OnAccent)
            ) {
                Text("Restore draft")
            }
            TextButton(onClick = offer.dismiss, enabled = enabled) {
                Text("Dismiss", color = Muted)
            }
        }
    }
}

@Composable
private fun MissingSourceCard(offer: MissingSourceOffer, enabled: Boolean) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(SurfaceColor)
            .border(1.dp, Danger.copy(alpha = 0.65f), shape)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Mark(Glyph.Warning, 20, Danger)
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text("Source video needs relinking", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Danger)
            Text(offer.message, color = Muted, fontSize = 12.sp)
        }
        OutlinedButton(
            onClick = offer.relink,
            enabled = enabled,
            shape = RoundedCornerShape(10.dp)
        ) {
            Text("Relink", color = Accent)
        }
    }
}
