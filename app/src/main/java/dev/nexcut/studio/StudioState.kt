package dev.nexcut.studio

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import kotlinx.coroutines.*
import java.io.File
import java.io.FileNotFoundException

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
    var missingSource by mutableStateOf(false)
    internal var sourceCheck by mutableStateOf<SourceCheckResult?>(null)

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

    internal fun verifySources(files: EditorFiles, target: Edit? = edit): SourceCheckResult? {
        if (target == null) {
            sourceCheck = null
            missingSource = false
            return null
        }
        val result = files.checkSources(target)
        sourceCheck = result
        missingSource = !result.allAvailable
        if (result.video != SourceStatus.Available) {
            message = when (result.video) {
                SourceStatus.PermissionDenied -> "Video access expired. Choose the video again to relink."
                SourceStatus.Missing -> "Source video is missing. Choose the video again to relink."
                SourceStatus.Invalid -> "Source video cannot be read. Choose the video again."
                SourceStatus.Available -> message
            }
        } else if (result.audio != null && result.audio != SourceStatus.Available) {
            message = "Music file is missing or unreadable. Replace or remove it in Audio."
        }
        return result
    }

    internal fun recoverDraft(files: EditorFiles): Pair<String, Edit>? {
        files.readRecovery()?.let { return it }
        val legacy = runCatching { files.readSavedDraft() }.getOrNull()
        val latest = files.projects.latestValidProject()
        if (latest != null && latest.edit != null) return latest.id to latest.edit!!
        if (legacy != null) return java.util.UUID.nameUUIDFromBytes("legacy.v1".toByteArray()).toString() to legacy
        return null
    }

    internal fun autosave(files: EditorFiles, projectId: String, target: Edit): Boolean {
        if (transientUri) return false
        return try {
            files.saveRecovery(projectId, target)
            files.projects.save(projectId, target)
            files.clearRecovery()
            true
        } catch (_: Exception) {
            false
        }
    }

    internal fun relink(files: EditorFiles, projectId: String, uri: Uri): RelinkResult {
        val result = files.relinkProject(projectId, uri)
        when (result) {
            is RelinkResult.Linked -> {
                clearPreview()
                history.clear()
                transientUri = false
                missingSource = false
                sourceCheck = SourceCheckResult(SourceStatus.Available, result.edit.audio?.let { SourceStatus.Available }, result.edit.duration)
                edit = result.edit
                message = "Video linked again"
            }
            RelinkResult.PermissionNotPersisted ->
                message = "Cannot keep access to that file. Pick one from your device storage."
            is RelinkResult.TooShort ->
                message = "That video is too short (${clockTime(result.actualMs)}). Need at least ${clockTime(result.neededMs)}."
            RelinkResult.ProjectNotFound, RelinkResult.Unreadable ->
                message = "Cannot open that video. Check access and try again."
        }
        return result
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
                missingSource = false
                startRender(target, mode)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: FileNotFoundException) {
                missingSource = true
                message = "Source video file is missing. Choose the video again to relink."
            } catch (_: SecurityException) {
                missingSource = true
                message = "Permission to read the video expired. Choose the video again to relink."
            } catch (e: IllegalArgumentException) {
                message = e.message?.takeIf { it.isNotBlank() }
                    ?: "This phone can't confirm that combination. Check free space, or pick the recommended settings."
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
