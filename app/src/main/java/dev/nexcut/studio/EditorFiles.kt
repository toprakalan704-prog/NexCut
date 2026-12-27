package dev.nexcut.studio

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.util.AtomicFile
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.FileNotFoundException
import java.util.UUID

internal enum class SourceStatus { Available, Missing, PermissionDenied, Invalid }

internal data class SourceCheckResult(
    val video: SourceStatus,
    val audio: SourceStatus?,
    val videoDurationMs: Long?
) {
    val allAvailable: Boolean get() = video == SourceStatus.Available && (audio == null || audio == SourceStatus.Available)
}

internal sealed class RelinkResult {
    data class Linked(val edit: Edit) : RelinkResult()
    object ProjectNotFound : RelinkResult()
    object PermissionNotPersisted : RelinkResult()
    data class TooShort(val neededMs: Long, val actualMs: Long) : RelinkResult()
    object Unreadable : RelinkResult()
}

internal class EditorFiles(
    context: Context,
    private val musicUriFor: ((File) -> Uri)? = null,
    private val probeUri: ((Uri, Boolean) -> Long)? = null
) : ContextWrapper(context) {
    val projects by lazy { Drafts(File(filesDir, "projects")) }
    val draft by lazy { AtomicFile(File(filesDir, "edit.v1")) }
    val recovery by lazy { AtomicFile(File(filesDir, "recovery.v1")) }

    fun readSavedDraft(): Edit? =
        try {
            Edit.decode(draft.readFully().decodeToString())
        } catch (missing: FileNotFoundException) {
            if (draft.baseFile.exists()) throw missing
            null
        }

    fun saveRecovery(projectId: String, edit: Edit) {
        require(UUID.fromString(projectId).toString() == projectId)
        val bytes = "$projectId\n${edit.encode()}".toByteArray()
        val out = recovery.startWrite()
        try {
            out.write(bytes)
            out.flush()
            recovery.finishWrite(out)
        } catch (e: Throwable) {
            recovery.failWrite(out)
            throw e
        }
    }

    fun readRecovery(): Pair<String, Edit>? = runCatching {
        if (!recovery.baseFile.exists()) return null
        val text = recovery.readFully().decodeToString()
        val nl = text.indexOf('\n')
        if (nl <= 0) return null
        val id = text.substring(0, nl)
        require(UUID.fromString(id).toString() == id)
        val edit = Edit.decode(text.substring(nl + 1))
        id to edit
    }.getOrNull()

    fun clearRecovery() {
        recovery.delete()
    }

    fun checkSourceUri(uriString: String, isVideo: Boolean): SourceStatus {
        val uri = runCatching { uriString.toUri() }.getOrNull() ?: return SourceStatus.Invalid
        if (uri.scheme != "content") return SourceStatus.Invalid
        if (probeUri != null) {
            return try {
                val dur = probeUri.invoke(uri, isVideo)
                if (dur > 0) SourceStatus.Available else SourceStatus.Invalid
            } catch (_: SecurityException) {
                SourceStatus.PermissionDenied
            } catch (_: FileNotFoundException) {
                SourceStatus.Missing
            } catch (_: Exception) {
                SourceStatus.Invalid
            }
        }
        return try {
            val afd = contentResolver.openAssetFileDescriptor(uri, "r")
            if (afd == null) return SourceStatus.Missing
            afd.close()
            SourceStatus.Available
        } catch (_: SecurityException) {
            SourceStatus.PermissionDenied
        } catch (_: FileNotFoundException) {
            SourceStatus.Missing
        } catch (_: Exception) {
            SourceStatus.Invalid
        }
    }

    fun checkSources(edit: Edit): SourceCheckResult {
        val videoStatus = checkSourceUri(edit.source, isVideo = true)
        val audioStatus = edit.audio?.let { checkSourceUri(it, isVideo = false) }
        val probe = probeUri
        val duration = if (videoStatus == SourceStatus.Available && probe != null) {
            runCatching { probe.invoke(edit.source.toUri(), true) }.getOrNull()
        } else null
        return SourceCheckResult(videoStatus, audioStatus, duration)
    }

    fun relinkProject(id: String, uri: Uri): RelinkResult {
        val old = projects.latestValid(id)?.edit ?: return RelinkResult.ProjectNotFound
        val (length, persisted) = try {
            inspect(uri, true)
        } catch (_: Exception) {
            return RelinkResult.Unreadable
        }
        if (!persisted) return RelinkResult.PermissionNotPersisted
        val needed = maxOf(old.end, old.extraClips.maxOfOrNull { it.end } ?: 0L)
        if (length < needed) return RelinkResult.TooShort(needed, length)
        val linked = old.relink(uri.toString(), length) ?: return RelinkResult.Unreadable
        projects.save(id, linked)
        return RelinkResult.Linked(linked)
    }

    fun pruneGrants(active: Edit?) {
        val saved = runCatching { readSavedDraft() }.getOrElse { return }
        val recovered = readRecovery()?.second
        val history = projects.all()
        val keep = buildSet {
            history.forEach { revision ->
                revision.edit?.let { e ->
                    add(e.source)
                    e.audio?.let(::add)
                    e.layers.mapNotNull { it.sourceUri }.forEach(::add)
                }
            }
            active?.let { e ->
                add(e.source)
                e.audio?.let(::add)
                e.layers.mapNotNull { it.sourceUri }.forEach(::add)
            }
            saved?.let { e ->
                add(e.source)
                e.audio?.let(::add)
                e.layers.mapNotNull { it.sourceUri }.forEach(::add)
            }
            recovered?.let { e ->
                add(e.source)
                e.audio?.let(::add)
                e.layers.mapNotNull { it.sourceUri }.forEach(::add)
            }
        }
        // Retain every copy referenced by the current edit or any saved revision.
        File(filesDir, "imported-music").listFiles()?.forEach { file ->
            if (file.isFile && file.name.endsWith(".audio") && musicUri(file).toString() !in keep) {
                file.delete()
            }
        }
        for (perm in contentResolver.persistedUriPermissions.toList()) {
            if (perm.isReadPermission && perm.uri.toString() !in keep) {
                try {
                    contentResolver.releasePersistableUriPermission(perm.uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } catch (_: Exception) {
                }
            }
        }
    }

    fun discardSafOutput(uri: Uri) {
        try {
            DocumentsContract.deleteDocument(contentResolver, uri)
        } catch (_: Exception) {
        }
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
                    val limit = (android.os.StatFs(folder.absolutePath).availableBytes - 16_777_216L).coerceAtLeast(0L)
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
        val duration = if (probeUri != null) {
            probeUri.invoke(uri, video).also { require(it > 0) }
        } else {
            val meta = MediaMetadataRetriever()
            try {
                meta.setDataSource(this, uri)
                val key = if (video) MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO
                else MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO
                require(meta.extractMetadata(key) == "yes")
                val d = requireNotNull(meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull())
                require(d > 0)
                d
            } finally { meta.release() }
        }
        // Files this app shares through its own FileProvider never expire.
        val persisted = uri.authority == "$packageName.music" || runCatching {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            true
        }.getOrDefault(false)
        return duration to persisted
    }
}
