package dev.nexcut.studio.account

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.util.Base64
import androidx.core.content.edit
import androidx.core.net.toUri
import dev.nexcut.studio.Drafts
import dev.nexcut.studio.Edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID

data class CloudState(
    val servers: List<String> = emptyList(),
    /** Computer name of each server that answered the last check. Empty until a check is done. */
    val online: Map<String, String> = emptyMap(),
    val signIn: Set<String> = emptySet(),
    val email: String? = null,
    val codeSentTo: String? = null,
    val lastSync: Long = 0L,
    val busy: Boolean = false,
    val message: String? = null,
    val isError: Boolean = false,
    /** Goes up when a restore wrote projects, so Home can reload its list. */
    val restored: Int = 0,
)

/**
 * Optional backup of project files to Home Cloud, a small server people run on their own PCs.
 * Only the edits are saved (cuts, titles, levels). Videos and music are never uploaded.
 * Nothing here runs or connects anywhere until the user enters a server address.
 */
object Cloud {
    private const val APP = "cutvia-mobile"
    private const val MAX_ANSWER = 4 * 1024 * 1024
    private const val MAX_PROJECTS = 500

    private lateinit var prefs: SharedPreferences
    private lateinit var drafts: Drafts
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(CloudState())
    val state: StateFlow<CloudState> = _state

    /** Set when a browser sign-in comes back, so Settings can open again. */
    val returned = MutableStateFlow(false)

    fun init(context: Context, again: Boolean = false) {
        if (::prefs.isInitialized && !again) return
        val app = context.applicationContext
        prefs = app.getSharedPreferences("home_cloud", Context.MODE_PRIVATE)
        drafts = Drafts(File(app.filesDir, "projects"))
        _state.value = CloudState(servers = parseServers(prefs.getString("servers", "").orEmpty()),
            email = prefs.getString("email", null), lastSync = prefs.getLong("lastSync", 0))
    }

    /** One https address per line. Plain http is refused: it would show the login to anyone on the network. */
    fun parseServers(text: String): List<String> = text.lines().mapNotNull { raw ->
        val s = raw.trim().trimEnd('/')
        if (s.isEmpty()) return@mapNotNull null
        val u = runCatching { URI(if ("://" in s) s else "https://$s") }.getOrNull()
        if (u?.scheme != "https" || u.host.isNullOrEmpty() || u.userInfo != null) null
        else "https://${u.host.lowercase()}" + if (u.port > 0) ":${u.port}" else ""
    }.distinct().take(4)

    fun connect(text: String) = job {
        val list = parseServers(text)
        if (list.isEmpty()) throw IOException("Enter an https:// address")
        use(list)
    }

    /** Saves and checks [list]. A login belongs to the servers it was made on and is never sent to a different one. */
    internal fun use(list: List<String>): String {
        if (list.toSet() != _state.value.servers.toSet()) signOutLocal()
        prefs.edit { putString("servers", list.joinToString("\n")) }
        _state.update { it.copy(servers = list, online = emptyMap(), signIn = emptySet()) }
        val up = list.mapNotNull { s -> runCatching { s to call(s, "GET", "/health") }.getOrNull() }.toMap()
        if (up.isEmpty()) throw IOException("No server answered. Is Home Cloud running on your PC?")
        val ready = up.filterValues { h -> h.optJSONArray("apps")?.let { a -> (0 until a.length()).any { a.optString(it) == APP } } == true }
        if (ready.isEmpty()) throw IOException("That server is too old for Cutvia. Update Home Cloud on your PC.")
        val ways = ready.values.flatMap { h -> h.optJSONArray("signIn")?.let { a -> List(a.length()) { a.getString(it) } }.orEmpty() }.toSet()
        _state.update { it.copy(online = ready.mapValues { (s, h) -> h.optString("name").take(40).ifEmpty { s.removePrefix("https://") } }, signIn = ways) }
        return "${ready.size} of ${list.size} servers online"
    }

    fun sendCode(email: String) = job {
        val to = email.trim()
        // The code only exists on the server that made it, so remember which one that was.
        val server = firstOnline("email") { call(it, "POST", "/auth/email/start", JSONObject().put("email", to).put("app", APP)) }
        prefs.edit { putString("codeServer", server) }
        _state.update { it.copy(codeSentTo = to) }
        "If $to is invited, a code is on its way"
    }

    fun verifyCode(code: String) = job {
        val email = _state.value.codeSentTo?.trim()?.takeIf { it.isNotEmpty() }
            ?: throw IOException("Ask for a new code")
        val server = prefs.getString("codeServer", null) ?: throw IOException("Ask for a new code")
        signedIn(call(server, "POST", "/auth/email/verify", JSONObject().put("email", email).put("code", code.trim())))
    }

    fun cancelCode() = _state.update { it.copy(codeSentTo = null, message = null) }

    /** Opens Google or Microsoft in the browser. The password never passes through Cutvia. */
    fun startBrowser(context: Context, provider: String) = job {
        val server = firstOnline(provider) { }
        val verifier = b64(ByteArray(32).also { SecureRandom().nextBytes(it) })
        prefs.edit { putString("verifier", verifier).putString("loginServer", server) }
        val challenge = b64(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
        context.startActivity(Intent(Intent.ACTION_VIEW, "$server/auth/$provider/start?app=$APP&challenge=$challenge".toUri())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        "Finish signing in in your browser"
    }

    /** Handles cutvia://login. Any app can send this link, so it only counts for a login started here. */
    fun finishBrowser(uri: Uri?): Boolean {
        if (uri?.scheme != "cutvia" || uri.host != "login") return false
        val verifier = prefs.getString("verifier", null) ?: return true
        val server = prefs.getString("loginServer", null) ?: return true
        returned.value = true
        job {
            uri.getQueryParameter("error")?.let { throw IOException(it.take(120)) }
            val code = uri.getQueryParameter("code") ?: throw IOException("Sign-in was cancelled")
            val answer = call(server, "POST", "/auth/app", JSONObject().put("code", code).put("verifier", verifier))
            prefs.edit { remove("verifier").remove("loginServer") }
            signedIn(answer)
        }
        return true
    }

    /** Saves to every server that is on, one version above the newest copy any of them has. */
    fun save() = job {
        val mine = drafts.all().groupBy { it.id }.mapNotNull { (id, versions) -> versions.firstNotNullOfOrNull { it.edit }?.let { id to it } }
        if (mine.isEmpty()) throw IOException("There are no projects to back up yet")
        val found = readAll()
        val newest = found.values.maxBy { it.optLong("version") }
        // Projects from other phones, or ones deleted here, stay in the backup.
        val all = linkedMapOf<String, String>()
        mine.forEach { (id, edit) -> all[id] = edit.encode() }
        projectsIn(newest).forEach { (id, raw) -> if (all.size < MAX_PROJECTS) all.putIfAbsent(id, raw) }
        val list = JSONArray().apply { all.forEach { (id, raw) -> put(JSONObject().put("id", id).put("edit", raw)) } }
        val body = JSONObject().put("version", newest.optLong("version") + 1).put("data", JSONObject().put("projects", list))
        val saved = found.keys.count { s -> runCatching { call(s, "PUT", "/sync?app=$APP", body, auth = true) }.isSuccess }
        if (saved == 0) throw IOException("Could not save. Try again.")
        synced()
        "${mine.size} ${if (mine.size == 1) "project" else "projects"} saved to $saved of ${_state.value.servers.size} servers"
    }

    /** Adds the backed-up version of each project as its newest revision. Earlier versions on this phone are kept. */
    fun restore() = job {
        val saved = projectsIn(readAll().values.maxBy { it.optLong("version") })
        if (saved.isEmpty()) throw IOException("Nothing saved yet")
        val count = saved.count { (id, raw) -> runCatching { drafts.save(id, Edit.decode(raw)) }.isSuccess }
        if (count == 0) throw IOException("The backup could not be read")
        synced()
        _state.update { it.copy(restored = it.restored + 1) }
        "$count ${if (count == 1) "project" else "projects"} restored. If a video is missing, use “Choose video again” in its menu."
    }

    fun deleteData() = job {
        val list = _state.value.servers
        val done = list.count { s -> runCatching { call(s, "DELETE", "/sync?app=$APP", auth = true) }.isSuccess }
        if (done < list.size) throw IOException("Deleted on $done of ${list.size} servers. Try again when the others are on.")
        signOutLocal()
        "Your cloud data is deleted"
    }

    fun signOut() { signOutLocal(); _state.update { it.copy(message = null) } }

    fun forget() {
        prefs.edit { clear() }
        _state.value = CloudState()
    }

    private fun projectsIn(answer: JSONObject): List<Pair<String, String>> {
        val list = answer.optJSONObject("data")?.optJSONArray("projects") ?: return emptyList()
        return (0 until minOf(list.length(), MAX_PROJECTS)).mapNotNull { i ->
            val p = list.optJSONObject(i) ?: return@mapNotNull null
            val id = p.optString("id")
            if (runCatching { UUID.fromString(id).toString() == id }.getOrDefault(false)) id to p.optString("edit") else null
        }
    }

    private fun readAll(): Map<String, JSONObject> {
        var refused: AuthException? = null
        val found = _state.value.servers.mapNotNull { s ->
            try { s to call(s, "GET", "/sync?app=$APP", auth = true) } catch (e: AuthException) { refused = e; null } catch (_: IOException) { null }
        }.toMap()
        if (found.isEmpty()) throw refused ?: IOException("No server answered. Is your PC on?")
        return found
    }

    private fun firstOnline(way: String, use: (String) -> Unit): String {
        var last: IOException? = null
        for (s in _state.value.servers) try {
            val ways = call(s, "GET", "/health").optJSONArray("signIn") ?: JSONArray()
            if ((0 until ways.length()).none { ways.getString(it) == way }) continue
            use(s)
            return s
        } catch (e: IOException) { last = e }
        throw last ?: IOException("This sign-in is not set up on your server")
    }

    private fun signedIn(r: JSONObject): String {
        val email = r.getString("email")
        prefs.edit { putString("token", r.getString("token")).putString("email", email).remove("codeServer") }
        _state.update { it.copy(email = email, codeSentTo = null) }
        return "Signed in"
    }

    private fun synced() {
        val t = System.currentTimeMillis()
        prefs.edit { putLong("lastSync", t) }
        _state.update { it.copy(lastSync = t) }
    }

    private fun signOutLocal() {
        prefs.edit { listOf("token", "email", "lastSync", "verifier", "loginServer", "codeServer").forEach { remove(it) } }
        _state.update { it.copy(email = null, codeSentTo = null, lastSync = 0) }
    }

    internal fun job(work: () -> String) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, message = null, isError = false) }
        scope.launch {
            val (msg, bad) = try { work() to false } catch (e: AuthException) {
                if (e.usedToken) signOutLocal() // expired, or the invite was removed
                (e.message ?: "Sign in again") to true
            } catch (e: IOException) {
                (if (e is ServerException || e.javaClass == IOException::class.java) e.message ?: "Something went wrong" else "Could not reach your server") to true
            } catch (_: Exception) { "Something went wrong" to true }
            _state.update { it.copy(busy = false, message = msg, isError = bad) }
        }
    }

    private open class ServerException(message: String) : IOException(message)
    private class AuthException(message: String, val usedToken: Boolean) : ServerException(message)

    private fun call(server: String, method: String, path: String, body: JSONObject? = null, auth: Boolean = false): JSONObject {
        val c = URL(server + path).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 5000; c.readTimeout = 15_000
            c.instanceFollowRedirects = false
            c.useCaches = false
            if (auth) c.setRequestProperty("Authorization", "Bearer " + (prefs.getString("token", null) ?: throw AuthException("Sign in first", true)))
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            val status = c.responseCode
            val text = (if (status in 200..299) c.inputStream else c.errorStream)?.use { i -> String(i.readNBytes(MAX_ANSWER)) }.orEmpty()
            val json = runCatching { JSONObject(text) }.getOrNull()
            if (status == 401) throw AuthException(json?.optString("error").orEmpty().ifEmpty { "Sign in again" }, auth)
            if (status !in 200..299) throw ServerException(json?.optString("error").orEmpty().take(120).ifEmpty { "Server error $status" })
            return json ?: throw ServerException("That address is not a Home Cloud server")
        } finally { c.disconnect() }
    }

    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)

    /** For screenshot tests. */
    internal fun show(s: CloudState) { _state.value = s }
}
