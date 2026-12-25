package dev.nexcut.studio.account

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.nexcut.studio.ui.theme.*
import java.text.DateFormat
import java.util.Date

/** Account and project backup on the user's own PCs. */
@Composable
internal fun CloudCard() {
    val context = LocalContext.current
    val s by Cloud.state.collectAsState()
    var servers by rememberSaveable(s.servers) { mutableStateOf(s.servers.joinToString("\n")) }
    var email by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable(s.codeSentTo) { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }

    Text("Optional. Backs up your projects to your own PC or laptop. Only the edits are saved, never your videos or music.", color = Muted)

    val user = s.email
    if (user != null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).background(Navy, CircleShape), contentAlignment = Alignment.Center) {
                Text(user.take(1).uppercase(), color = Ink, fontWeight = FontWeight.Bold)
            }
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text(user, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (s.lastSync == 0L) "Not backed up yet" else "Last backup or restore " +
                    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(s.lastSync)), color = Muted, fontSize = 12.sp)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Main("Back up now", !s.busy, Modifier.weight(1f)) { Cloud.save() }
            Side("Restore", !s.busy, Modifier.weight(1f)) { Cloud.restore() }
        }
        Row {
            TextButton({ Cloud.signOut() }, enabled = !s.busy) { Text("Sign out") }
            TextButton({ confirmDelete = true }, enabled = !s.busy) { Text("Delete cloud data", color = Danger) }
        }
    } else if (s.codeSentTo != null) {
        OutlinedTextField(code, { v -> code = v.filter { it.isDigit() }.take(6) }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("6-digit code") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Main("Sign in", !s.busy && code.length == 6, Modifier.weight(1f)) { Cloud.verifyCode(code) }
            Side("Use another way", !s.busy, Modifier.weight(1f)) { Cloud.cancelCode() }
        }
    } else if (s.signIn.isNotEmpty()) {
        if ("google" in s.signIn) Side("Continue with Google", !s.busy, Modifier.fillMaxWidth()) { Cloud.startBrowser(context, "google") }
        if ("microsoft" in s.signIn) Side("Continue with Microsoft", !s.busy, Modifier.fillMaxWidth()) { Cloud.startBrowser(context, "microsoft") }
        if ("email" in s.signIn) {
            OutlinedTextField(email, { email = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Email") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
            Main("Email me a code", !s.busy && "@" in email, Modifier.fillMaxWidth()) { Cloud.sendCode(email) }
        }
    }

    if (user == null && s.codeSentTo == null) {
        OutlinedTextField(servers, { servers = it }, Modifier.fillMaxWidth(), enabled = !s.busy, minLines = 1, maxLines = 4,
            label = { Text("Server address, one per line") }, placeholder = { Text("https://pc.example.com") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
        Side(if (s.servers.isEmpty()) "Connect" else "Check servers", !s.busy && servers.isNotBlank(), Modifier.fillMaxWidth()) { Cloud.connect(servers) }
    }
    s.online.values.forEach { name ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).background(Accent, CircleShape))
            Text("$name is on", Modifier.padding(start = 8.dp), fontSize = 13.sp)
        }
    }
    if (s.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    s.message?.let { Text(it, color = if (s.isError) Danger else Mint, fontSize = 13.sp) }
    if (s.servers.isNotEmpty() && user == null) TextButton({ Cloud.forget() }, enabled = !s.busy) { Text("Forget servers", color = Muted) }

    if (confirmDelete) AlertDialog(onDismissRequest = { confirmDelete = false },
        title = { Text("Delete cloud data?") },
        text = { Text("Your backup is removed from all your servers and you are signed out. This can't be undone. Projects on this phone stay.") },
        confirmButton = { TextButton({ confirmDelete = false; Cloud.deleteData() }) { Text("Delete", color = Danger) } },
        dismissButton = { TextButton({ confirmDelete = false }) { Text("Cancel") } })
}

@Composable
private fun Main(label: String, enabled: Boolean, modifier: Modifier, action: () -> Unit) =
    Button(action, modifier.heightIn(min = 48.dp), enabled, RoundedCornerShape(12.dp)) { Text(label, maxLines = 1) }

@Composable
private fun Side(label: String, enabled: Boolean, modifier: Modifier, action: () -> Unit) =
    FilledTonalButton(action, modifier.heightIn(min = 48.dp), enabled, RoundedCornerShape(12.dp),
        contentPadding = PaddingValues(horizontal = 12.dp)) { Text(label, maxLines = 1) }
