package dev.nexcut.studio

import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class Revision(val id: String, val file: File, val edit: Edit?)

// Immutable revisions. An interrupted write never changes an older project.
class Drafts(private val root: File) {
    private val pattern = Regex("([a-f0-9-]{36})-([0-9]{13,})-([a-f0-9]{64})[.]edit")
    private val lock = lockFor(root)

    private fun digest(bytes: ByteArray) = MessageDigest.getInstance("SHA-256")
        .digest(bytes).joinToString("") { "%02x".format(it) }

    private fun timestampOf(file: File): Long =
        pattern.matchEntire(file.name)?.groupValues?.get(2)?.toLongOrNull() ?: 0L

    fun all(): List<Revision> = synchronized(lock) {
        if (!root.exists()) return emptyList()
        val files = root.listFiles() ?: return emptyList()
        files.mapNotNull { file ->
            val match = pattern.matchEntire(file.name) ?: return@mapNotNull null
            val edit = runCatching {
                require(file.length() in 1..MAX_DRAFT_BYTES)
                val bytes = file.readBytes()
                require(digest(bytes) == match.groupValues[3])
                Edit.decode(bytes.decodeToString())
            }.getOrNull()
            Revision(match.groupValues[1], file, edit)
        }.sortedByDescending { timestampOf(it.file) }
    }

    /** Newest readable revision for [id], skipping any corrupted files. */
    fun latestValid(id: String): Revision? = all().firstOrNull { it.id == id && it.edit != null }

    /** Newest readable revision across all projects. */
    fun latestValidProject(): Revision? = all().firstOrNull { it.edit != null }

    fun save(id: String, edit: Edit) = synchronized(lock) {
        require(UUID.fromString(id).toString() == id)
        check(root.isDirectory || root.mkdirs())
        val prior = all().filter { it.id == id }
        if (prior.firstOrNull()?.edit == edit) return@synchronized
        val bytes = edit.encode().toByteArray()
        require(bytes.size <= MAX_DRAFT_BYTES && root.usableSpace > bytes.size + 1048576L)
        val tick = maxOf(System.currentTimeMillis(), (prior.firstOrNull()?.let { timestampOf(it.file) } ?: 0L) + 1)
        val target = File(root, "$id-$tick-${digest(bytes)}.edit")
        val tmp = File.createTempFile("draft", ".tmp", root)
        try {
            FileOutputStream(tmp).use { it.write(bytes); it.fd.sync() }
            try {
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            // Keep the 4 newest prior revisions, and always protect the newest valid revision from pruning.
            val newestValid = prior.firstOrNull { it.edit != null }?.file
            prior.drop(4).forEach { rev ->
                if (rev.file != newestValid) rev.file.delete()
            }
        } finally { tmp.delete() }
    }

    fun delete(id: String) = synchronized(lock) {
        all().filter { it.id == id }.forEach { check(it.file.delete()) }
    }

    companion object {
        const val MAX_DRAFT_BYTES = 262_144L
        private val locks = ConcurrentHashMap<String, Any>()
        private fun lockFor(root: File): Any {
            val key = runCatching { root.canonicalPath }.getOrElse { root.absolutePath }
            return locks.computeIfAbsent(key) { Any() }
        }
    }
}
