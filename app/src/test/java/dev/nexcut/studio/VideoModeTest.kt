package dev.nexcut.studio

import org.junit.Assert.assertEquals
import org.junit.Test

class VideoModeTest {
    @Test fun estimateSourceFpsGuardsZeroOrNegativeDuration() {
        assertEquals(60.0, VideoMode.estimateSourceFps(frames = 300, durationMs = 0L, captureFps = 60.0), 0.0)
        assertEquals(30.0, VideoMode.estimateSourceFps(frames = 300, durationMs = -100L, captureFps = null), 0.0)
        assertEquals(60.0, VideoMode.estimateSourceFps(frames = 600, durationMs = 10_000L, captureFps = 30.0), 0.0)
    }
}
