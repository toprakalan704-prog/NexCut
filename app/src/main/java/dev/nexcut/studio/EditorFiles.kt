package dev.nexcut.studio

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.util.AtomicFile
import androidx.core.content.FileProvider
import kotlinx.coroutines.*
import java.io.File
import java.util.UUID

internal class EditorFiles(
    context: Context,
    private val musicUriFor: ((File) -> Uri)? = null,
) : ContextWrapper(context) {
    val projects by lazy { Drafts(File(filesDir,"projects")) }
    val draft by lazy { AtomicFile(File(filesDir,"edit.v1")) }

    fun readSavedDraft(): Edit? =
        try {
            Edit.decode(draft.readFully().decodeToString())
        } catch (missing: java.io.FileNotFoundException) {
            if (draft.baseFile.exists()) throw missing
            null
        }

    fun pruneGrants(active: Edit?) {
        val saved = runCatching { readSavedDraft() }.getOrElse { return }
        val history = projects.all()
        val keep = buildSet {
            history.forEach { revision -> revision.edit?.let { add(it.source); it.audio?.let(::add) } }
            active?.let { add(it.source); it.audio?.let(::add) }
            saved?.let { add(it.source); it.audio?.let(::add) }
        }
        // Retain every copy referenced by the current edit or any saved revision.
        File(filesDir, "imported-music").listFiles()?.forEach { file ->
            if (file.isFile && file.name.endsWith(".audio") && musicUri(file).toString() !in keep)
                file.delete()
        }
        for (perm in contentResolver.persistedUriPermissions.toList()) {
            if (perm.isReadPermission && perm.uri.toString() !in keep) {
                runCatching {
                    contentResolver.releasePersistableUriPermission(perm.uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
        }
    }

    fun discardSafOutput(uri: Uri) {
        runCatching { DocumentsContract.deleteDocument(contentResolver, uri) }
    }

    private fun musicUri(file: File): Uri =
        musicUriFor?.invoke(file) ?: FileProvider.getUriForFile(this, "$packageName.music", file)

    suspend fun keepMusic(uri: Uri): Uri {
        val folder = File(filesDir, "imported-music")
        check(folder.isDirectory || folder.mkdirs())
        val part = File.createTempFile("music-", ".part", folder)
        try {
            requireNotNull(contentResolver.openInputStream(uri)).use { input ->
                java.io.FileOutputStream(part).use { out ->
                    val buffer = ByteArray(65536)
                    val limit = android.os.StatFs(folder.absolutePath).availableBytes - 16777216L
                    var copied = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        copied += count
                        check(copied <= limit)
                        out.write(buffer, 0, count)
                    }
                    check(copied > 0)
                    out.fd.sync()
                }
            }
            val stored = File(folder, "${UUID.randomUUID()}.audio")
            check(part.renameTo(stored))
            return musicUri(stored)
        } finally { part.delete() }
    }

    fun inspect(uri: Uri, video: Boolean): Pair<Long, Boolean> {
        require(uri.scheme == "content")
        val meta = MediaMetadataRetriever()
        try {
            meta.setDataSource(this,uri)
            val key = if (video) MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO
                      else MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO
            require(meta.extractMetadata(key) == "yes")
            val duration = requireNotNull(meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull())
            require(duration > 0)
            // Files this app shares through its own FileProvider never expire.
            val persisted = uri.authority == "$packageName.music" || runCatching {
                contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)
                true
            }.getOrDefault(false)
            return duration to persisted
        } finally { meta.release() }
    }
}
