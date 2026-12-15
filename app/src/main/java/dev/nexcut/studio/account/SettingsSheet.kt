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

private val Danger = Color(0xFFFF8A8A)

@Composable
internal fun SettingsSheet(
    activity: Activity, account: Account, updates: UpdateCheck,
    onDismiss: () -> Unit, onProjects: () -> Unit, onSample: (() -> Unit)?
) {
    val scope = rememberCoroutineScope()
    var working by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var checkUpdates by remember { mutableStateOf(updates.enabled) }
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

            Card("Updates") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Check for updates once a day")
                        Text("Asks GitHub for the latest NexCut version. Sends nothing about you.", color = Muted, fontSize = 13.sp)
                    }
                    Switch(checkUpdates, { checkUpdates = it; updates.enabled = it })
                }
            }

            Card("Projects") {
                Text("Projects stay on this device. They are never uploaded.", color = Muted)
                OutlinedButton(onClick = { onDismiss(); onProjects() }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Projects & recovery")
                }
            }

            if (onSample != null) Card("Developer (debug build only)") {
                Text("Creates a 10-second test video with a tone and opens it.", color = Muted)
                OutlinedButton(onClick = { onDismiss(); onSample() }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Load sample clip")
                }
            }

            Text("NexCut Mobile ${BuildConfig.VERSION_NAME}\nNo watermark · no ads · no tracking", color = Muted, fontSize = 12.sp)
        }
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
private fun Card(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(Background, RoundedCornerShape(14.dp))
        .border(1.dp, Outline, RoundedCornerShape(14.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
        content()
    }
}
