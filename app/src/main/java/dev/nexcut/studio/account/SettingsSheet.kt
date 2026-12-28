@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package dev.nexcut.studio.account

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.nexcut.studio.BuildConfig
import dev.nexcut.studio.editor.LocalStudioBridge
import dev.nexcut.studio.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import dev.nexcut.studio.folderBytes
import dev.nexcut.studio.byteSize
import java.io.File


@Composable
internal fun SettingsSheet(
    activity: Activity, updates: UpdateCheck,
    onDismiss: () -> Unit, onProjects: () -> Unit, onSample: (() -> Unit)?,
    clearTemporary: () -> Long? = { null },
) {
    var checkUpdates by remember { mutableStateOf(updates.enabled) }
    var showNotices by remember { mutableStateOf(false) }
    // Sizes are read from disk each time Settings opens and after clearing; nothing is estimated.
    var measured by remember { mutableIntStateOf(0) }
    var storageNote by remember { mutableStateOf<String?>(null) }
    val sizes by produceState<Pair<Long, Long>?>(null, measured) {
        value = withContext(Dispatchers.IO) {
            folderBytes(File(activity.filesDir, "projects")) to folderBytes(activity.cacheDir)
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = SurfaceColor) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
            .padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Settings", style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })

            val bridge = LocalStudioBridge.current
            bridge.toggleTheme?.let { toggle ->
                Card("Appearance") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Dark theme", fontWeight = FontWeight.Medium)
                            Text(
                                if (bridge.isDarkTheme) "Obsidian Signal darkroom active."
                                else "Studio Paper light theme active.",
                                color = Muted,
                                fontSize = 13.sp
                            )
                        }
                        Switch(bridge.isDarkTheme, { toggle() })
                    }
                }
            }

            Card("Account and home cloud") { CloudCard() }

            Card("Privacy & network") {
                Text("Cutvia edits and exports without the internet. Your videos, music and projects never " +
                    "leave this device. There are no ads, analytics or trackers.", color = Muted)
                Text("It goes online only for the home cloud you set up yourself, or when the update check below is on.",
                    color = Muted, fontSize = 13.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Check for updates once a day")
                        Text("Asks GitHub for the latest Cutvia version. Sends nothing about you.", color = Muted, fontSize = 13.sp)
                    }
                    Switch(checkUpdates, { checkUpdates = it; updates.enabled = it })
                }
            }

            Card("Projects & storage") {
                Text("Projects stay on this device unless you back them up to your home cloud.", color = Muted)
                StorageRow("Projects and versions", sizes?.first)
                StorageRow("Temporary export files", sizes?.second)
                Text("Clearing temporary files removes leftover export renders only. Projects, versions and " +
                    "your original videos are not touched.", color = Muted, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        val freed = clearTemporary()
                        storageNote = if (freed == null) "Wait for the export or check to finish, then try again."
                            else "Freed ${byteSize(freed)}."
                        measured++
                    }, enabled = (sizes?.second ?: 0L) > 0L, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("Clear temporary files")
                    }
                    OutlinedButton(onClick = { onDismiss(); onProjects() }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("Projects & recovery")
                    }
                }
                storageNote?.let { Text(it, color = Mint, fontSize = 13.sp) }
            }

            Card("Help") {
                HelpLine("Timeline & Playhead", "Slide the timeline under the center playhead, pinch with two fingers to zoom, and tap '+' at the end of clips to append more footage.")
                HelpLine("Clip tools", "Tap any clip or layer on the timeline to switch the bottom bar to clip tools: Split, Speed Curve, Keyframes, Filters, Chroma Key, Mask, and Blend.")
                HelpLine("Keyframes & Curves", "Tap the diamond ◇ button on any property to add keyframes, then drag the Bezier curve handles or copy & paste curves across properties.")
                HelpLine("Audio & Beats", "Tune independent fade-in/out ramps, tap Auto-Detect Beats, or mark beats manually so cuts snap directly to rhythm.")
                HelpLine("Export", "Export renders locally on this device at verified hardware limits with zero watermarks or ads.")
                HelpLine("Recovery", "Each project keeps its five most recent saved versions. Open Projects & recovery to go back.")
            }

            if (onSample != null) Card("Developer (debug build only)") {
                Text("Creates a 10-second test video with a tone and opens it.", color = Muted)
                OutlinedButton(onClick = { onDismiss(); onSample() }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Load sample clip")
                }
            }

            Card("About") {
                StorageRow("Version", null, BuildConfig.VERSION_NAME)
                Text("No watermark · no ads · no tracking · no account needed", color = Muted, fontSize = 13.sp)
                OutlinedButton(onClick = { showNotices = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Open-source licences")
                }
            }
        }
    }

    if (showNotices) {
        AlertDialog(onDismissRequest = { showNotices = false },
            title = { Text("Open-source licences") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Cutvia Mobile is built with these libraries:", color = Muted)
                    notices.forEach { notice ->
                        Column(Modifier.semantics(mergeDescendants = true) {}) {
                            Text(notice.name, fontWeight = FontWeight.Medium)
                            Text("${notice.licence} · ${notice.url}", color = Muted, fontSize = 12.sp)
                        }
                    }
                }
            },
            confirmButton = { TextButton({ showNotices = false }) { Text("Close") } })
    }

}

@Composable
private fun StorageRow(label: String, bytes: Long?, value: String? = null) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Text(value ?: bytes?.let(::byteSize) ?: "Measuring…", color = Muted)
    }
}

@Composable
private fun HelpLine(title: String, body: String) {
    Column(Modifier.semantics(mergeDescendants = true) {}) {
        Text(title, fontWeight = FontWeight.Medium)
        Text(body, color = Muted, fontSize = 13.sp)
    }
}

@Composable
private fun Card(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(Background, RoundedCornerShape(14.dp))
        .border(1.dp, Outline, RoundedCornerShape(14.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
        content()
    }
}
