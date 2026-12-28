package dev.nexcut.studio

import kotlin.math.sin
import kotlin.math.PI

/** One moment of a title entrance. [rise] is a vertical offset as a fraction of the frame height (up is positive). */
data class TitleFrame(val alpha: Float, val scale: Float, val rise: Float, val shownChars: Int)

/** Shared by the live preview and the export so both show the same motion. */
object TitleMotion {
    fun durationMs(animation: TitleAnimation, chars: Int): Long = when (animation) {
        TitleAnimation.None -> 0
        TitleAnimation.Fade -> 600
        TitleAnimation.Slide -> 600
        TitleAnimation.Pop -> 450
        TitleAnimation.Bounce -> 700
        TitleAnimation.Typewriter -> (chars * 55L).coerceIn(400, 2500)
    }

    fun at(animation: TitleAnimation, chars: Int, elapsedMs: Long): TitleFrame {
        val total = durationMs(animation, chars)
        val p = if (total == 0L) 1f else (elapsedMs.coerceAtLeast(0).toFloat() / total).coerceIn(0f, 1f)
        val ease = 1 - (1 - p) * (1 - p) * (1 - p) // ease-out cubic
        return when (animation) {
            TitleAnimation.None -> TitleFrame(1f, 1f, 0f, chars)
            TitleAnimation.Fade -> TitleFrame(ease, 1f, 0f, chars)
            TitleAnimation.Slide -> TitleFrame(ease, 1f, -0.06f * (1 - ease), chars)
            TitleAnimation.Pop -> TitleFrame(ease.coerceAtMost(1f), 0.6f + 0.4f * ease + 0.08f * sin(PI * p).toFloat(), 0f, chars)
            TitleAnimation.Bounce -> {
                val bounce = kotlin.math.abs(sin(PI * 2.5 * p)).toFloat() * (1f - p) * 0.14f
                TitleFrame((p * 3f).coerceIn(0f, 1f), 0.88f + 0.12f * ease, bounce, chars)
            }
            TitleAnimation.Typewriter -> TitleFrame(1f, 1f, 0f, (chars * p).toInt().coerceIn(0, chars))
        }
    }
}
