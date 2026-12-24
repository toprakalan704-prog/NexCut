package dev.nexcut.studio

import android.view.SurfaceView
import androidx.annotation.OptIn
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView

/**
 * The preview draws into one square that never changes size. The player fits the picture into it, and the frame
 * around it cuts the empty sides off.
 *
 * With a surface that follows the frame, a paused picture stayed stretched after changing the canvas: the phone
 * still had a buffer of the old size, and nothing new was drawn. Drawing several times to get past it could stop
 * the player. A surface with a fixed size has neither problem, also when the phone rotates or the keyboard opens.
 */
@OptIn(UnstableApi::class)
internal object FixedSurface {
    /** Sharp enough for a phone-wide picture; scaled by the display hardware. */
    private const val PIXELS = 1440

    fun apply(view: PlayerView) {
        view.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FILL
        (view.videoSurfaceView as SurfaceView).holder.setFixedSize(PIXELS, PIXELS)
    }

    /** As wide and high as the longer side of the frame, centered on it. */
    val square = Modifier.layout { measurable, constraints ->
        val side = side(constraints.maxWidth, constraints.maxHeight)
        val placeable = measurable.measure(Constraints.fixed(side, side))
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeable.place((constraints.maxWidth - side) / 2, (constraints.maxHeight - side) / 2)
        }
    }

    /** A picture with the frame's shape, fitted into this square, covers the frame exactly. */
    fun side(width: Int, height: Int) = maxOf(width, height)
}
