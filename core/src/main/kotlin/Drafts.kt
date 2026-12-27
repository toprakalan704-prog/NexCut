package dev.nexcut.studio

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID

data class Revision(val id: String, val file: File, val edit: Edit?)

// Immutable revisions. An interrupted write never changes an older project.
class Drafts(private val root: File) {
    private val pattern = Regex("([a-f0-9-]{36})-([0-9]{13})-([a-f0-9]{64})[.]edit")
    private fun digest(bytes: ByteArray) = MessageDigest.getInstance("SHA-256")
        .digest(bytes).joinToString("") { "%02x".format(it) }

    fun all(): List<Revision> = synchronized(lock) {
        if (!root.exists()) return emptyList()
        val files = root.listFiles() ?: return emptyList()
        files.mapNotNull { file ->
            val match = pattern.matchEntire(file.name) ?: return@mapNotNull null
            val edit = runCatching {
                require(file.length() in 1..262144)
                val bytes = file.readBytes()
                require(digest(bytes) == match.groupValues[3])
                Edit.decode(bytes.decodeToString())
            }.getOrNull()
            Revision(match.groupValues[1], file, edit)
        }.sortedByDescending { it.file.name.substring(37,50) }
    }

    fun save(id: String, edit: Edit) = synchronized(lock) {
        require(UUID.fromString(id).toString() == id)
        check(root.isDirectory || root.mkdirs())
        val prior = all().filter { it.id == id }
        if (prior.firstOrNull()?.edit == edit) return@synchronized
        val bytes = edit.encode().toByteArray()
        require(bytes.size <= 262144 && root.usableSpace > bytes.size + 1048576L)
        val tick = maxOf(System.currentTimeMillis(), (prior.firstOrNull()?.file?.name?.substring(37,50)?.toLong() ?: 0L) + 1)
        val target = File(root, "$id-$tick-${digest(bytes)}.edit")
        val tmp = File.createTempFile("draft", ".tmp", root)
        try {
            FileOutputStream(tmp).use { it.write(bytes); it.fd.sync() }
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
            prior.drop(4).forEach { it.file.delete() }
        } finally { tmp.delete() }
    }

    fun delete(id: String) = synchronized(lock) {
        all().filter { it.id == id }.forEach { check(it.file.delete()) }
    }
    companion object { private val lock = Any() }
}
