package dev.nexcut.studio.editor

import android.graphics.Bitmap
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
)

/**
 * One UI project library: start a new edit, recover unsaved drafts, relink moved media,
 * or reopen a saved local project. Everything stays on this device.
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
        if (filtered == null || showAll || query.isNotBlank()) filtered else filtered.take(6)
    }
    val currentProject = remember(projects) { projects?.firstOrNull { it.current } }

    BoxWithConstraints(
        Modifier.fillMaxSize().background(Background).safeDrawingPadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        val columns = if (maxWidth >= 840.dp) 2 else 1
        LazyColumn(
            Modifier.widthIn(max = if (columns == 2) 1080.dp else 640.dp).fillMaxSize(),
            contentPadding = PaddingValues(bottom = 28.dp)
        ) {
            item {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 68.dp).padding(start = 20.dp, end = 10.dp, top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Cutvia", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
                    Spacer(Modifier.width(10.dp))
                    BrandMark(26)
                    Spacer(Modifier.weight(1f))
                    ActionIcon(Glyph.Search, if (searching) "Close search" else "Search drafts", enabled) {
                        searching = !searching
                        if (!searching) query = ""
                    }
                    ActionIcon(Glyph.More, "Settings and account", action = actions.settings)
                }
            }

            if (searching) {
                item {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        placeholder = { Text("Search recent drafts") },
                        trailingIcon = {
                            if (query.isNotEmpty()) {
                                ActionIcon(Glyph.Close, "Clear search") { query = "" }
                            }
                        },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }
            }

            if (banner != null) item { banner() }

            if (activeRecovery != null) {
                item {
                    RecoveryCard(activeRecovery, enabled)
                }
            }

            if (activeMissing != null) {
                item {
                    MissingSourceCard(activeMissing, enabled)
                }
            }

            item {
                val heroShape = RoundedCornerShape(24.dp)
                Column(
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        .fillMaxWidth()
                        .clip(heroShape)
                        .background(
                            Brush.verticalGradient(
                                listOf(NavyDeep.copy(alpha = 0.55f), SurfaceColor)
                            )
                        )
                        .border(1.5.dp, Accent.copy(alpha = 0.55f), heroShape)
                        .clickable(enabled = enabled, role = Role.Button, onClick = actions.create)
                        .padding(horizontal = 20.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(Accent),
                        contentAlignment = Alignment.Center
                    ) {
                        Mark(Glyph.Plus, 26, OnAccent)
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("New Project", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Start editing from your device gallery",
                        color = Muted,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = actions.create,
                            enabled = enabled,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = OnAccent),
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp)
                        ) {
                            Text("Open video", fontWeight = FontWeight.SemiBold)
                        }
                        if (currentProject != null) {
                            OutlinedButton(
                                onClick = actions.resume,
                                enabled = enabled,
                                shape = RoundedCornerShape(14.dp),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
                            ) {
                                Text("Continue edit")
                            }
                        }
                    }
                }
                Text(
                    "Pick a video from this device. It stays local and is never uploaded.",
                    Modifier.padding(horizontal = 22.dp, vertical = 2.dp),
                    color = Muted,
                    fontSize = 12.sp
                )
            }

            if (notice != null) item {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(SurfaceColor)
                        .border(1.dp, Outline, RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(notice, color = Mint, fontSize = 13.sp)
                }
            }

            item {
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Recent Drafts",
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
                    if (filtered != null && filtered.size > 6 && query.isBlank()) {
                        TextButton(onClick = { showAll = !showAll }) {
                            Text(if (showAll) "Show less" else "See all", color = Accent, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            when {
                visibleProjects == null -> item {
                    LinearProgressIndicator(Modifier.padding(horizontal = 20.dp, vertical = 12.dp).fillMaxWidth())
                }
                visibleProjects.isEmpty() -> item {
                    Column(
                        Modifier.padding(horizontal = 16.dp).fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(SurfaceColor)
                            .border(1.dp, Outline, RoundedCornerShape(18.dp))
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Mark(Glyph.Video, 36, Accent)
                        Text(
                            if (query.isBlank()) "No projects yet" else "No matching drafts",
                            Modifier.padding(top = 10.dp),
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            if (query.isBlank()) "Edits are saved here automatically on your device."
                            else "Try another project name.",
                            color = Muted,
                            fontSize = 13.sp
                        )
                    }
                }
                columns == 1 -> items(visibleProjects.size, key = { visibleProjects[it].id }) { i ->
                    val card = visibleProjects[i]
                    ProjectRow(card, covers[card.id], enabled, actions)
                }
                else -> {
                    val rows = visibleProjects.chunked(columns)
                    items(rows.size, key = { rows[it].first().id }) { i ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                            rows[i].forEach { card ->
                                Box(Modifier.weight(1f)) {
                                    ProjectRow(card, covers[card.id], enabled, actions)
                                }
                            }
                            repeat(columns - rows[i].size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }

            item {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 18.dp).fillMaxWidth().height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("Works offline", "Private", "No watermark").forEach { itemLabel ->
                        Box(
                            Modifier.weight(1f).fillMaxHeight()
                                .clip(RoundedCornerShape(14.dp))
                                .background(SurfaceColor)
                                .border(1.dp, Outline, RoundedCornerShape(14.dp))
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                itemLabel,
                                color = Muted,
                                fontSize = 12.sp,
                                lineHeight = 15.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
                Text(
                    "Cutvia Mobile ${BuildConfig.VERSION_NAME}",
                    Modifier.fillMaxWidth(),
                    color = Muted,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun RecoveryCard(offer: RecoveryOffer, enabled: Boolean) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(NavyDeep)
            .border(1.dp, Accent.copy(alpha = 0.6f), shape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Mark(Glyph.Star, 20, Accent)
            Text(
                "Crash recovery available",
                Modifier.padding(start = 8.dp).weight(1f),
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
        }
        Text(
            "An unsaved snapshot of \"${offer.title}\" was found from your last session.",
            color = Muted,
            fontSize = 13.sp
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = offer.restore,
                enabled = enabled,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = OnAccent)
            ) {
                Text("Restore draft")
            }
            TextButton(onClick = offer.dismiss, enabled = enabled) {
                Text("Dismiss")
            }
        }
    }
}

@Composable
private fun MissingSourceCard(offer: MissingSourceOffer, enabled: Boolean) {
    val shape = RoundedCornerShape(18.dp)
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
            shape = RoundedCornerShape(12.dp)
        ) {
            Text("Relink")
        }
    }
}

@Composable
private fun ProjectRow(card: ProjectCard, cover: Bitmap?, enabled: Boolean, actions: HomeActions) {
    var menu by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(18.dp)
    val broken = card.length == null
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 5.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(SurfaceColor)
            .border(
                width = if (card.current) 1.5.dp else 1.dp,
                color = if (card.current) Accent else if (broken) Danger.copy(alpha = 0.5f) else Outline,
                shape = shape
            )
            .clickable(enabled = enabled && !broken) {
                if (card.current) actions.resume() else actions.open(card.id)
            }
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(104.dp, 58.dp).clip(RoundedCornerShape(10.dp)).background(NavyDeep),
            contentAlignment = Alignment.Center
        ) {
            if (cover != null) {
                Image(cover.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } else {
                Mark(if (broken) Glyph.Warning else Glyph.Video, 22, if (broken) Danger else Accent)
            }
            if (card.length != null) {
                Text(
                    clockTime(card.length),
                    Modifier.align(Alignment.BottomEnd).padding(4.dp)
                        .background(Color.Black.copy(.72f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(card.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (card.current) "Open now · ${card.saved}" else card.saved,
                color = if (card.current) Accent else Muted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val details = buildList {
                if (broken) add("Source unavailable")
                if (card.clips > 1) add("${card.clips} clips")
                if (card.revisions > 1) add("${card.revisions} versions")
            }
            if (details.isNotEmpty()) {
                Text(
                    details.joinToString(" · "),
                    color = if (broken) Danger else Muted,
                    fontSize = 12.sp,
                    maxLines = 1
                )
            }
        }
        if (broken) {
            TextButton(
                onClick = { actions.relink(card.id) },
                enabled = enabled,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text("Relink", color = Accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Box {
            ActionIcon(Glyph.More, "More for ${card.name}", enabled) { menu = true }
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
