package dev.nexcut.studio

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files

class StorageTest {
    private fun tree(): Pair<File, File> {
        val root = Files.createTempDirectory("nexcut-storage").toFile()
        val cache = File(root, "cache").apply { mkdirs() }
        File(cache, "render-1.mp4").writeBytes(ByteArray(1000))
        File(cache, "render-2.mp4").writeBytes(ByteArray(500))
        File(cache, "nested").mkdirs(); File(cache, "nested/x.bin").writeBytes(ByteArray(24))
        val projects = File(root, "projects").apply { mkdirs() }
        File(projects, "a.json").writeBytes(ByteArray(300))
        return root to cache
    }

    @Test fun countsFilesRecursively() {
        val (root, cache) = tree()
        assertEquals(1524L, folderBytes(cache))
        assertEquals(1824L, folderBytes(root))
        assertEquals(0L, folderBytes(File(root, "missing")))
        root.deleteRecursively()
    }

    @Test fun clearingKeepsTheReviewRenderAndEverythingOutside() {
        val (root, cache) = tree()
        val keep = File(cache, "render-2.mp4")
        assertEquals(1024L, clearTemporary(cache, keep))
        assertEquals(listOf("render-2.mp4"), cache.list()!!.toList())
        assertTrue(File(root, "projects/a.json").exists())
        assertEquals(500L, clearTemporary(cache))
        assertEquals(0, cache.list()!!.size)
        assertEquals(0L, clearTemporary(File(root, "missing")))
        root.deleteRecursively()
    }

    @Test fun formatsSizes() {
        assertEquals("0 B", byteSize(0))
        assertEquals("840 KB", byteSize(840 * 1024L))
        assertEquals("12.4 MB", byteSize((12.4 * 1048576).toLong()))
        assertEquals("1.5 GB", byteSize(1610612736L))
    }
}
