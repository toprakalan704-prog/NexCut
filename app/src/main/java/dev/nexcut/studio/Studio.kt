@file:Suppress("UnsafeOptInUsageError")
package dev.nexcut.studio

import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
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
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import java.io.File
import kotlinx.coroutines.*

class Studio : ComponentActivity() {
    private val draft by lazy { AtomicFile(File(filesDir,"edit.v1")) }

    private fun save(edit: Edit) {
        val stream = draft.startWrite()
        try {
            stream.write(edit.encode().toByteArray())
            draft.finishWrite(stream)
        } catch (e: Exception) {
            draft.failWrite(stream)
            throw e
        }
    }

    private fun inspect(uri: Uri, video: Boolean): Long {
        require(uri.scheme == "content")
        val meta = MediaMetadataRetriever()
        try {
            meta.setDataSource(this,uri)
            val key = if (video) MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO
                      else MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO
            require(meta.extractMetadata(key) == "yes")
            val duration = requireNotNull(meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull())
            require(duration > 0)
            contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)
            return duration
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
        // Save edit decisions only. Recreate players and render jobs after rotation.
        var session by rememberSaveable { mutableStateOf<String?>(null) }
        var edit by remember { mutableStateOf(session?.let { runCatching { Edit.decode(it) }.getOrNull() }) }
        var message by remember { mutableStateOf("Opening draft…") }
        var busy by remember { mutableStateOf(true) }
        var job by remember { mutableStateOf<Render?>(null) }
        var progress by remember { mutableStateOf<Int?>(null) }
        var preview by remember { mutableStateOf<File?>(null) }
        val player = remember { ExoPlayer.Builder(this).build() }
        val enabled = !busy && job == null
        fun reset() {
            player.stop()
            player.clearMediaItems()
            preview?.delete()
            preview = null
        }
        fun change(value: Edit) {
            reset()
            edit = value
            session = value.encode()
            message = "Unsaved changes"
        }
        LaunchedEffect(Unit) {
            runCatching {
                withContext(Dispatchers.IO) {
                    cacheDir.listFiles()?.filter { it.name.startsWith("render-") }?.forEach { it.delete() }
                    try {
                        edit ?: Edit.decode(draft.readFully().decodeToString())
                    } catch (missing: java.io.FileNotFoundException) {
                        if (draft.baseFile.exists()) throw missing
                        null
                    }
                }
            }.onSuccess {
                edit = it
                message = if (it == null) "Choose a video you have permission to edit." else if (session != null) "Edits restored. Save your draft to keep them." else "Draft opened"
            }.onFailure { message = "Draft unreadable. Saving a new draft will replace it." }
            busy = false
        }
        DisposableEffect(Unit) {
            val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) player.pause()
            }
            lifecycle.addObserver(observer)
            onDispose {
                lifecycle.removeObserver(observer)
                job?.cancel()
                player.release()
                preview?.delete()
            }
        }
        LaunchedEffect(job) {
            while (job != null) {
                progress = job?.progress()
                delay(300)
            }
        }
        fun pick(uri: Uri?, video: Boolean) {
            if (uri == null) return
            busy = true
            scope.launch {
                try {
                    val length = withContext(Dispatchers.IO) { inspect(uri,video) }
                    change(if (video) Edit(uri.toString(),length) else requireNotNull(edit).copy(audio=uri.toString()))
                } catch (_: Exception) { message = "Cannot open this file. Choose a supported local file with persistent access." }
                finally { busy = false }
            }
        }
        val video = rememberLauncherForActivityResult(OpenDocument()) { pick(it,true) }
        val music = rememberLauncherForActivityResult(OpenDocument()) { pick(it,false) }
        val export = rememberLauncherForActivityResult(CreateDocument("video/mp4")) { uri ->
            val file = preview
            if (uri != null && edit?.permitsOutput(uri.toString()) != true) {
                message = "Choose a new local file, separate from the video and music."
                return@rememberLauncherForActivityResult
            }
            if (uri != null && file != null) {
                busy = true
                scope.launch {
                    message = try {
                        withContext(Dispatchers.IO) {
                            requireNotNull(contentResolver.openOutputStream(uri,"w")).use { out ->
                                file.inputStream().use { input -> check(input.copyTo(out) == file.length()) }
                            }
                        }
                        "MP4 saved"
                    } catch (_: Exception) { "Save failed. Check storage and remove any partial copy." }
                    busy = false
                }
            } else if (uri != null) message = "Preview expired. Render again."
        }
        Column(Modifier.safeDrawingPadding().widthIn(max=760.dp).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text(androidx.compose.ui.res.stringResource(R.string.app_name),style=MaterialTheme.typography.headlineMedium)
            Text(message, color=MaterialTheme.colorScheme.primary)
            OutlinedButton({ video.launch(arrayOf("video/*")) },enabled=enabled) {
                Text(if (edit==null) "Open video" else "Replace video and edits")
            }
            edit?.let { e ->
                if (preview != null) AndroidView(factory={ PlayerView(it).also { v -> v.player=player } },
                    modifier=Modifier.fillMaxWidth().aspectRatio(16f/9))
                Text("Trim   %.2f – %.2f s    •    %.2f s".format(e.start/1000.0,e.end/1000.0,e.length/1000.0))
                RangeSlider(value=e.start.toFloat()..e.end.toFloat(),onValueChange={
                    val a=it.start.toLong()
                    val b=it.endInclusive.toLong().coerceAtMost(e.duration)
                    if (b>a) change(e.copy(start=a,end=b))
                },valueRange=0f..e.duration.toFloat(),enabled=enabled)
                OutlinedTextField(e.title,{ if (it.length<=120) change(e.copy(title=it)) },
                    label={ Text("Centered title") },enabled=enabled,modifier=Modifier.fillMaxWidth())
                Row(verticalAlignment=Alignment.CenterVertically) {
                    OutlinedButton({ music.launch(arrayOf("audio/*")) },enabled=enabled) {
                        Text(if(e.audio==null) "Add music" else "Replace music")
                    }
                    if(e.audio!=null) TextButton({ change(e.copy(audio=null)) },enabled=enabled) { Text("Remove") }
                }
                if(e.audio!=null) Text("Music loops over the original sound. Check levels in preview.")
                OutlinedButton({
                    busy=true
                    scope.launch {
                        message=try {
                            withContext(Dispatchers.IO) { save(e) }
                            session = null
                            "Draft saved on this device"
                        } catch (_: Exception) { "Draft save failed. Check storage." }
                        busy=false
                    }
                },enabled=enabled) { Text("Save draft") }
                if(job!=null) {
                    progress?.let { LinearProgressIndicator(progress={it/100f}) } ?: LinearProgressIndicator()
                    Button({ job?.cancel(); job=null; message="Render cancelled" }) { Text("Cancel render") }
                } else if(preview==null) {
                    Button({
                        progress=null
                        message="Rendering preview…"
                        val file=File(cacheDir,"render-${System.nanoTime()}.mp4")
                        try {
                            job=Render(this@Studio,file) { error ->
                                job=null
                                if(error==null) {
                                    preview=file
                                    player.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
                                    player.prepare()
                                    message="Preview ready. Review before saving."
                                } else message="Render failed ($error). Check access, codec and free space."
                            }
                            job?.start(e)
                        } catch (_: Exception) {
                            job?.cancel()
                            job=null
                            message="Could not start render. Check the selected files."
                        }
                    },enabled=enabled) { Text("Render preview") }
                } else Button({ export.launch("NexCut.mp4") },enabled=enabled) { Text("Save MP4") }
            }
        }
    }
}
