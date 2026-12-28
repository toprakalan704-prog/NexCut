package dev.nexcut.studio.editor

import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import dev.nexcut.studio.CubicBezierCurve
import dev.nexcut.studio.Edit
import dev.nexcut.studio.Look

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
    val relinkProject: ((String) -> Unit)? = null,
    val isDarkTheme: Boolean = true,
    val toggleTheme: (() -> Unit)? = null
)

internal val LocalStudioBridge = staticCompositionLocalOf { StudioBridge() }

/** Ambient editor navigation, keyframe curve clipboard, live filter previews, and beat-marker context. */
internal data class EditorPanelContext(
    val positionMs: () -> Long = { 0L },
    val seekTo: (Long) -> Unit = {},
    val snapEnabled: Boolean = true,
    val toggleSnap: () -> Unit = {},
    val selectedLayerId: String? = null,
    val selectLayer: (String?) -> Unit = {},
    val selectedClipIndex: Int? = null,
    val selectClip: (Int?) -> Unit = {},
    val copiedCurve: CubicBezierCurve? = null,
    val copyCurve: (CubicBezierCurve) -> Unit = {},
    val filterPreviews: Map<Look, Bitmap> = emptyMap(),
    val wave: Wave? = null,
    val openKeyframesFor: ((dev.nexcut.studio.KeyframeProperty) -> Unit)? = null,
    val initialKeyframeProperty: dev.nexcut.studio.KeyframeProperty = dev.nexcut.studio.KeyframeProperty.Scale
)

internal val LocalEditorPanelContext = staticCompositionLocalOf { EditorPanelContext() }
