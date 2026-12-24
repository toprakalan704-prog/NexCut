package dev.nexcut.studio

import org.junit.Assert.*
import org.junit.Test

class PreviewSyncTest {
    private fun decide(
        playing: Boolean = false, wantsPlay: Boolean = playing, scrubbing: Boolean = false,
        rendered: Boolean = false, force: Boolean = false, drift: Long = 0, since: Long = 1000,
        music: Boolean = true
    ) = PreviewSync.decide(music, playing, wantsPlay, scrubbing, rendered, force, drift, since)

    @Test fun noMusicDoesNothing() {
        assertEquals(MusicAction.NONE, decide(playing = true, music = false))
        assertEquals(MusicAction.NONE, decide(scrubbing = true, music = false))
    }
    @Test fun pausedAndNotScrubbingPausesMusic() {
        assertEquals(MusicAction.PAUSE, decide())
    }
    @Test fun musicStartsWithVideoBeforeFirstFrame() {
        assertEquals(MusicAction.REALIGN, decide(playing = false, wantsPlay = true, force = true))
        assertEquals(MusicAction.PLAY, decide(playing = false, wantsPlay = true, drift = 20))
    }
    @Test fun playingRealignsOnlyOnForceOrDrift() {
        assertEquals(MusicAction.PLAY, decide(playing = true, drift = 100))
        assertEquals(MusicAction.REALIGN, decide(playing = true, drift = 101))
        assertEquals(MusicAction.REALIGN, decide(playing = true, force = true))
    }
    @Test fun scrubbingPausedIsAudibleAndFollows() {
        assertEquals(MusicAction.REALIGN, decide(scrubbing = true, force = true))
        assertEquals(MusicAction.REALIGN, decide(scrubbing = true, drift = 500))
        assertEquals(MusicAction.PLAY, decide(scrubbing = true, drift = 30))
    }
    @Test fun scrubRealignsAreThrottled() {
        assertEquals(MusicAction.PLAY, decide(scrubbing = true, drift = 500, since = 50))
        assertEquals(MusicAction.REALIGN, decide(scrubbing = true, drift = 500, since = 120))
    }
    @Test fun renderedPreviewUsesSongOnlyWhilePausedOrScrubbing() {
        assertEquals(MusicAction.PAUSE, decide(rendered = true, playing = true))
        assertEquals(MusicAction.REALIGN, decide(rendered = true, scrubbing = true, force = true))
        assertEquals(MusicAction.REALIGN, decide(rendered = true, playing = false, wantsPlay = true, force = true))
    }
    @Test fun targetsLoopAndMeasureAcrossLoopBoundary() {
        assertEquals(0L, PreviewSync.musicTarget(0, 3000))
        assertEquals(1200L, PreviewSync.musicTarget(10200, 3000))
        assertEquals(0L, PreviewSync.musicTarget(-5, 3000))
        assertNull(PreviewSync.musicTarget(10, -1))
        assertEquals(2L, PreviewSync.loopDistance(2998, 0, 3000))
        assertEquals(600L, PreviewSync.loopDistance(600, 1200, 3000))
    }
    @Test fun latestSeekKeepsNewestAndSchedulesOnce() {
        val seeks = LatestSeek()
        assertTrue(seeks.offer(100))
        assertFalse(seeks.offer(200))
        assertFalse(seeks.offer(300))
        assertEquals(300L, seeks.take())
        assertNull(seeks.take())
        assertTrue(seeks.offer(400))
        seeks.clear()
        assertNull(seeks.take())
        assertTrue(seeks.offer(500))
    }

    @Test fun quickChangesAreDrawnOneAtATime() {
        val turns = DrawTurns()
        assertTrue(turns.start())
        assertFalse(turns.start()); assertFalse(turns.start())
        turns.drawn()
        assertTrue(turns.start())
    }

    @Test fun previewFillsOrFitsLikeTheExport() {
        for (aspect in listOf(16f / 9, 9f / 16, 1f, 2.39f)) for ((w, h) in listOf(562 to 1000, 1000 to 1000, 1000 to 429, 800 to 1000)) {
            fun shown(fill: Boolean) = PreviewFit.square(w, h, aspect, fill).let { s -> if (aspect >= 1) s.toFloat() to s / aspect else s * aspect to s.toFloat() }
            val (fw, fh) = shown(true)
            assertTrue("fill covers", fw >= w - .01f && fh >= h - .01f)
            assertTrue("fill touches", fw <= w + 3 || fh <= h + 3)
            val (iw, ih) = shown(false)
            assertTrue("fit stays inside", iw <= w + 1 && ih <= h + 1)
            assertTrue("fit touches", iw >= w - 1.5f || ih >= h - 1.5f)
        }
    }

    @Test fun aPhoneVideoStoredSidewaysIsPortrait() {
        assertEquals(9f / 16, PreviewFit.aspect(1920, 1080, 1f, 90)!!, .001f)
        assertEquals(9f / 16, PreviewFit.aspect(1920, 1080, 1f, 270)!!, .001f)
        assertEquals(16f / 9, PreviewFit.aspect(1920, 1080, 1f, 180)!!, .001f)
        assertEquals(9f / 16, PreviewFit.aspect(1080, 1920, 1f, 0)!!, .001f)
        assertNull(PreviewFit.aspect(-1, -1, 1f, 0))
    }
}
