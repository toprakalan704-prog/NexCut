package dev.nexcut.studio

import android.app.Application
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import kotlinx.coroutines.*
import java.io.File

class StudioState(app: Application) : AndroidViewModel(app) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val history = EditHistory()
    var initialized = false
    var edit by mutableStateOf<Edit?>(null)
    var message by mutableStateOf("Opening draft…")
    var busy by mutableStateOf(true)
    var job by mutableStateOf<Render?>(null)
    internal var prepareJob: Job? = null
    internal var inspectMode: (Application, Edit, ExportSettings) -> VideoMode = VideoMode::inspect
    var progress by mutableStateOf<Int?>(null)
    var preview by mutableStateOf<File?>(null)
    var transientUri by mutableStateOf(false)

    /**
     * Frees temporary export files. Refuses (null) while a render or check is running; a finished
     * render waiting for review is kept. Projects and original media are never in this folder.
     */
    fun clearTemporary(): Long? {
        if (busy || job != null || prepareJob?.isActive == true) return null
        return clearTemporary(getApplication<Application>().cacheDir, preview)
    }

    fun clearPreview() {
        preview?.delete()
        preview = null
    }

    private var stopHeat: (() -> Unit)? = null
    private fun detachHeat() { stopHeat?.invoke(); stopHeat = null }

    fun prepare(target: Edit, settings: ExportSettings) {
        if (busy || job != null || prepareJob?.isActive == true) return
        busy = true
        message = "Checking encoders and free space…"
        prepareJob = scope.launch {
            val current = coroutineContext[Job]
            try {
                val app = getApplication<Application>()
                val mode = withContext(Dispatchers.IO) { inspectMode(app, target, settings) }
                ensureActive()
                startRender(target, mode)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                message = "This phone can't confirm that combination. Check free space, or pick the recommended settings."
            } finally {
                if (prepareJob === current) prepareJob = null
                busy = false
            }
        }
    }
    private fun startRender(target: Edit, mode: VideoMode) {
        if (job != null) return
        clearPreview()
        progress = null
        message = "Rendering preview…"
        val app = getApplication<Application>()
        val file = File(app.cacheDir, "render-${System.nanoTime()}.mp4")
        try {
            val active = Render(app, file, mode) { error ->
                detachHeat()
                job = null
                progress = null
                if (error == null) {
                    busy = true
                    message = "Checking video and audio…"
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) { mode.verify(file, target) }
                            preview = file
                            message = "Preview ready. Review before saving."
                        } catch (cancelled: CancellationException) {
                            file.delete()
                            throw cancelled
                        } catch (_: Exception) {
                            file.delete()
                            message = "Output verification failed. Try another mode."
                        } finally { busy = false }
                    }
                } else {
                    message = "Render failed ($error). Check access, codec and free space."
                }
            }
            job = active
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                stopHeat = watchHeat(app) { status ->
                    if (job === active && status >= 4) {
                        cancelRender()
                        message = "Export stopped to cool down. Try again later."
                    } else if (job === active && status >= 3) message = "Device hot. Consider cancelling."
                }
            }
            active.start(target)
            scope.launch {
                while (job === active) {
                    progress = active.progress()
                    delay(300)
                }
            }
        } catch (_: Exception) {
            detachHeat()
            job?.cancel()
            job = null
            progress = null
            file.delete()
            message = "Could not start render. Check the selected files."
        }
    }

    fun cancelRender() {
        prepareJob?.cancel()
        prepareJob = null
        detachHeat()
        job?.cancel()
        job = null
        progress = null
        message = "Render cancelled"
    }

    override fun onCleared() {
        prepareJob?.cancel()
        prepareJob = null
        detachHeat()
        scope.cancel()
        job?.cancel()
        job = null
        clearPreview()
    }
}
