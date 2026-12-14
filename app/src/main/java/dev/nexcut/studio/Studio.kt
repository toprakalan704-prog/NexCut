@file:Suppress("UnsafeOptInUsageError")
package dev.nexcut.studio

import android.app.Application
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.util.AtomicFile
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import java.io.File
import java.util.Locale
import kotlinx.coroutines.*

class StudioState(app: Application) : AndroidViewModel(app) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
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

    fun startRender(target: Edit) {
        if (job != null) return
        clearPreview()
        progress = null
        message = "Rendering preview…"
        val app = getApplication<Application>()
        val file = File(app.cacheDir, "render-${System.nanoTime()}.mp4")
        try {
            val active = Render(app, file) { error ->
                job = null
                progress = null
                if (error == null) {
                    preview = file
                    message = "Preview ready. Review before saving."
                } else {
                    message = "Render failed ($error). Check access, codec and free space."
                }
            }
            job = active
            active.start(target)
            scope.launch {
                while (job === active) {
                    progress = active.progress()
                    delay(300)
                }
            }
        } catch (_: Exception) {
            job?.cancel()
            job = null
            progress = null
            file.delete()
            message = "Could not start render. Check the selected files."
        }
    }

    fun cancelRender() {
        job?.cancel()
        job = null
        progress = null
        message = "Render cancelled"
    }

    override fun onCleared() {
        scope.cancel()
        job?.cancel()
        job = null
        clearPreview()
    }
}

class Studio : ComponentActivity() {
    private val draft by lazy { AtomicFile(File(filesDir,"edit.v1")) }
    private val state by lazy { ViewModelProvider(this)[StudioState::class.java] }

    private fun readSavedDraft(): Edit? =
        try {
            Edit.decode(draft.readFully().decodeToString())
        } catch (missing: java.io.FileNotFoundException) {
            if (draft.baseFile.exists()) throw missing
            null
        }

    private fun pruneGrants(active: Edit?, saved: Edit? = runCatching { readSavedDraft() }.getOrNull()) {
        val keep = buildSet {
            active?.let { add(it.source); it.audio?.let(::add) }
            saved?.let { add(it.source); it.audio?.let(::add) }
        }
        for (perm in contentResolver.persistedUriPermissions) {
            if (perm.isReadPermission && perm.uri.toString() !in keep) {
                runCatching {
                    contentResolver.releasePersistableUriPermission(perm.uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
        }
    }

    private fun save(edit: Edit) {
        val stream = draft.startWrite()
        try {
            stream.write(edit.encode().toByteArray())
            draft.finishWrite(stream)
            pruneGrants(edit, edit)
        } catch (e: Exception) {
            draft.failWrite(stream)
            throw e
        }
    }

    private fun discardSafOutput(uri: Uri) {
        runCatching { DocumentsContract.deleteDocument(contentResolver, uri) }
    }

    private fun inspect(uri: Uri, video: Boolean): Pair<Long, Boolean> {
        require(uri.scheme == "content")
        val meta = MediaMetadataRetriever()
        try {
            meta.setDataSource(this,uri)
            val key = if (video) MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO
                      else MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO
            require(meta.extractMetadata(key) == "yes")
            val duration = requireNotNull(meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull())
            require(duration > 0)
            val persisted = runCatching {
                contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)
                true
            }.getOrDefault(false)
            return duration to persisted
        } finally { meta.release() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                Surface(Modifier.fillMaxSize()) { Editor() }
            }
        }
    }

    @Composable
    private fun Editor() {
        val scope = rememberCoroutineScope()
        var session by rememberSaveable { mutableStateOf<String?>(null) }
        var confirmReplace by rememberSaveable { mutableStateOf(false) }
        val player = remember { ExoPlayer.Builder(this).build() }
        val enabled = !state.busy && state.job == null
        var loadedUri by remember { mutableStateOf<String?>(null) }

        fun bindSourceOrPreview(current: Edit?, rendered: File?) {
            val targetUri = rendered?.let { Uri.fromFile(it).toString() } ?: current?.source
            if (targetUri == null) {
                player.stop()
                player.clearMediaItems()
                loadedUri = null
            } else if (loadedUri != targetUri) {
                loadedUri = targetUri
                player.setMediaItem(MediaItem.fromUri(targetUri))
                player.prepare()
            }
        }

        fun change(value: Edit, seekMs: Long? = null) {
            state.clearPreview()
            state.edit = value
            session = value.encode()
            state.message = if (state.transientUri) "Unsaved session edit (temporary file grant)" else "Unsaved changes"
            bindSourceOrPreview(value, null)
            if (seekMs != null) player.seekTo(seekMs)
        }

        LaunchedEffect(Unit) {
            if (!state.initialized) {
                state.initialized = true
                val restored = session?.let { runCatching { Edit.decode(it) }.getOrNull() }
                runCatching {
                    withContext(Dispatchers.IO) {
                        cacheDir.listFiles()?.filter { it.name.startsWith("render-") }?.forEach { it.delete() }
                        restored ?: readSavedDraft()
                    }
                }.onSuccess {
                    state.edit = it
                    state.message = if (it == null) "Choose a video you have permission to edit."
                    else if (session != null) "Edits restored. Save your draft to keep them."
                    else "Draft opened"
                }.onFailure { state.message = "Draft unreadable. Saving a new draft will replace it." }
                state.busy = false
            }
            bindSourceOrPreview(state.edit, state.preview)
        }

        LaunchedEffect(state.preview, state.edit?.source) {
            bindSourceOrPreview(state.edit, state.preview)
        }

        DisposableEffect(Unit) {
            val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) player.pause()
            }
            lifecycle.addObserver(observer)
            onDispose {
                lifecycle.removeObserver(observer)
                player.release()
            }
        }

        fun pick(uri: Uri?, video: Boolean) {
            if (uri == null) return
            state.busy = true
            scope.launch {
                try {
                    val (length, persisted) = withContext(Dispatchers.IO) { inspect(uri,video) }
                    val next = if (video) Edit(uri.toString(),length) else requireNotNull(state.edit).copy(audio=uri.toString())
                    state.transientUri = if (video) !persisted else (state.transientUri || !persisted)
                    withContext(Dispatchers.IO) { pruneGrants(next) }
                    change(next)
                    if (!persisted) state.message = "File opened for this session only (provider did not grant persistent draft access)."
                } catch (_: Exception) { state.message = "Cannot open this file. Choose a supported local video or audio file." }
                finally { state.busy = false }
            }
        }
        val video = rememberLauncherForActivityResult(OpenDocument()) { pick(it,true) }
        val music = rememberLauncherForActivityResult(OpenDocument()) { pick(it,false) }
        val export = rememberLauncherForActivityResult(CreateDocument("video/mp4")) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            if (state.edit?.permitsOutput(uri.toString()) != true) {
                state.message = "Choose a new local file, separate from the video and music."
                return@rememberLauncherForActivityResult
            }
            val file = state.preview
            if (file != null && file.exists()) {
                state.busy = true
                scope.launch {
                    state.message = try {
                        withContext(Dispatchers.IO) {
                            requireNotNull(contentResolver.openOutputStream(uri,"w")).use { out ->
                                file.inputStream().use { input -> check(input.copyTo(out) == file.length()) }
                            }
                        }
                        "MP4 saved"
                    } catch (_: Exception) {
                        withContext(Dispatchers.IO) { discardSafOutput(uri) }
                        "Save failed. Incomplete output removed; check free storage."
                    }
                    state.busy = false
                }
            } else {
                scope.launch(Dispatchers.IO) { discardSafOutput(uri) }
                state.message = "Preview expired. Empty file removed; render again."
            }
        }

        if (confirmReplace) {
            AlertDialog(
                onDismissRequest = { confirmReplace = false },
                title = { Text("Replace current edit?") },
                text = { Text("Choosing another video discards unsaved trim, title and audio settings in this session.") },
                confirmButton = {
                    TextButton({ confirmReplace = false; video.launch(arrayOf("video/*")) }) { Text("Replace") }
                },
                dismissButton = {
                    TextButton({ confirmReplace = false }) { Text("Cancel") }
                }
            )
        }

        Column(Modifier.safeDrawingPadding().widthIn(max=760.dp).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text(androidx.compose.ui.res.stringResource(R.string.app_name),style=MaterialTheme.typography.headlineMedium)
            Text(state.message, color=MaterialTheme.colorScheme.primary)
            OutlinedButton({
                if (state.edit == null) video.launch(arrayOf("video/*")) else confirmReplace = true
            },enabled=enabled) {
                Text(if (state.edit==null) "Open video" else "Replace video and edits")
            }
            state.edit?.let { e ->
                AndroidView(
                    factory={ PlayerView(it).also { v -> v.player=player } },
                    update={ v -> v.player=player },
                    modifier=Modifier.fillMaxWidth().aspectRatio(16f/9)
                )
                Text(if (state.preview != null) "Previewing rendered MP4" else "Source scrub preview · render to audition title & music")
                Text(String.format(Locale.US, "Trim   %.2f – %.2f s    •    %.2f s", e.start/1000.0, e.end/1000.0, e.length/1000.0))
                RangeSlider(value=e.start.toFloat()..e.end.toFloat(),onValueChange={
                    val a=it.start.toLong()
                    val b=it.endInclusive.toLong().coerceAtMost(e.duration)
                    if (b>a) {
                        val seek = if (a != e.start) a else b
                        change(e.copy(start=a,end=b), seekMs=seek)
                    }
                },valueRange=0f..e.duration.toFloat(),enabled=enabled)
                OutlinedTextField(e.title,{ if (it.length<=120) change(e.copy(title=it)) },
                    label={ Text("Centered title") },enabled=enabled,modifier=Modifier.fillMaxWidth())
                Row(verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    OutlinedButton({ music.launch(arrayOf("audio/*")) },enabled=enabled) {
                        Text(if(e.audio==null) "Add music" else "Replace music")
                    }
                    if(e.audio!=null) TextButton({ change(e.copy(audio=null)) },enabled=enabled) { Text("Remove") }
                }
                if(e.audio!=null) {
                    Text("Original video audio · ${e.videoGain}%")
                    Slider(
                        value = e.videoGain.toFloat(),
                        onValueChange = { change(e.copy(videoGain = it.toInt().coerceIn(0, 100))) },
                        valueRange = 0f..100f,
                        enabled = enabled
                    )
                    Text("Looped music level · ${e.audioGain}%")
                    Slider(
                        value = e.audioGain.toFloat(),
                        onValueChange = { change(e.copy(audioGain = it.toInt().coerceIn(0, 100))) },
                        valueRange = 0f..100f,
                        enabled = enabled
                    )
                }
                OutlinedButton({
                    state.busy=true
                    scope.launch {
                        state.message=try {
                            withContext(Dispatchers.IO) { save(e) }
                            session = null
                            if (state.transientUri) "Draft saved (temporary provider may require re-selecting media after reboot)"
                            else "Draft saved on this device"
                        } catch (_: Exception) { "Draft save failed. Check storage." }
                        state.busy=false
                    }
                },enabled=enabled) { Text("Save draft") }
                if(state.job!=null) {
                    val pct = state.progress
                    if (pct != null) {
                        LinearProgressIndicator(progress={pct/100f}, modifier=Modifier.fillMaxWidth())
                        Text("Rendering… $pct%")
                    } else {
                        LinearProgressIndicator(modifier=Modifier.fillMaxWidth())
                    }
                    Button({ state.cancelRender() }) { Text("Cancel render") }
                } else if(state.preview==null) {
                    Button({ player.pause(); state.startRender(e) },enabled=enabled) { Text("Render preview") }
                } else Button({ export.launch("NexCut.mp4") },enabled=enabled) { Text("Save MP4") }
            }
        }
    }
}
