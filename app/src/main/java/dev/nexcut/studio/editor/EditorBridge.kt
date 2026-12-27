package dev.nexcut.studio.editor

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import dev.nexcut.studio.Edit

/** Offer shown when an unsaved crash-recovery snapshot (`recovery.v1`) is found. */
@Immutable
internal data class RecoveryOffer(
    val projectId: String,
    val title: String,
    val edit: Edit,
    val restore: () -> Unit,
    val dismiss: () -> Unit
)

/** Alert shown when the current edit or project has a missing or permission-expired source. */
@Immutable
internal data class MissingSourceOffer(
    val projectId: String?,
    val message: String,
    val relink: () -> Unit
)

/** Optional ambient bridge provided by [Studio] and [EditorScreen] without breaking legacy callers. */
internal data class StudioBridge(
    val recoveryOffer: RecoveryOffer? = null,
    val missingSourceOffer: MissingSourceOffer? = null,
    val pickImageLayer: (((String) -> Unit) -> Unit)? = null,
    val pickAudioLayer: (((String, Long) -> Unit) -> Unit)? = null,
    val relinkProject: ((String) -> Unit)? = null
)

internal val LocalStudioBridge = staticCompositionLocalOf { StudioBridge() }

/** Ambient editor navigation & timeline context shared between [EditorScreen] and [QuickControls] panels. */
internal data class EditorPanelContext(
    val positionMs: () -> Long = { 0L },
    val seekTo: (Long) -> Unit = {},
    val snapEnabled: Boolean = true,
    val toggleSnap: () -> Unit = {},
    val selectedLayerId: String? = null,
    val selectLayer: (String?) -> Unit = {}
)

internal val LocalEditorPanelContext = staticCompositionLocalOf { EditorPanelContext() }
