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
import java.io.FileNotFoundException
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class EditorFilesTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private lateinit var files: EditorFiles
    private lateinit var musicDir: File
    private lateinit var projectsDir: File
    private val uriProbes = HashMap<String, () -> Long>()

    private fun testMusicUri(file: File): Uri =
        "content://${app.packageName}.music/music/${file.name}".toUri()

    @Before fun setUp() {
        uriProbes.clear()
        files = EditorFiles(app, ::testMusicUri) { uri, _ ->
            uriProbes[uri.toString()]?.invoke() ?: throw FileNotFoundException("Missing $uri")
        }
        musicDir = File(app.filesDir, "imported-music").apply { mkdirs() }
        projectsDir = File(app.filesDir, "projects").apply { mkdirs() }
        musicDir.listFiles()?.forEach { it.delete() }
        projectsDir.listFiles()?.forEach { it.delete() }
        files.draft.delete()
        files.clearRecovery()
    }

    @After fun tearDown() {
        musicDir.listFiles()?.forEach { it.delete() }
        projectsDir.listFiles()?.forEach { it.delete() }
        files.draft.delete()
        files.clearRecovery()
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

    @Test fun crashRecoverySnapshotRoundTripsAndPreservesGrants() {
        val id = UUID.randomUUID().toString()
        val (recAudio, recAudioUri) = musicFile("rec")
        val videoUri = "content://media/external/video/rec"
        app.contentResolver.takePersistableUriPermission(videoUri.toUri(), Intent.FLAG_GRANT_READ_URI_PERMISSION)

        val edit = Edit(videoUri, 12_000L, title = "Crash Snapshot", audio = recAudioUri)
        files.saveRecovery(id, edit)

        val restored = files.readRecovery()
        assertNotNull(restored)
        assertEquals(id, restored!!.first)
        assertEquals(edit, restored.second)

        files.pruneGrants(null)
        assertTrue("Audio referenced only in recovery snapshot must be kept", recAudio.exists())
        assertTrue(videoUri in app.contentResolver.persistedUriPermissions.map { it.uri.toString() })

        // Corrupt recovery file is ignored cleanly without throwing
        files.recovery.baseFile.writeText("not-a-valid-recovery")
        assertNull(files.readRecovery())
    }

    @Test fun checkSourcesAndRelinkHandleMissingPermissionDeniedAndTooShort() {
        val videoMissing = "content://media/external/video/missing"
        val videoDenied = "content://media/external/video/denied"
        val videoOk = "content://media/external/video/ok"
        val audioOk = "content://media/external/audio/ok"
        val shortRelink = "content://media/external/video/short"
        val goodRelink = "content://media/external/video/good_relink"

        uriProbes[videoMissing] = { throw FileNotFoundException("gone") }
        uriProbes[videoDenied] = { throw SecurityException("revoked") }
        uriProbes[videoOk] = { 15_000L }
        uriProbes[audioOk] = { 30_000L }
        uriProbes[shortRelink] = { 8_000L }
        uriProbes[goodRelink] = { 25_000L }

        assertEquals(
            SourceStatus.Missing,
            files.checkSources(Edit(videoMissing, 15_000L)).video
        )
        assertEquals(
            SourceStatus.PermissionDenied,
            files.checkSources(Edit(videoDenied, 15_000L)).video
        )
        val okCheck = files.checkSources(Edit(videoOk, 15_000L, audio = audioOk))
        assertTrue(okCheck.allAvailable)
        assertEquals(15_000L, okCheck.videoDurationMs)

        // Save project pointing to missing video, corrupt its newest file, then relink from older valid revision
        val id = UUID.randomUUID().toString()
        files.projects.save(id, Edit(videoMissing, 15_000L, start = 2_000L, end = 12_000L))
        files.projects.save(id, Edit(videoMissing, 15_000L, title = "corrupt"))
        files.projects.all().first { it.id == id }.file.appendText("damage")

        app.contentResolver.takePersistableUriPermission(shortRelink.toUri(), Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val tooShort = files.relinkProject(id, shortRelink.toUri())
        assertTrue(tooShort is RelinkResult.TooShort)
        assertEquals(12_000L, (tooShort as RelinkResult.TooShort).neededMs)

        app.contentResolver.takePersistableUriPermission(goodRelink.toUri(), Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val linked = files.relinkProject(id, goodRelink.toUri())
        assertTrue(linked is RelinkResult.Linked)
        assertEquals(goodRelink, (linked as RelinkResult.Linked).edit.source)
        assertEquals(25_000L, linked.edit.duration)
    }
}
