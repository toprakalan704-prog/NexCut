package dev.nexcut.studio

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.runtime.*
import androidx.lifecycle.ViewModelProvider
import dev.nexcut.studio.account.Cloud
import dev.nexcut.studio.editor.LocalStudioBridge
import dev.nexcut.studio.editor.MissingSourceOffer
import dev.nexcut.studio.editor.RecoveryOffer
import dev.nexcut.studio.editor.StudioBridge
import dev.nexcut.studio.ui.theme.NexCutTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class Studio : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val clear = SystemBarStyle.auto(
            android.graphics.Color.TRANSPARENT,
            android.graphics.Color.TRANSPARENT
        )
        enableEdgeToEdge(clear, clear)
        Cloud.init(this)
        if (savedInstanceState == null) Cloud.finishBrowser(intent?.data)
        setContent {
            val prefs = remember { getSharedPreferences("cutvia_ui", MODE_PRIVATE) }
            var isDarkTheme by remember { mutableStateOf(prefs.getBoolean("dark_theme", true)) }
            SideEffect {
                val bar = if (isDarkTheme) {
                    SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = bar, navigationBarStyle = bar)
            }
            NexCutTheme(darkTheme = isDarkTheme) {
                val state = remember(this) { ViewModelProvider(this)[StudioState::class.java] }
                val files = remember(this) { EditorFiles(this) }
                val scope = rememberCoroutineScope()

                var recoveryPair by remember { mutableStateOf<Pair<String, Edit>?>(null) }
                var relinkTargetId by remember { mutableStateOf<String?>(null) }
                var pendingImageCallback by remember { mutableStateOf<((String) -> Unit)?>(null) }
                var pendingAudioCallback by remember { mutableStateOf<((String, Long) -> Unit)?>(null) }

                LaunchedEffect(Unit) {
                    val snapshot = withContext(Dispatchers.IO) {
                        if (files.recovery.baseFile.exists()) state.recoverDraft(files) else null
                    }
                    recoveryPair = snapshot
                }

                LaunchedEffect(state.edit) {
                    val target = state.edit ?: return@LaunchedEffect
                    withContext(Dispatchers.IO) { state.verifySources(files, target) }
                }

                val relinkLauncher = rememberLauncherForActivityResult(OpenDocument()) { uri ->
                    val targetId = relinkTargetId
                    relinkTargetId = null
                    if (uri == null || targetId == null) return@rememberLauncherForActivityResult
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            state.relink(files, targetId, uri)
                        }
                    }
                }

                val imageLayerLauncher = rememberLauncherForActivityResult(OpenDocument()) { uri ->
                    val cb = pendingImageCallback
                    pendingImageCallback = null
                    if (uri == null || cb == null) return@rememberLauncherForActivityResult
                    scope.launch {
                        try {
                            contentResolver.takePersistableUriPermission(
                                uri,
                                Intent.FLAG_GRANT_READ_URI_PERMISSION
                            )
                        } catch (_: Exception) {
                        }
                        cb(uri.toString())
                    }
                }

                val audioLayerLauncher = rememberLauncherForActivityResult(OpenDocument()) { uri ->
                    val cb = pendingAudioCallback
                    pendingAudioCallback = null
                    if (uri == null || cb == null) return@rememberLauncherForActivityResult
                    scope.launch {
                        val resolved = withContext(Dispatchers.IO) {
                            runCatching {
                                val (dur, persisted) = files.inspect(uri, video = false)
                                val kept = if (persisted) uri else files.keepMusic(uri)
                                kept.toString() to dur
                            }.getOrNull()
                        }
                        if (resolved != null) {
                            cb(resolved.first, resolved.second)
                        } else {
                            state.message = "Cannot open that audio file."
                        }
                    }
                }

                val recoveryOffer = recoveryPair?.let { (id, recoveredEdit) ->
                    RecoveryOffer(
                        projectId = id,
                        title = recoveredEdit.projectName.ifBlank { "Recovered draft" },
                        edit = recoveredEdit,
                        restore = {
                            state.clearPreview()
                            state.history.clear()
                            state.edit = recoveredEdit
                            state.message = "Crash recovery draft restored"
                            recoveryPair = null
                            scope.launch(Dispatchers.IO) {
                                files.clearRecovery()
                                state.verifySources(files, recoveredEdit)
                            }
                        },
                        dismiss = {
                            recoveryPair = null
                            scope.launch(Dispatchers.IO) { files.clearRecovery() }
                        }
                    )
                }

                val missingSourceOffer = if (state.missingSource && state.edit != null) {
                    MissingSourceOffer(
                        projectId = recoveryPair?.first,
                        message = state.message,
                        relink = {
                            scope.launch {
                                val resolvedId = withContext(Dispatchers.IO) {
                                    val activeSource = state.edit?.source
                                    files.projects.all()
                                        .firstOrNull { it.edit?.source == activeSource }?.id
                                        ?: files.projects.latestValidProject()?.id
                                }
                                if (resolvedId != null) {
                                    relinkTargetId = resolvedId
                                    relinkLauncher.launch(arrayOf("video/*"))
                                } else {
                                    state.message = "Save the project before relinking its video."
                                }
                            }
                        }
                    )
                } else null

                val bridge = StudioBridge(
                    recoveryOffer = recoveryOffer,
                    missingSourceOffer = missingSourceOffer,
                    pickImageLayer = { cb ->
                        pendingImageCallback = cb
                        imageLayerLauncher.launch(arrayOf("image/*"))
                    },
                    pickAudioLayer = { cb ->
                        pendingAudioCallback = cb
                        audioLayerLauncher.launch(arrayOf("audio/*"))
                    },
                    relinkProject = { projectId ->
                        relinkTargetId = projectId
                        relinkLauncher.launch(arrayOf("video/*"))
                    },
                    isDarkTheme = isDarkTheme,
                    toggleTheme = {
                        isDarkTheme = !isDarkTheme
                        prefs.edit().putBoolean("dark_theme", isDarkTheme).apply()
                    }
                )

                CompositionLocalProvider(LocalStudioBridge provides bridge) {
                    EditorScreen(this)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        Cloud.finishBrowser(intent.data)
    }
}
