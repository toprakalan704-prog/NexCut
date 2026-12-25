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
 * The preview draws into one square that never changes size. The player fits the video into it, and this places the
 * square so that the video fills the canvas or fits inside it. The frame around it cuts off the rest.
 *
 * So changing the canvas, Fit or Fill, the rotation or the keyboard only moves a finished picture on the screen. The
 * player has nothing to draw again. When it did, a paused picture could stay stretched, and quick changes could stop
 * the player with a GL error.
 */
@OptIn(UnstableApi::class)
internal object FixedSurface {
    /** Sharp enough for a phone-wide picture; scaled by the display hardware. */
    private const val PIXELS = 1440

    fun apply(view: PlayerView) {
        view.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FILL
        (view.videoSurfaceView as SurfaceView).holder.setFixedSize(PIXELS, PIXELS)
    }

    /** Centers the square in the canvas. [aspect] is the video's own width divided by its height. */
    fun picture(aspect: Float, fill: Boolean) = Modifier.layout { measurable, constraints ->
        val side = PreviewFit.square(constraints.maxWidth, constraints.maxHeight, aspect, fill)
        val placeable = measurable.measure(Constraints.fixed(side, side))
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeable.place((constraints.maxWidth - side) / 2, (constraints.maxHeight - side) / 2)
        }
    }
}
