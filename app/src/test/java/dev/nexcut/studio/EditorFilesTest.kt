package dev.nexcut.studio

import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class EditorFilesTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private lateinit var files: EditorFiles
    private lateinit var musicDir: File
    private lateinit var projectsDir: File

    private fun testMusicUri(file: File): Uri =
        "content://${app.packageName}.music/music/${file.name}".toUri()

    @Before fun setUp() {
        files = EditorFiles(app, ::testMusicUri)
        musicDir = File(app.filesDir, "imported-music").apply { mkdirs() }
        projectsDir = File(app.filesDir, "projects").apply { mkdirs() }
        musicDir.listFiles()?.forEach { it.delete() }
        projectsDir.listFiles()?.forEach { it.delete() }
        files.draft.delete()
    }

    @After fun tearDown() {
        musicDir.listFiles()?.forEach { it.delete() }
        projectsDir.listFiles()?.forEach { it.delete() }
        files.draft.delete()
    }

    private fun musicFile(name: String): Pair<File, String> {
        val f = File(musicDir, "$name.audio").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val uri = testMusicUri(f).toString()
        return f to uri
    }

    @Test fun pruneGrantsIsolatesCorruptRevisionInsteadOfAbortingPruning() {
        val (keptAudio, keptAudioUri) = musicFile("kept")
        val (orphanAudio, _) = musicFile("orphan")
        val keptVideoUri = "content://media/external/video/100"
        val unusedVideoUri = "content://media/external/video/999"

        app.contentResolver.takePersistableUriPermission(keptVideoUri.toUri(), Intent.FLAG_GRANT_READ_URI_PERMISSION)
        app.contentResolver.takePersistableUriPermission(unusedVideoUri.toUri(), Intent.FLAG_GRANT_READ_URI_PERMISSION)

        val validId = UUID.randomUUID().toString()
        val brokenId = UUID.randomUUID().toString()
        files.projects.save(validId, Edit(keptVideoUri, 10_000, audio = keptAudioUri))
        files.projects.save(brokenId, Edit("content://media/external/video/200", 8_000))

        val brokenRevision = files.projects.all().first { it.id == brokenId }.file
        brokenRevision.appendText("corrupt")
        assertNull(files.projects.all().first { it.id == brokenId }.edit)

        files.pruneGrants(null)

        assertTrue("Valid project's audio should remain", keptAudio.exists())
        assertFalse("Orphaned audio should be pruned despite corrupt project", orphanAudio.exists())
        assertTrue("Corrupt .edit file should remain isolated and untouched", brokenRevision.exists())

        val persisted = app.contentResolver.persistedUriPermissions.map { it.uri.toString() }
        assertTrue("Valid project's video grant should remain", keptVideoUri in persisted)
        assertFalse("Unused video grant should be released", unusedVideoUri in persisted)
    }

    @Test fun pruneGrantsKeepsOlderValidRevisionOfProjectWithCorruptLatestRevision() {
        val (olderAudio, olderAudioUri) = musicFile("older")
        val (orphanAudio, _) = musicFile("orphan2")
        val id = UUID.randomUUID().toString()

        files.projects.save(id, Edit("content://media/external/video/1", 10_000, title = "v1", audio = olderAudioUri))
        files.projects.save(id, Edit("content://media/external/video/2", 10_000, title = "v2"))

        val newestFile = files.projects.all().first { it.id == id }.file
        newestFile.appendText("corrupt")

        files.pruneGrants(null)

        assertTrue("Older readable revision's audio must still be kept", olderAudio.exists())
        assertFalse("Orphaned audio must still be pruned", orphanAudio.exists())
    }
}
