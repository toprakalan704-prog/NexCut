@file:Suppress("UnsafeOptInUsageError")
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package dev.nexcut.studio

import android.net.Uri
import androidx.core.net.toUri
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.ViewModelProvider
import androidx.media3.ui.PlayerView
import androidx.media3.common.Player
import dev.nexcut.studio.account.*
import dev.nexcut.studio.editor.*
import dev.nexcut.studio.ui.theme.*
import kotlinx.coroutines.*
import java.util.UUID
import java.io.File

private fun Edit.forMonitor(hidden: Set<Glyph>) =
    if (Glyph.Audio in hidden) copy(audioGain = 0) else this

internal fun dispatchLayerMove(
    edit: Edit?,
    enabled: Boolean,
    hasPreview: Boolean,
    id: String,
    startMs: Long,
    apply: (Edit) -> Unit
) {
    if (enabled && edit != null && !hasPreview) {
        edit.moveLayer(id, startMs)?.let(apply)
    }
}

internal fun dispatchLayerTrim(
    edit: Edit?,
    enabled: Boolean,
    hasPreview: Boolean,
    id: String,
    startMs: Long,
    endMs: Long,
    apply: (Edit) -> Unit
) {
    if (enabled && edit != null && !hasPreview) {
        edit.trimLayer(id, startMs, endMs)?.let(apply)
    }
}

internal fun persistSessionRecovery(
    files: EditorFiles,
    projectId: String,
    snapshot: String,
    transientUri: Boolean
): Edit? {
    if (transientUri) return null
    val decoded = runCatching { Edit.decode(snapshot) }.getOrNull() ?: return null
    try { files.saveRecovery(projectId, decoded) } catch (_: Exception) {}
    return decoded
}

internal fun exportDurationMs(edit: Edit): Long = edit.effectiveLength

@Composable
internal fun EditorScreen(activity: ComponentActivity) {
    val state = remember(activity) { ViewModelProvider(activity)[StudioState::class.java] }
    val files = remember(activity) { EditorFiles(activity) }
    with(files) {
        val scope = rememberCoroutineScope()
        // Export choices survive rotation. fpsPick 0 = keep the source frame rate.
        var size by rememberSaveable { mutableIntStateOf(1080) }
        var quality by rememberSaveable { mutableIntStateOf(60) }
        var hevc by rememberSaveable { mutableStateOf(false) }
        var fpsPick by rememberSaveable { mutableIntStateOf(0) }
        var picked by rememberSaveable { mutableStateOf(false) }
        var session by rememberSaveable { mutableStateOf<String?>(null) }
        var projectId by rememberSaveable { mutableStateOf(UUID.randomUUID().toString()) }
        var library by remember { mutableStateOf<List<Revision>?>(null) }
        // Home lists saved projects; library (above) is the revisions dialog, optionally for one project.
        var home by rememberSaveable { mutableStateOf(false) }
        var homeList by remember { mutableStateOf<List<Revision>?>(null) }
        var revisionsOf by remember { mutableStateOf<String?>(null) }
        var deleting by remember { mutableStateOf<String?>(null) }
        var confirmReplace by rememberSaveable { mutableStateOf(false) }
        var playbackError by remember { mutableStateOf<String?>(null) }
        var showSettings by rememberSaveable { mutableStateOf(false) }
        val cloud by Cloud.state.collectAsState()
        val signedInAgain by Cloud.returned.collectAsState()
        LaunchedEffect(signedInAgain) { if (signedInAgain) { showSettings = true; Cloud.returned.value = false } }
        val updates = remember(activity) { UpdateCheck(activity) }
        var update by remember { mutableStateOf<Update?>(null) }
        LaunchedEffect(updates) { update = updates.check() }
        // A player that failed while drawing can't be used again. A new one takes over at the same position, the way
        // it already does after a rotation, but not endlessly.
        val source = state.edit?.source
        var replaced by remember(source) { mutableIntStateOf(0) }
        val finished = state.preview != null
        val live = remember(source, replaced, finished) { LivePreview(activity, source, finished, { playbackError = it }) { (replaced < 3).also { if (it) replaced++ } } }
        val player = live.video
        val enabled = !state.busy && state.job == null
        LaunchedEffect(live) {
            while (isActive) {
                delay(if (live.scrubbing) 60 else 400)
                live.tick()
            }
        }

        var selected by rememberSaveable { mutableStateOf<Glyph?>(null) }
        var info by rememberSaveable { mutableStateOf(false) }
        var exporting by rememberSaveable { mutableStateOf(false) }
        var aspect by rememberSaveable { mutableFloatStateOf(16f / 9) }
        var relinking by rememberSaveable { mutableStateOf<String?>(null) }
        var pendingCanvas by rememberSaveable { mutableStateOf<Canvas?>(null) }
        var speed by rememberSaveable { mutableFloatStateOf(1f) }
        var hidden by remember(projectId) { mutableStateOf(emptySet<Glyph>()) }
        val history = state.history
        var canUndo by remember { mutableStateOf(history.available) }
        var canRedo by remember { mutableStateOf(history.canRedo) }
        var savedAt by rememberSaveable { mutableLongStateOf(0L) }
        var dirty by rememberSaveable { mutableStateOf(false) }
        fun resetHistory() {
            history.clear()
            canUndo = false
            canRedo = false
            hidden = emptySet()
            selected = null
            savedAt = 0L
            dirty = false
        }
        fun change(value: Edit, record: Boolean = true) {
            if (record) state.edit?.let { history.push(it, value) }
            if (value.audio == null) hidden = hidden - Glyph.Audio
            if (value.title.isBlank()) hidden = hidden - Glyph.Text
            canUndo = history.available
            canRedo = history.canRedo
            dirty = true
            state.clearPreview()
            state.edit = value
            session = value.encode()
            state.message = if (state.transientUri) "Unsaved session edit (temporary file grant)" else "Unsaved changes"
            live.bind(value.forMonitor(hidden), null)
        }

        LaunchedEffect(Unit) {
            if (!state.initialized) {
                state.initialized = true
                val restored = session?.let { runCatching { Edit.decode(it) }.getOrNull() }
                var fromCrashRecovery = false
                runCatching {
                    withContext(Dispatchers.IO) {
                        cacheDir.listFiles()?.filter { it.name.startsWith("render-") }?.forEach { it.delete() }
                        // Keep the v1 file until its independently verified replacement is durable.
                        if (draft.baseFile.exists() || File(filesDir,"edit.v1.bak").exists()) {
                            val legacy = readSavedDraft()
                            if (legacy != null) {
                                val id = UUID.nameUUIDFromBytes("legacy.v1".toByteArray()).toString()
                                if (projects.all().none { it.id == id }) projects.save(id, legacy)
                                if (projects.all().any { it.id == id && it.edit == legacy }) draft.delete()
                            }
                        }
                        fromCrashRecovery = restored == null && readRecovery() != null
                        val recovered = state.recoverDraft(files)
                        if (restored == null && recovered != null) projectId = recovered.first
                        restored ?: recovered?.second
                    }
                }.onSuccess {
                    state.edit = it
                    if (fromCrashRecovery && it != null) {
                        dirty = true
                        session = it.encode()
                    }
                    state.message = if (it == null) "Choose a video you have permission to edit."
                    else if (fromCrashRecovery) "Recovered unsaved draft. Autosaving…"
                    else if (session != null) "Edits restored. Save your draft to keep them."
                    else "Draft opened"
                }.onFailure { state.message = "Draft unreadable. Open Projects to check earlier revisions." }
                state.busy = false
            }
            live.bind(state.edit?.forMonitor(hidden), state.preview)
        }

        LaunchedEffect(session, projectId, state.transientUri) {
            val snapshot = session ?: return@LaunchedEffect
            val id = projectId
            if (state.transientUri) return@LaunchedEffect
            val decoded = withContext(Dispatchers.IO) {
                persistSessionRecovery(files, id, snapshot, transientUri = false)
            } ?: return@LaunchedEffect
            delay(1200)
            try {
                val ok = withContext(Dispatchers.IO) { state.autosave(files, id, decoded) }
                if (ok && session == snapshot && id == projectId) {
                    dirty = false
                    savedAt = System.currentTimeMillis()
                    if (!state.busy && state.job == null) state.message = "Autosaved locally"
                } else if (!ok && session == snapshot && id == projectId) {
                    state.message = "Autosave failed. Check storage and save again."
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { state.message = "Autosave failed. Check storage and save again." }
        }

        LaunchedEffect(live, state.preview, state.edit, hidden) {
            live.bind(state.edit?.forMonitor(hidden), state.preview)
        }

        DisposableEffect(live) {
            val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) live.pause()
            }
            activity.lifecycle.addObserver(observer)
            onDispose {
                activity.lifecycle.removeObserver(observer)
                live.release()
            }
        }

        fun pick(uri: Uri?, video: Boolean) {
            if (uri == null) {
                if (video) pendingCanvas = null
                return
            }
            state.busy = true
            val requestedCanvas = if (video) pendingCanvas else null
            if (video) pendingCanvas = null
            scope.launch {
                try {
                    val (length, persisted) = withContext(Dispatchers.IO) { inspect(uri, video) }
                    val copied = !video && !persisted
                    val pickedUri = if (copied) withContext(Dispatchers.IO) { keepMusic(uri) } else uri
                    val next = if (video) {
                        Edit(uri.toString(), length, canvas = requestedCanvas ?: Canvas.Original)
                    } else requireNotNull(state.edit).copy(audio = pickedUri.toString())
                    val previous = state.edit
                    val previousId = projectId
                    withContext(Dispatchers.IO) {
                        if (video && previous != null && session != null) state.autosave(files, previousId, previous)
                        if (video) pruneGrants(next)
                    }
                    state.transientUri = if (video) !persisted else contentResolver.persistedUriPermissions.none {
                        it.isReadPermission && it.uri.toString() == next.source
                    }
                    if (video) {
                        projectId = UUID.randomUUID().toString()
                        resetHistory()
                    } else hidden = hidden - Glyph.Audio
                    change(next, record = !video)
                    if (video) home = false
                    if (copied) state.message = "Music copied to this device for your project."
                    else if (!persisted) state.message = "File opened for this session only (provider did not grant persistent draft access)."
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { state.message = "Cannot open or copy this file. Check access and storage space." }
                finally { state.busy = false }
            }
        }
        val video = rememberLauncherForActivityResult(OpenDocument()) { pick(it,true) }
        val music = rememberLauncherForActivityResult(OpenDocument()) { pick(it,false) }
        val appendVideo = rememberLauncherForActivityResult(OpenDocument()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            val currentEdit = state.edit ?: return@rememberLauncherForActivityResult
            state.busy = true
            scope.launch {
                try {
                    val (length, _) = withContext(Dispatchers.IO) { inspect(uri, true) }
                    val appended = currentEdit.appendClip(uri.toString(), length)
                    if (appended != null) {
                        change(appended)
                        state.message = "Clip added to timeline"
                    } else {
                        state.message = "Maximum clip limit reached."
                    }
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { state.message = "Cannot append this video. Check access." }
                finally { state.busy = false }
            }
        }
        // Points a project at its video again after the file moved or the project came back from a backup.
        val relink = rememberLauncherForActivityResult(OpenDocument()) { uri ->
            val id = relinking
            relinking = null
            if (uri == null || id == null) return@rememberLauncherForActivityResult
            state.busy = true
            scope.launch {
                try {
                    val saved = withContext(Dispatchers.IO) {
                        val (length, persisted) = inspect(uri, true)
                        val old = projects.all().firstOrNull { it.id == id && it.edit != null }?.edit
                        val next = if (persisted) old?.relink(uri.toString(), length) else null
                        next?.also { projects.save(id, it) }
                    }
                    if (saved == null) state.message = "Cannot use that video. Pick one from your files that is at least as long as this project's clips."
                    else {
                        homeList = withContext(Dispatchers.IO) { projects.all() }
                        if (id == projectId) {
                            state.clearPreview(); resetHistory(); state.transientUri = false
                            state.edit = saved; session = null
                        }
                        state.message = "Video linked again"
                    }
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { state.message = "Cannot open that video. Check access and try again." }
                finally { state.busy = false }
            }
        }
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
                    var writing = false
                    state.message = try {
                        val ok = withContext(Dispatchers.IO) {
                            if (projects.all().any { it.edit?.permitsOutput(uri.toString()) == false })
                                return@withContext false
                            writing = true
                            requireNotNull(contentResolver.openOutputStream(uri,"w")).use { out ->
                                file.inputStream().use { input -> check(input.copyTo(out) == file.length()) }
                            }
                            true
                        }
                        if (ok) "MP4 saved" else "Choose a separate output file."
                    } catch (_: Exception) {
                        if (writing) withContext(Dispatchers.IO) { discardSafOutput(uri) }
                        "Save failed. Check the destination and free space."
                    }
                    state.busy = false
                }
            } else {
                scope.launch(Dispatchers.IO) { discardSafOutput(uri) }
                state.message = "Preview expired. Empty file removed; render again."
            }
        }

        fun libraryAction(dialog: Boolean = true, action: () -> Unit) {
            state.busy = true
            scope.launch {
                try {
                    val list = withContext(Dispatchers.IO) { action(); projects.all() }
                    homeList = list
                    if (dialog || library != null) library = list
                } catch (_: Exception) { state.message = "Cannot update local projects. Check free space." }
                finally { state.busy = false }
            }
        }
        library?.let { entries ->
            val only = revisionsOf
            AlertDialog(onDismissRequest = { library = null; revisionsOf = null },
                title = { Text(if (only == null) "Local projects" else "Earlier versions") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        if (entries.isEmpty()) Text("No saved projects yet.")
                        entries.filter { only == null || it.id == only }.groupBy { it.id }.forEach { (id, versions) ->
                            val latest = versions.firstNotNullOfOrNull { it.edit }
                            Text(latest?.projectName?.ifBlank { "Untitled" } ?: "Damaged project",
                                style = MaterialTheme.typography.titleMedium)
                            Text("Project " + id.take(8))
                            versions.forEachIndexed { index, revision ->
                                val edit = revision.edit
                                TextButton(enabled = enabled && edit != null, onClick = {
                                    if (edit != null) {
                                        projectId = id
                                        state.transientUri = false
                                        resetHistory()
                                        change(edit, record = false)
                                        dirty = false
                                        session = null
                                        state.message = "Opened saved revision"
                                        library = null
                                        revisionsOf = null
                                        home = false
                                    }
                                }) {
                                    val stamp = java.text.DateFormat.getDateTimeInstance(3, 2).format(java.util.Date(revision.file.lastModified()))
                                    Text((if (edit == null) "Damaged" else if (index == 0) "Open" else "Recover") + " · " + stamp)
                                }
                            }
                            Row {
                                TextButton(enabled = enabled && latest != null, onClick = {
                                    libraryAction { projects.save(UUID.randomUUID().toString(), requireNotNull(latest)) }
                                }) { Text("Duplicate") }
                                TextButton(enabled = enabled, onClick = { deleting = id }) { Text("Delete") }
                            }
                            HorizontalDivider()
                        }
                    }
                }, confirmButton = { TextButton({ library = null; revisionsOf = null }) { Text("Close") } })
        }
        deleting?.let { id ->
            AlertDialog(onDismissRequest = { deleting = null },
                title = { Text("Delete project and revisions?") },
                text = { Text("Original media stays on your device.") },
                confirmButton = { TextButton({
                    deleting = null
                    if (projectId == id) {
                        projectId = UUID.randomUUID().toString()
                        session = null
                        state.clearPreview()
                        state.edit = null
                        resetHistory()
                    }
                    libraryAction(dialog = false) { projects.delete(id); pruneGrants(state.edit) }
                }) { Text("Delete") } },
                dismissButton = { TextButton({ deleting = null }) { Text("Cancel") } })
        }
        if (confirmReplace) {
            AlertDialog(
                onDismissRequest = { confirmReplace = false },
                title = { Text("Replace current edit?") },
                text = { Text("Your current edit will be saved as a local project before the next video opens.") },
                confirmButton = {
                    TextButton({ confirmReplace = false; video.launch(arrayOf("video/*")) }) { Text("Replace") }
                },
                dismissButton = {
                    TextButton({ confirmReplace = false }) { Text("Cancel") }
                }
            )
        }

        val e = state.edit
        var playing by remember { mutableStateOf(false) }
        // The playhead survives rotation and other activity restarts: the new player seeks back
        // once it has loaded the media (or gives up after about five seconds).
        var resumeAt by rememberSaveable { mutableLongStateOf(0L) }
        val clock = remember { mutableLongStateOf(resumeAt) }
        val position: () -> Long = remember { { clock.longValue } }
        var positionOf by rememberSaveable { mutableStateOf<String?>(null) }
        LaunchedEffect(player) {
            // Another video starts at its beginning.
            if (source != null && source != positionOf) {
                if (positionOf != null) { resumeAt = 0; clock.longValue = 0 }
                positionOf = source
            }
            var waiting = if (resumeAt > 0) 50 else 0
            while (isActive) {
                if (waiting > 0) {
                    waiting--
                    if (player.duration > 0) { live.seekTo(resumeAt.coerceAtMost(player.duration - 1)); waiting = 0 }
                    delay(100)
                    continue
                }
                playing = player.isPlaying
                live.aspect?.let { aspect = it }
                clock.longValue = player.currentPosition.coerceAtLeast(0)
                resumeAt = clock.longValue
                delay(if (playing) 40 else 120)
            }
        }
        LaunchedEffect(speed) { player.setPlaybackSpeed(speed) }
        val frames by produceState<List<android.graphics.Bitmap>>(emptyList(), e?.source, e?.clips) {
            value = emptyList()
            if (e != null) try { value = filmstrip(activity.applicationContext, e) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { value = emptyList() }
        }
        val filterPreviews by produceState<Map<Look, android.graphics.Bitmap>>(emptyMap(), e?.source, e?.clips?.size) {
            value = emptyMap()
            if (e != null) {
                try {
                    val baseFrame = sampleFrame(activity.applicationContext, e, e.length / 4)
                    if (baseFrame != null) {
                        value = withContext(Dispatchers.Default) {
                            Look.entries.associateWith { look -> FilterThumbnails.renderLook(baseFrame, look) }
                        }
                    }
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { value = emptyMap() }
            }
        }
        val wave by produceState<Wave?>(null, e?.audio, e?.length) {
            value = null
            e?.audio?.let { uri ->
                try { value = waveform(activity.applicationContext, uri, e.length) }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { value = null }
            }
        }
        fun showProjects() {
            if (!enabled) return
            live.pause()
            selected = null
            val id = projectId
            val pending = session != null
            libraryAction { if (pending && e != null) state.autosave(files, id, e) }
        }
        fun goHome() {
            if (!enabled) return
            live.pause()
            selected = null
            val id = projectId
            val pending = session != null
            home = true
            libraryAction(dialog = false) { if (pending && e != null) state.autosave(files, id, e) }
        }
        val showHome = e == null || home
        LaunchedEffect(showHome) { if (showHome && homeList == null) libraryAction(dialog = false) {} }
        LaunchedEffect(cloud.restored) { if (cloud.restored > 0) libraryAction(dialog = false) {} }
        BackHandler(home && e != null) { home = false }
        fun showTool(tool: Glyph) {
            if (!enabled || e == null) return
            if (state.preview != null) state.clearPreview()
            selected = if (selected == tool) null else tool
        }
        BackHandler(selected != null) { selected = null }
        val actions = EditorActions(
            projects = ::goHome,
            info = { if (enabled) info = true },
            undo = { state.edit?.let { now -> history.undo(now)?.let { change(it, record = false) } } },
            redo = { state.edit?.let { now -> history.redo(now)?.let { change(it, record = false) } } },
            split = {
                val now = state.edit
                if (enabled && now != null && state.preview == null) {
                    val at = clock.longValue
                    now.split(now.clipAt(at), at)?.let { change(it) }
                }
            },
            delete = {
                val now = state.edit
                if (enabled && now != null && state.preview == null) {
                    now.removeClip(now.clipAt(clock.longValue))?.let { next ->
                        change(next)
                        if (clock.longValue >= next.length) { live.seekTo(next.length - 1); clock.longValue = next.length - 1 }
                    }
                }
            },
            copy = {
                val now = state.edit
                if (enabled && now != null && state.preview == null) now.duplicateClip(now.clipAt(clock.longValue))?.let { change(it) }
            },
            move = { step ->
                val now = state.edit
                if (enabled && now != null && state.preview == null) {
                    val index = now.clipAt(clock.longValue)
                    now.moveClip(index, step)?.let { next ->
                        // Keep the playhead on the clip that moved, at the same frame.
                        val at = next.clipStart(index + step) + clock.longValue - now.clipStart(index)
                        change(next)
                        live.seekTo(at); clock.longValue = at
                    }
                }
            },
            trim = { index, from, to ->
                val now = state.edit
                if (enabled && now != null && state.preview == null) now.trimClip(index, from, to)?.let { change(it) }
            },
            moveLayer = { id, startMs ->
                dispatchLayerMove(state.edit, enabled, state.preview != null, id, startMs) { change(it) }
            },
            trimLayer = { id, startMs, endMs ->
                dispatchLayerTrim(state.edit, enabled, state.preview != null, id, startMs, endMs) { change(it) }
            },
            export = { live.pause(); selected = null; exporting = true },
            add = { if (e == null) video.launch(arrayOf("video/*")) else confirmReplace = true },
            play = {
                if (player.playWhenReady && player.playbackState != Player.STATE_ENDED) live.pause()
                else live.play()
            },
            seek = { live.seekTo(it); clock.longValue = it },
            scrubStart = { live.beginScrub() },
            scrub = { live.scrubTo(it); clock.longValue = it },
            scrubEnd = { live.endScrub(it); clock.longValue = it },
            speed = { showTool(Glyph.Speed) }, fit = { state.edit?.let { if (enabled && state.preview == null) change(it.copy(fillCanvas = !it.fillCanvas)) } },
            layer = { icon ->
                if (enabled) {
                    if (state.preview != null) state.clearPreview()
                    hidden = if (icon in hidden) hidden - icon else hidden + icon
                }
            },
            tool = ::showTool,
            settings = { live.pause(); selected = null; showSettings = true },
            appendClip = {
                if (enabled && state.edit != null && state.preview == null) {
                    live.pause()
                    appendVideo.launch(arrayOf("video/*"))
                }
            },
            toggleBeat = {
                val now = state.edit
                if (enabled && now != null && state.preview == null) {
                    val at = clock.longValue.coerceIn(0L, now.effectiveLength)
                    change(now.copy(beatMarkersMs = BeatDetector.toggleMarker(now.beatMarkersMs, at)))
                }
            },
            deleteLayer = { id ->
                val now = state.edit
                if (enabled && now != null && state.preview == null) {
                    now.removeLayer(id)?.let { change(it) }
                }
            },
            splitLayer = { id ->
                val now = state.edit
                if (enabled && now != null && state.preview == null) {
                    val newId = "layer-${UUID.randomUUID().toString().take(8)}"
                    now.splitLayer(id, clock.longValue, newId)?.let { change(it) }
                }
            },
            quickKeyframe = {
                val now = state.edit
                if (enabled && now != null && state.preview == null) {
                    val at = clock.longValue.coerceIn(0L, now.effectiveLength)
                    val track = now.keyframes.firstOrNull { it.property == KeyframeProperty.Scale }
                    val existing = track?.keyframes?.firstOrNull { kotlin.math.abs(it.timeMs - at) <= 60L }
                    if (existing == null) {
                        val v = track?.evaluate(at, 1f) ?: 1f
                        change(now.withKeyframe(KeyframeProperty.Scale, Keyframe(at, v, EasingType.EaseInOut)))
                    }
                    selected = Glyph.Keyframe
                }
            }
        )
        val projectName = e?.projectName?.ifBlank { "Untitled project" } ?: "Cutvia Mobile"
        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        LaunchedEffect(savedAt) {
            while (isActive) { now = System.currentTimeMillis(); delay(60000) }
        }
        val saveLabel = when {
            e == null -> if (state.busy) "Opening…" else "Projects"
            state.transientUri -> "Temporary access"
            dirty -> "Unsaved changes"
            savedAt != 0L && now - savedAt < 60000 -> "Saved · just now"
            else -> "Saved"
        }
        val notice = playbackError ?: when {
            state.job != null -> "Export in progress · Tap Export for details"
            state.busy || e == null -> state.message
            state.message.startsWith("Save failed") || state.message.startsWith("MP4 saved") || state.message.startsWith("Choose a separate") -> state.message
            state.preview != null -> "Rendered preview · Open Export to save"
            state.message.startsWith("No ") || state.message.startsWith("Check ") || state.message.contains("failed", true) || state.message.startsWith("Cannot") ||
                state.message.startsWith("Could") || state.message.startsWith("Choose a new") ||
                state.message.startsWith("Export stopped") || state.message.startsWith("Draft unreadable") ||
                state.message.startsWith("File opened") || state.message.startsWith("MP4 saved") -> state.message
            hidden.isNotEmpty() -> "Hidden in preview only"
            else -> null
        }
        val tool = selected
        val trimClip = remember(tool) { e?.clipAt(clock.longValue) ?: 0 }
        val updateBanner: (@Composable () -> Unit)? = update?.let { available -> {
            UpdateBanner(available, open = {
                try {
                    activity.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,
                        available.page.toUri()))
                } catch (_: Exception) {}
            }) { updates.dismiss(); update = null }
        } }
        val cards = remember(homeList, projectId, e != null) {
            val clock = System.currentTimeMillis()
            homeList?.groupBy { it.id }?.map { (id, versions) ->
                val latest = versions.firstNotNullOfOrNull { it.edit }
                ProjectCard(
                    id = id,
                    name = latest?.projectName?.ifBlank { "Untitled project" } ?: "Damaged project",
                    saved = android.text.format.DateUtils.getRelativeTimeSpanString(
                        versions[0].file.lastModified(), clock, android.text.format.DateUtils.MINUTE_IN_MILLIS
                    ).toString(),
                    length = latest?.length,
                    clips = latest?.clips?.size ?: 0,
                    revisions = versions.size,
                    current = id == projectId && e != null,
                    aspectLabel = latest?.canvas?.takeIf { it != Canvas.Original }?.label ?: "16:9",
                    layerCount = latest?.layers?.size ?: 0,
                    hasKeyframes = latest?.keyframes?.isNotEmpty() == true,
                    hasBeats = latest?.beatMarkersMs?.isNotEmpty() == true
                )
            }
        }
        val covers by produceState(emptyMap<String, android.graphics.Bitmap>(), homeList) {
            val found = mutableMapOf<String, android.graphics.Bitmap>()
            homeList?.groupBy { it.id }?.forEach { (id, versions) ->
                val latest = versions.firstNotNullOfOrNull { it.edit } ?: return@forEach
                cover(activity.applicationContext, latest)?.let { found[id] = it; value = found.toMap() }
            }
        }
        fun latestOf(id: String) = homeList?.firstOrNull { it.id == id && it.edit != null }?.edit
        if (showHome) HomeScreen(cards, covers, enabled, if (state.busy || state.message.startsWith("Cannot") ||
                state.message.startsWith("Could") || state.message.startsWith("Draft unreadable")) state.message else null,
            HomeActions(
                create = { if (enabled) video.launch(arrayOf("video/*")) },
                open = { id ->
                    val edit = latestOf(id)
                    if (enabled && edit != null) {
                        projectId = id
                        state.transientUri = false
                        resetHistory()
                        change(edit, record = false)
                        dirty = false
                        session = null
                        state.message = "Opened project"
                        home = false
                    }
                },
                resume = { home = false },
                revisions = { id -> revisionsOf = id; library = homeList },
                duplicate = { id -> latestOf(id)?.let { edit ->
                    libraryAction(dialog = false) { projects.save(UUID.randomUUID().toString(), edit) } } },
                delete = { id -> deleting = id },
                settings = { showSettings = true },
                relink = { id -> if (enabled) { relinking = id; relink.launch(arrayOf("video/*")) } },
                createWithCanvas = { chosenCanvas ->
                    if (enabled) {
                        pendingCanvas = chosenCanvas
                        video.launch(arrayOf("video/*"))
                    }
                }
            ), updateBanner)
        else EditorScreen(e, projectName, saveLabel, canUndo, enabled, playing, speed, position,
            hidden, frames, wave, actions, state.preview != null, notice, selected ?: Glyph.Edit,
            canRedo = canRedo, exportLabel = ExportPlan.sizeLabel(size), videoAspect = aspect,
            filterPreviews = filterPreviews,
            panel = if (tool != null) {{
                QuickControls(tool, e, { change(it) }, { music.launch(arrayOf("audio/*")) },
                    speed, { speed = it }, trimClip) { selected = null }
            }} else null,
            banner = updateBanner) {
            // The finished file needs a view of its own: without effects the decoder draws at the video's size.
            key(finished) {
                AndroidView(factory = {
                    PlayerView(it).apply {
                        useController = false
                        setShutterBackgroundColor(android.graphics.Color.BLACK)
                        if (!finished) FixedSurface.apply(this)
                    }
                }, modifier = if (finished) Modifier.fillMaxSize() else FixedSurface.picture(aspect, fill = e.canvas.ratio != null && e.fillCanvas),
                    update = { it.player = player }, onRelease = { it.player = null })
            }
        }
        if (info) {
            var title by rememberSaveable { mutableStateOf(e?.projectName.orEmpty()) }
            AlertDialog(onDismissRequest = { info = false }, title = { Text("Project info") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        Text("Cutvia Mobile ${BuildConfig.VERSION_NAME}")
                        if (e != null) OutlinedTextField(title, { if (it.length <= 80) title = it },
                            singleLine = true, label = { Text("Project name") })
                        TextButton({ info = false; showProjects() }) { Text("Projects & recovery") }
                    }
                }, confirmButton = {
                    TextButton({
                        info = false
                        if (e != null) {
                            val updated = e.copy(projectName = title.trim())
                            if (updated != e) change(updated)
                            val id = projectId
                            state.busy = true
                            scope.launch {
                                try {
                                    val saved = withContext(Dispatchers.IO) { state.autosave(files, id, updated) }
                                    if (saved) {
                                        dirty = false
                                        savedAt = System.currentTimeMillis()
                                        session = null
                                    } else {
                                        state.message = "Save failed. Check free space."
                                    }
                                } catch (_: Exception) { state.message = "Save failed. Check free space." }
                                finally { state.busy = false }
                            }
                        }
                    }) { Text(if (e == null) "Done" else "Save draft") }
                }, dismissButton = { TextButton({ info = false }) { Text("Cancel") } })
        }
        if (showSettings) {
            SettingsSheet(activity, updates, onDismiss = { showSettings = false },
                onProjects = ::showProjects,
                clearTemporary = { if (exporting) null else state.clearTemporary() },
                onSample = if (DevTools.available) {{
                    state.busy = true
                    state.message = "Creating sample clip…"
                    scope.launch {
                        val uri = try { DevTools.sampleClip(activity.applicationContext) }
                            catch (cancelled: CancellationException) { throw cancelled }
                            catch (_: Exception) { null }
                        state.busy = false
                        if (uri == null) state.message = "Could not create the sample clip."
                        else pick(uri, true)
                    }
                }} else null)
        }
        // first = probe finished, second = what it found (null if the clip could not be read)
        val probed by produceState<Pair<Boolean, SourceProbe?>>(false to null, e?.source, e?.canvas) {
            value = false to null
            val target = e
            // Checked as soon as a clip is open, so the size next to Export is the one that will be used.
            if (target != null) value = true to withContext(Dispatchers.IO) {
                runCatching { VideoMode.probe(activity.applicationContext, target) }.getOrNull()
            }
        }
        val choices = remember(probed) { probed.second?.let(::ExportChoices) }
        val settings = ExportSettings(size, fpsPick.takeIf { it != 0 }, hevc, quality)
        fun applySettings(s: ExportSettings) {
            size = s.size; fpsPick = s.fps ?: 0; hevc = s.hevc; quality = s.quality
        }
        LaunchedEffect(choices) {
            val rec = choices?.recommended
            if (rec != null && !picked) applySettings(rec)
        }
        if (exporting && e != null) {
            ModalBottomSheet(onDismissRequest = { exporting = false }, containerColor = SurfaceColor) {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Export", style = MaterialTheme.typography.titleLarge)
                    // The part below already says that the preview is ready, so only other news is repeated here.
                    if (state.job != null || notice != null && !state.message.startsWith("Preview ready")) Text(state.message)
                    if (state.busy) LinearProgressIndicator() else {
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
                            val c = choices
                            if (c == null && probed.first) {
                                Text("Cutvia could not read this clip's video details. Try another clip.", color = Muted)
                            } else if (c == null) {
                                LinearProgressIndicator(Modifier.fillMaxWidth())
                                Text("Checking your clip and this phone's encoders…", color = Muted)
                            } else ExportOptions(c, settings, exportDurationMs(e), enabled,
                                change = { picked = true; applySettings(it) }) {
                                live.pause(); state.prepare(e, settings)
                            }
                        } else {
                            if (!state.message.startsWith("MP4 saved")) Text("Preview ready. Play it in the editor, then save.", color = Muted)
                            Button({ export.launch("Cutvia.mp4") }, enabled = enabled,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = OnAccent)) { Text("Save MP4") }
                            OutlinedButton({ state.clearPreview() }, enabled = enabled,
                                modifier = Modifier.fillMaxWidth()) { Text("Change export settings") }
                            FreeLine()
                        }
                    }
                    TextButton({ exporting = false }) { Text("Back to editor") }
                }
            }
        }
    }
}
