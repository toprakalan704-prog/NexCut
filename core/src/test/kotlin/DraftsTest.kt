package dev.nexcut.studio

import java.nio.file.Files
import java.util.UUID
import org.junit.Test
import org.junit.Assert.*

class DraftsTest {
    @Test fun independentRevisions() {
        val dir = Files.createTempDirectory("drafts").toFile()
        try {
            val store = Drafts(dir)
            val a = UUID.randomUUID().toString()
            val b = UUID.randomUUID().toString()
            val edit = Edit("content://source", 15000)
            repeat(8) { store.save(a, edit.copy(title = "İ $it")) }
            val last = store.all().first()
            assertEquals("İ 7", last.edit?.title)
            store.save(b, requireNotNull(last.edit))
            assertEquals(6, store.all().size)
            last.file.appendText("damage")
            assertNull(store.all().first { it.id == a }.edit)
            assertEquals("İ 6", store.all().filter { it.id == a }[1].edit?.title)
            assertTrue(runCatching { store.save("../bad", edit) }.isFailure)
            store.delete(a)
            assertEquals(b, store.all().single().id)
        } finally { dir.deleteRecursively() }
    }

    @Test fun allHandlesMissingOrNonDirectoryRootSafely() {
        val dir = Files.createTempDirectory("drafts-null").toFile()
        try {
            val missing = dir.resolve("missing")
            assertEquals(emptyList<Revision>(), Drafts(missing).all())

            val file = dir.resolve("not-a-dir")
            file.writeText("plain file")
            assertNull(file.listFiles())
            assertEquals(emptyList<Revision>(), Drafts(file).all())
        } finally { dir.deleteRecursively() }
    }

    @Test fun retentionNeverDeletesLastValidRevisionWhenNewerRevisionsCorrupt() {
        val dir = Files.createTempDirectory("drafts-protect").toFile()
        try {
            val store = Drafts(dir)
            val id = UUID.randomUUID().toString()
            val valid = Edit("content://source", 15_000, title = "Last Good")
            store.save(id, valid)
            repeat(5) { idx ->
                store.save(id, valid.copy(title = "Damaged $idx"))
                store.all().first { it.id == id }.file.appendText("bad")
            }
            val recovered = store.latestValid(id)
            assertNotNull("Newest valid revision must be preserved even after 5 corrupt saves", recovered)
            assertEquals("Last Good", recovered?.edit?.title)
            assertEquals("Last Good", store.latestValidProject()?.edit?.title)
        } finally { dir.deleteRecursively() }
    }
}
