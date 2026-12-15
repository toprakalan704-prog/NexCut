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
    var progress by mutableStateOf<Int?>(null)
    var preview by mutableStateOf<File?>(null)
    var transientUri by mutableStateOf(false)

    fun clearPreview() {
        preview?.delete()
        preview = null
    }

    private var stopHeat: (() -> Unit)? = null
    private fun detachHeat() { stopHeat?.invoke(); stopHeat = null }

    fun prepare(target: Edit, size: Int, hevc: Boolean, quality: Int) {
        if (busy || job != null) return
        busy = true
        message = "Checking encoders and free space…"
        scope.launch {
            try {
                val app = getApplication<Application>()
                val mode = withContext(Dispatchers.IO) { VideoMode.inspect(app, target, size, hevc, quality) }
                startRender(target, mode)
            } catch (_: Exception) {
                message = "Cannot confirm this mode. Check free space and media access or try a smaller H.264 preset."
            } finally { busy = false }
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
        detachHeat()
        job?.cancel()
        job = null
        progress = null
        message = "Render cancelled"
    }

    override fun onCleared() {
        detachHeat()
        scope.cancel()
        job?.cancel()
        job = null
        clearPreview()
    }
}
