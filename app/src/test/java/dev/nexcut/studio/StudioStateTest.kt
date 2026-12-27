package dev.nexcut.studio

import android.os.Looper
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class StudioStateTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private lateinit var state: StudioState

    @Before fun setUp() {
        app.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
        state = StudioState(app)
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

        val deadline = System.currentTimeMillis() + 5_000
        while (state.busy && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        shadowOf(Looper.getMainLooper()).idle()

        assertNull("Render must never start after cancelRender during prepare", state.job)
        assertNull(state.prepareJob)
        assertFalse(state.busy)
        assertEquals("Render cancelled", state.message)
    }
}
