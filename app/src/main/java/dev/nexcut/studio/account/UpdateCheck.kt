package dev.nexcut.studio.account

import android.content.Context
import androidx.core.content.edit
import dev.nexcut.studio.BuildConfig
import dev.nexcut.studio.Versions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class Update(val version: String, val page: String)

/**
 * Optional, at most once a day: asks GitHub for the latest public release.
 * Off until the user switches it on in Settings, so a fresh install makes no request.
 * Sends no identifiers. Any failure (offline, rate limit, bad data) is silent.
 * [fetcher] replaces the GitHub request in tests.
 */
class UpdateCheck(context: Context, private val fetcher: ((String) -> Update?)? = null) {
    private val prefs = context.applicationContext.getSharedPreferences("updates", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = prefs.getBoolean("enabled", DEFAULT_ENABLED)
        set(value) { prefs.edit { putBoolean("enabled", value) } }

    /** Returns a newer release, from today's cached answer when possible. */
    suspend fun check(now: Long = System.currentTimeMillis()): Update? {
        val repo = BuildConfig.RELEASES_REPO
        if (!enabled || !Regex("""[\w.-]+/[\w.-]+""").matches(repo)) return null
        val last = prefs.getLong("checkedAt", 0L)
        if (now - last in 0 until DAY) return cached()
        val found = withContext(Dispatchers.IO) { runCatching { (fetcher ?: ::fetch)(repo) }.getOrNull() } ?: return cached()
        prefs.edit { putLong("checkedAt", now).putString("version", found.version).putString("page", found.page) }
        return cached()
    }

    fun dismiss() {
        prefs.edit { putString("dismissed", prefs.getString("version", null)) }
    }

    private fun cached(): Update? {
        val version = prefs.getString("version", null) ?: return null
        val page = prefs.getString("page", null) ?: return null
        if (version == prefs.getString("dismissed", null)) return null
        if (!Versions.isNewer(version, BuildConfig.VERSION_NAME)) return null
        if (!page.startsWith("https://github.com/")) return null
        return Update(version, page)
    }

    private fun fetch(repo: String): Update? {
        // Public test builds are prereleases, so /releases/latest is often empty.
        val connection = URL("https://api.github.com/repos/$repo/releases?per_page=10").openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 5000
            connection.readTimeout = 5000
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.setRequestProperty("User-Agent", "Cutvia-update-check")
            if (connection.responseCode != 200) return null
            val text = connection.inputStream.use { it.readBytes().take(512 * 1024).toByteArray().decodeToString() }
            val releases = org.json.JSONArray(text)
            for (i in 0 until releases.length()) {
                val json = releases.optJSONObject(i) ?: continue
                if (json.optBoolean("draft")) continue
                val version = Versions.forProduct("Cutvia Mobile", json.optString("tag_name"), json.optString("body"))
                    ?: Versions.forProduct("NexCut Mobile", json.optString("tag_name"), json.optString("body"))
                    ?: continue
                val page = json.optString("html_url")
                if (!page.startsWith("https://github.com/")) continue
                return Update(version, page)
            }
            return null
        } finally { connection.disconnect() }
    }

    companion object {
        /** Off by default until the public releases repository exists. */
        const val DEFAULT_ENABLED = false
        private const val DAY = 24L * 60 * 60 * 1000
    }
}
