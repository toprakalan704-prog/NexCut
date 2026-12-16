package dev.nexcut.studio.editor

import android.graphics.Bitmap
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.nexcut.studio.BuildConfig
import dev.nexcut.studio.clockTime
import dev.nexcut.studio.ui.theme.*

/** A saved local project as the Home screen lists it. */
internal data class ProjectCard(
    val id: String, val name: String, val saved: String, val length: Long?,
    val clips: Int, val revisions: Int, val current: Boolean = false,
)

internal data class HomeActions(
    val create: () -> Unit, val open: (String) -> Unit, val resume: () -> Unit,
    val revisions: (String) -> Unit, val duplicate: (String) -> Unit, val delete: (String) -> Unit,
    val settings: () -> Unit,
)

/**
 * Project library: start a new edit, continue the open one, or reopen a saved project.
 * Everything listed lives in app storage on this device.
 */
@Composable
internal fun HomeScreen(projects: List<ProjectCard>?, covers: Map<String, Bitmap>, enabled: Boolean,
                        notice: String?, actions: HomeActions, banner: (@Composable () -> Unit)? = null) {
    BoxWithConstraints(Modifier.fillMaxSize().background(Background).safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
        // Landscape tablets show projects two to a row instead of a narrow strip.
        val columns = if (maxWidth >= 840.dp) 2 else 1
        LazyColumn(Modifier.widthIn(max = if (columns == 2) 1080.dp else 640.dp).fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 18.dp, end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    BrandMark(30)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text("NexCut", style = MaterialTheme.typography.titleLarge, fontSize = 22.sp)
                        Text("Mobile", color = Muted, fontSize = 12.sp, lineHeight = 14.sp)
                    }
                    ActionIcon(Glyph.More, "Settings and account", action = actions.settings)
                }
            }
            if (banner != null) item { banner() }
            item {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().heightIn(min = 60.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Brush.horizontalGradient(listOf(BrandPurple, Color(0xFF6A34C9))))
                    .clickable(enabled = enabled, onClick = actions.create)
                    .semantics { role = Role.Button }, horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically) {
                    Mark(Glyph.Plus, 24, Color.White)
                    Text("New project", Modifier.padding(start = 10.dp), color = Color.White,
                        fontWeight = FontWeight.Bold, fontSize = 18.sp)
                }
                Text("Pick a video from this device. It is never uploaded.", Modifier.padding(horizontal = 20.dp),
                    color = Muted, fontSize = 12.sp)
            }
            if (notice != null) item {
                Text(notice, Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = Lavender, fontSize = 13.sp)
            }
            item {
                Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("Local projects", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    if (projects != null) Text("  ${projects.size}", color = Muted, fontSize = 14.sp)
                }
            }
            when {
                projects == null -> item { LinearProgressIndicator(Modifier.padding(20.dp).fillMaxWidth()) }
                projects.isEmpty() -> item {
                    Column(Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .background(SurfaceColor).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Mark(Glyph.Video, 36, Lavender)
                        Text("No projects yet", Modifier.padding(top = 10.dp), fontWeight = FontWeight.Medium)
                        Text("Edits are saved here automatically as you work.", color = Muted, fontSize = 13.sp)
                    }
                }
                columns == 1 -> items(projects.size, key = { projects[it].id }) { i ->
                    val card = projects[i]
                    ProjectRow(card, covers[card.id], enabled, actions)
                }
                else -> {
                    val rows = projects.chunked(columns)
                    items(rows.size, key = { rows[it].first().id }) { i ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                            rows[i].forEach { card -> Box(Modifier.weight(1f)) { ProjectRow(card, covers[card.id], enabled, actions) } }
                            repeat(columns - rows[i].size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
            item {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 20.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Works offline", "No account needed", "No watermark").forEach {
                        Text(it, Modifier.weight(1f).background(SurfaceColor, RoundedCornerShape(10.dp))
                            .padding(horizontal = 8.dp, vertical = 10.dp), color = Muted, fontSize = 12.sp,
                            lineHeight = 15.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                }
                Text("NexCut Mobile ${BuildConfig.VERSION_NAME}", Modifier.fillMaxWidth(), color = Muted,
                    fontSize = 12.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
    }
}

@Composable
private fun ProjectRow(card: ProjectCard, cover: Bitmap?, enabled: Boolean, actions: HomeActions) {
    var menu by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().clip(shape)
        .background(SurfaceColor)
        .then(if (card.current) Modifier.border(1.5.dp, Gold, shape) else Modifier)
        .clickable(enabled = enabled && card.length != null) {
            if (card.current) actions.resume() else actions.open(card.id)
        }.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(96.dp, 54.dp).clip(RoundedCornerShape(8.dp)).background(DeepPurple),
            contentAlignment = Alignment.Center) {
            if (cover != null) Image(cover.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Mark(Glyph.Video, 22, Lavender)
            if (card.length != null) Text(clockTime(card.length), Modifier.align(Alignment.BottomEnd).padding(3.dp)
                .background(Color.Black.copy(.65f), RoundedCornerShape(4.dp)).padding(horizontal = 4.dp),
                color = Color.White, fontSize = 11.sp)
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(card.name, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (card.current) "Open now · ${card.saved}" else card.saved, color = if (card.current) Gold else Muted,
                fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val details = buildList {
                if (card.length == null) add("Cannot be read")
                if (card.clips > 1) add("${card.clips} clips")
                if (card.revisions > 1) add("${card.revisions} versions")
            }
            if (details.isNotEmpty()) Text(details.joinToString(" · "), color = Muted, fontSize = 12.sp, maxLines = 1)
        }
        Box {
            ActionIcon(Glyph.More, "More for ${card.name}", enabled) { menu = true }
            DropdownMenu(menu, { menu = false }, containerColor = Raised) {
                if (card.length != null) DropdownMenuItem({ Text(if (card.current) "Continue editing" else "Open") }, {
                    menu = false; if (card.current) actions.resume() else actions.open(card.id) })
                if (card.revisions > 1) DropdownMenuItem({ Text("Earlier versions") }, { menu = false; actions.revisions(card.id) })
                if (card.length != null) DropdownMenuItem({ Text("Duplicate") }, { menu = false; actions.duplicate(card.id) })
                DropdownMenuItem({ Text("Delete", color = Color(0xFFFF8A8A)) }, { menu = false; actions.delete(card.id) })
            }
        }
    }
}
