package dev.nexcut.studio

import org.junit.Assert.*
import org.junit.Test

class KeyframesTest {
    @Test fun easingCurvesRespectEndpointsAndShapes() {
        for (type in EasingType.entries) {
            val bez = if (type == EasingType.CubicBezier) CubicBezierCurve(0.25f, 0.1f, 0.25f, 1f) else null
            assertEquals(0f, Easing.evaluate(0f, type, bez), 1e-5f)
            assertEquals(1f, Easing.evaluate(1f, type, bez), 1e-5f)
        }
        assertEquals(0.5f, Easing.evaluate(0.5f, EasingType.Linear), 1e-5f)
        assertTrue(Easing.evaluate(0.25f, EasingType.EaseIn) < 0.25f)
        assertTrue(Easing.evaluate(0.25f, EasingType.EaseOut) > 0.25f)
        assertEquals(0.5f, Easing.evaluate(0.5f, EasingType.EaseInOut), 1e-5f)
        assertTrue(Easing.evaluate(0.25f, EasingType.EaseInOut) < 0.25f)
        assertTrue(Easing.evaluate(0.75f, EasingType.EaseInOut) > 0.75f)
    }

    @Test fun customCubicBezierSupportsOvershootAndSteepSlopes() {
        // Spring overshoot curve
        val spring = CubicBezierCurve(0.34f, 1.56f, 0.64f, 1f)
        assertEquals(0f, spring.sample(0f), 1e-5f)
        assertEquals(1f, spring.sample(1f), 1e-5f)
        assertTrue("Spring curve should overshoot 1.0 mid-flight", spring.sample(0.6f) > 1f)

        // Vertical-tangent edge cases must still converge cleanly
        val steep = CubicBezierCurve(0f, 0f, 0f, 1f)
        assertTrue(steep.sample(0.5f) in 0.5f..1f)
        val flatStart = CubicBezierCurve(1f, 0f, 1f, 1f)
        assertTrue(flatStart.sample(0.5f) in 0f..0.5f)

        assertTrue(runCatching { CubicBezierCurve(-0.1f, 0f, 0.5f, 1f) }.isFailure)
        assertTrue(runCatching { CubicBezierCurve(0.2f, 0f, 1.1f, 1f) }.isFailure)
    }

    @Test fun keyframeTrackHoldsEdgesInterpolatesAndNormalizes() {
        val track = KeyframeTrack.normalized(
            KeyframeProperty.Scale,
            listOf(
                Keyframe(2000L, 2f, EasingType.Linear),
                Keyframe(1000L, 1f, EasingType.EaseInOut),
                Keyframe(1000L, 1.2f, EasingType.Linear) // later entry at same timestamp wins
            )
        )
        assertEquals(2, track.keyframes.size)
        assertEquals(1.2f, track.evaluate(0L, 0.5f), 1e-5f)
        assertEquals(1.2f, track.evaluate(1000L, 0.5f), 1e-5f)
        assertEquals(1.6f, track.evaluate(1500L, 0.5f), 1e-5f)
        assertEquals(2f, track.evaluate(5000L, 0.5f), 1e-5f)

        val added = track.withKeyframe(Keyframe(2000L, 2f, EasingType.EaseOut))
            .withKeyframe(Keyframe(3000L, 0.5f, EasingType.Linear))
        assertEquals(3, added.keyframes.size)
        assertTrue(added.evaluate(2500L, 1f) < 1.25f) // EaseOut on 2000->3000 drops faster at first
        assertEquals(2, added.withoutKeyframe(1000L).keyframes.size)
    }

    @Test fun transformAndColorMathEvaluateKeyframesOverTime() {
        val tracks = listOf(
            KeyframeTrack(KeyframeProperty.PositionX, listOf(Keyframe(0L, -0.5f), Keyframe(1000L, 0.5f))),
            KeyframeTrack(KeyframeProperty.Rotation, listOf(Keyframe(0L, 0f), Keyframe(1000L, 90f))),
            KeyframeTrack(KeyframeProperty.Opacity, listOf(Keyframe(0L, 0f), Keyframe(1000L, 1f))),
            KeyframeTrack(KeyframeProperty.Brightness, listOf(Keyframe(0L, 0f), Keyframe(1000L, 50f)))
        )
        val tr = Transform2D().evaluate(tracks, 500L)
        assertEquals(0f, tr.x, 1e-4f)
        assertEquals(45f, tr.rotationDeg, 1e-4f)
        assertEquals(0.5f, tr.opacity, 1e-4f)

        val edit = Edit("content://v", 10_000L, keyframes = tracks)
        assertFalse(ColorMath.isNeutralAt(edit, 500L))
        val m0 = ColorMath.matrixAt(edit, 0L)
        val mMid = ColorMath.matrixAt(edit, 500L)
        // At t=0 opacity is 0, so RGB output is black; at t=500 opacity is 0.5 and brightness > 0.
        val out0 = ColorMath.apply(m0, 0.5f, 0.5f, 0.5f)
        val outMid = ColorMath.apply(mMid, 0.5f, 0.5f, 0.5f)
        assertEquals(0f, out0[0], 1e-5f)
        assertTrue(outMid[0] > 0.25f)
    }
}
