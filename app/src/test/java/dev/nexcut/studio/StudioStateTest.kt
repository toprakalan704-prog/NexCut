package dev.nexcut.studio

import android.content.Intent
import android.os.Looper
import androidx.core.net.toUri
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileNotFoundException
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class StudioStateTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private lateinit var state: StudioState

    @Before fun setUp() {
        app.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
        File(app.filesDir, "projects").deleteRecursively()
        File(app.filesDir, "edit.v1").delete()
        File(app.filesDir, "recovery.v1").delete()
        state = StudioState(app)
    }

    @After fun tearDown() {
        File(app.filesDir, "projects").deleteRecursively()
        File(app.filesDir, "edit.v1").delete()
        File(app.filesDir, "recovery.v1").delete()
    }

    private fun drainMain() {
        val deadline = System.currentTimeMillis() + 5_000
        while (state.busy && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test fun clearTemporaryRefusesWhileBusyAndCleansWhenIdle() {
        val tempFile = File(app.cacheDir, "stale-render.mp4").apply { writeBytes(ByteArray(128)) }
        val keptPreview = File(app.cacheDir, "preview.mp4").apply { writeBytes(ByteArray(64)) }
        state.preview = keptPreview

        assertTrue(state.busy)
        assertNull("clearTemporary must refuse while busy", state.clearTemporary())
        assertTrue(tempFile.exists())
        assertTrue(keptPreview.exists())

        state.busy = false
        val freed = state.clearTemporary()
        assertEquals(128L, freed)
        assertFalse(tempFile.exists())
        assertTrue("Finished preview waiting for review must be kept", keptPreview.exists())
    }

    @Test fun cancelRenderStopsInFlightPrepareBeforeRenderStarts() {
        state.busy = false
        val started = CountDownLatch(1)
        val allowFinish = CountDownLatch(1)

        state.inspectMode = { _, _, _ ->
            started.countDown()
            allowFinish.await(5, TimeUnit.SECONDS)
            VideoMode(1080, 1920, "video/avc", 8_000_000, 30.0, 30.0, true)
        }

        state.prepare(Edit("content://video/1", 10_000), ExportSettings(1080, 30, false, 60))
        assertTrue("inspectMode should begin running on IO", started.await(5, TimeUnit.SECONDS))
        assertTrue(state.busy)
        assertNotNull(state.prepareJob)
        assertNull("clearTemporary must refuse while prepareJob is active", state.clearTemporary())

        state.cancelRender()
        allowFinish.countDown()
        drainMain()

        assertNull("Render must never start after cancelRender during prepare", state.job)
        assertNull(state.prepareJob)
        assertFalse(state.busy)
        assertEquals("Render cancelled", state.message)
    }

    @Test fun prepareReportsMissingAndPermissionDeniedSourcesClearly() {
        state.busy = false
        state.inspectMode = { _, _, _ -> throw FileNotFoundException("deleted") }
        state.prepare(Edit("content://video/deleted", 10_000), ExportSettings(1080, 30, false, 60))
        drainMain()
        assertTrue(state.missingSource)
        assertTrue(state.message.contains("missing", ignoreCase = true))

        state.missingSource = false
        state.inspectMode = { _, _, _ -> throw SecurityException("revoked") }
        state.prepare(Edit("content://video/revoked", 10_000), ExportSettings(1080, 30, false, 60))
        drainMain()
        assertTrue(state.missingSource)
        assertTrue(state.message.contains("expired", ignoreCase = true))

        state.inspectMode = { _, _, _ -> throw IllegalArgumentException("4K at 60 fps isn't supported by this device's H.264 hardware encoder.") }
        state.prepare(Edit("content://video/4k", 10_000), ExportSettings(2160, 60, false, 70))
        drainMain()
        assertEquals("4K at 60 fps isn't supported by this device's H.264 hardware encoder.", state.message)
    }

    @Test fun autosaveRecoveryAndRelinkHandleMissingSources() {
        val id = UUID.randomUUID().toString()
        val missingUri = "content://media/external/video/gone"
        val replacementUri = "content://media/external/video/new"
        val files = EditorFiles(app) { uri, _ ->
            when (uri.toString()) {
                missingUri -> throw FileNotFoundException("gone")
                replacementUri -> 20_000L
                else -> throw SecurityException("denied")
            }
        }

        val edit = Edit(missingUri, 15_000L, title = "Recovered")
        assertTrue(state.autosave(files, id, edit))
        assertNull("Successful autosave clears temporary recovery file", files.readRecovery())
        assertEquals(edit, files.projects.latestValid(id)?.edit)

        // Simulate crash before Drafts commit: recovery.v1 wins over older saved revisions
        val unsavedCrashEdit = edit.copy(title = "Unsaved Before Crash")
        files.saveRecovery(id, unsavedCrashEdit)
        val recovered = state.recoverDraft(files)
        assertNotNull(recovered)
        assertEquals(id, recovered!!.first)
        assertEquals("Unsaved Before Crash", recovered.second.title)

        // Check missing source detection and relinking
        val check = state.verifySources(files, edit)
        assertEquals(SourceStatus.Missing, check?.video)
        assertTrue(state.missingSource)

        app.contentResolver.takePersistableUriPermission(replacementUri.toUri(), Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val relink = state.relink(files, id, replacementUri.toUri())
        assertTrue(relink is RelinkResult.Linked)
        assertFalse(state.missingSource)
        assertEquals(replacementUri, state.edit?.source)
        assertEquals("Video linked again", state.message)
    }
}
