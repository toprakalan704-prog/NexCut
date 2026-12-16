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
import dev.nexcut.studio.ui.theme.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import dev.nexcut.studio.folderBytes
import dev.nexcut.studio.byteSize
import java.io.File

private val Danger = Color(0xFFFF8A8A)

@Composable
internal fun SettingsSheet(
    activity: Activity, account: Account, updates: UpdateCheck,
    onDismiss: () -> Unit, onProjects: () -> Unit, onSample: (() -> Unit)?,
    clearTemporary: () -> Long? = { null },
) {
    val scope = rememberCoroutineScope()
    var working by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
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
    LaunchedEffect(account) {
        if (account.configured) { working = true; account.restore(); working = false }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = SurfaceColor) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
            .padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Settings", style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })

            Card("Account") {
                val user = account.user
                when {
                    !account.configured -> Text("Sign-in isn't set up in this build. Everything else works as usual.", color = Muted)
                    user == null -> {
                        Text("Optional. Editing and export work the same without an account. " +
                            "Signing in only keeps your Google name and email for future account perks.", color = Muted)
                        Button(onClick = {
                            working = true; message = null
                            scope.launch { message = account.signIn(activity); working = false }
                        }, enabled = !working, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            Text("Sign in with Google")
                        }
                    }
                    else -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(40.dp).background(Action, CircleShape), contentAlignment = Alignment.Center) {
                                Text((user.name ?: user.email).take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold)
                            }
                            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                                user.name?.let { Text(it, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                Text(user.email, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = {
                                working = true
                                scope.launch { account.signOut(activity); working = false; message = "Signed out." }
                            }, enabled = !working, modifier = Modifier.heightIn(min = 48.dp)) { Text("Sign out") }
                            TextButton(onClick = { confirmDelete = true }, enabled = !working,
                                modifier = Modifier.heightIn(min = 48.dp)) { Text("Delete account", color = Danger) }
                        }
                    }
                }
                if (working) LinearProgressIndicator(Modifier.fillMaxWidth())
                message?.let { Text(it, color = Lavender, fontSize = 13.sp) }
            }

            Card("Privacy & network") {
                Text("NexCut edits and exports without the internet. Your videos, music and projects never " +
                    "leave this device. There are no ads, analytics or trackers.", color = Muted)
                Text("It goes online only when you sign in with Google (optional) or when the update check below is on.",
                    color = Muted, fontSize = 13.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Check for updates once a day")
                        Text("Asks GitHub for the latest NexCut version. Sends nothing about you.", color = Muted, fontSize = 13.sp)
                    }
                    Switch(checkUpdates, { checkUpdates = it; updates.enabled = it })
                }
            }

            Card("Projects & storage") {
                Text("Projects stay on this device. They are never uploaded.", color = Muted)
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
                storageNote?.let { Text(it, color = Lavender, fontSize = 13.sp) }
            }

            Card("Help") {
                HelpLine("Trim", "Drag the gold handles on the clip under the playhead, or open Trim in the tool bar.")
                HelpLine("Split and delete", "Move the playhead, then use Split or Delete clip above the timeline.")
                HelpLine("Layers", "Tap a lane icon beside the timeline to hide text, video or music in the preview.")
                HelpLine("Undo", "Undo and Redo above the timeline step through your edits.")
                HelpLine("Export", "Export renders on this device at the size and frame rate you choose.")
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
                    Text("NexCut Mobile is built with these libraries:", color = Muted)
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

    if (confirmDelete) {
        AlertDialog(onDismissRequest = { confirmDelete = false },
            title = { Text("Delete your account?") },
            text = {
                Text("This permanently deletes your NexCut account and the data stored with it " +
                    "(your Google name, email and avatar link). It can't be undone.\n\n" +
                    "Your videos and local projects stay on this device.")
            },
            confirmButton = {
                TextButton({
                    confirmDelete = false; working = true; message = null
                    scope.launch {
                        message = account.deleteAccount(activity) ?: "Account deleted."
                        working = false
                    }
                }) { Text("Delete permanently", color = Danger) }
            },
            dismissButton = { TextButton({ confirmDelete = false }) { Text("Cancel") } })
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
