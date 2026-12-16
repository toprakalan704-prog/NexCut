package dev.nexcut.studio

import java.io.File

/** Total size of the regular files under [dir], following no symbolic links. 0 for a missing folder. */
fun folderBytes(dir: File): Long {
    if (!dir.isDirectory) return 0
    return dir.walkTopDown().onEnter { java.nio.file.Files.isSymbolicLink(it.toPath()).not() || it == dir }
        .filter { it.isFile && !java.nio.file.Files.isSymbolicLink(it.toPath()) }.sumOf { it.length() }
}

/**
 * Deletes everything inside the temporary folder [cache] except [keep] (a finished render that is
 * still waiting for review). Returns the bytes freed. Never touches anything outside [cache].
 */
fun clearTemporary(cache: File, keep: File? = null): Long {
    val root = cache.canonicalFile
    val kept = keep?.canonicalFile
    var freed = 0L
    root.listFiles()?.forEach { child ->
        if (child.canonicalFile == kept) return@forEach
        if (child.canonicalFile.parentFile != root) return@forEach   // a link leading elsewhere
        val size = folderBytes(child).takeIf { child.isDirectory } ?: child.length()
        val gone = if (child.isDirectory) child.deleteRecursively() else child.delete()
        if (gone) freed += size
    }
    return freed
}

/** "0 B", "840 KB", "12.4 MB", "1.2 GB" (1024-based, one decimal from MB up). */
fun byteSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024L * 1024 -> "${bytes / 1024} KB"
    bytes < 1024L * 1024 * 1024 -> "%.1f MB".format(java.util.Locale.ROOT, bytes / 1048576.0)
    else -> "%.1f GB".format(java.util.Locale.ROOT, bytes / 1073741824.0)
}
