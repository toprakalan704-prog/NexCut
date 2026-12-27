package dev.nexcut.studio

import org.junit.Test
import org.junit.Assert.*

class EditTest {
    private val clip = Edit("content://video/%0A",30000)
    @Test fun roundTrip() {
        for (edit in listOf(clip, clip.copy(title="🎬 %0A\nİ",audio="content://music")))
            assertEquals(edit, Edit.decode(edit.encode()))
    }
    @Test fun trim() {
        assertEquals(11000L,clip.copy(start=1000,end=12000).length)
        assertEquals(30000L,clip.length)
    }
    @Test fun invalidRanges() {
        for ((a,b) in listOf(-1L to 1L, 4L to 4L, 5L to 4L, 0L to 30001L))
            assertTrue(runCatching { clip.copy(start=a,end=b) }.isFailure)
    }
    @Test fun invalidSource() {
        assertTrue(runCatching { clip.copy(audio="https://example.org") }.isFailure)
    }
    @Test fun outputMustBeSeparate() {
        val edit = clip.copy(audio="content://music")
        assertFalse(edit.permitsOutput(edit.source))
        assertFalse(edit.permitsOutput(edit.audio!!))
        assertFalse(edit.permitsOutput("file:///tmp/export.mp4"))
        assertFalse(edit.permitsOutput("content://"))
        assertTrue(edit.permitsOutput("content://exports/new.mp4"))
    }
    @Test fun boundsAndDraftRecovery() {
        val edit = clip.copy(start=29999, title="x".repeat(120))
        assertEquals(edit, Edit.decode(edit.encode()))
        assertEquals(1L, edit.length)
        assertTrue(runCatching { edit.copy(title="x".repeat(121)) }.isFailure)
    }
    @Test fun badDraft() {
        for (raw in listOf("",clip.encode().replaceFirst("1","2"),clip.encode()+"\n"))
            assertTrue(runCatching { Edit.decode(raw) }.isFailure)
    }
    @Test fun audioGainRoundTripAndBounds() {
        val mixed = clip.copy(audio="content://music", videoGain=80, audioGain=25)
        assertTrue(mixed.encode().startsWith("2\n"))
        assertEquals(mixed, Edit.decode(mixed.encode()))
        val muted = clip.copy(videoGain=0, audioGain=100)
        assertEquals(muted, Edit.decode(muted.encode()))
        for ((vg, ag) in listOf(-1 to 35, 101 to 35, 100 to -1, 100 to 101))
            assertTrue(runCatching { clip.copy(videoGain=vg, audioGain=ag) }.isFailure)
        assertTrue(runCatching { Edit.decode(mixed.encode() + "\n") }.isFailure)
    }
    @Test fun styledTitleAndAudioUseV4Only() {
        assertTrue(clip.copy(projectName = "Trip").encode().startsWith("3\n"))
        val styled = clip.copy(title = "Hi", fadeMs = 1500, autoLevel = true, titleColor = titleColors[3],
            titlePosition = 7, titleStyle = TitleStyle.Glow, titleAnimation = TitleAnimation.Typewriter)
        assertTrue(styled.encode().startsWith("4\n"))
        assertEquals(styled, Edit.decode(styled.encode()))
        assertEquals(clip.copy(fadeMs = 3000), Edit.decode(clip.copy(fadeMs = 3000).encode()))
        for (bad in listOf<() -> Edit>({ clip.copy(fadeMs = 700) }, { clip.copy(titlePosition = 9) },
                { clip.copy(titleColor = 0x12345678) }))
            assertTrue(runCatching(bad).isFailure)
        assertTrue(runCatching { Edit.decode(styled.encode().replace("Typewriter", "Spin")) }.isFailure)
    }

    @Test fun allVersionFormatsRoundTrip() {
        val v1 = clip
        val v2 = clip.copy(videoGain = 75, audioGain = 50)
        val v3 = clip.copy(projectName = "Weekend Trip %25", videoGain = 90)
        val v4 = clip.copy(
            title = "Title",
            fadeMs = 1500,
            autoLevel = true,
            titleColor = titleColors[2],
            titlePosition = 8,
            titleStyle = TitleStyle.Bold,
            titleAnimation = TitleAnimation.Slide
        )
        val v5 = v4.copy(start = 1000, end = 9000, extraClips = listOf(Clip(12000, 20000), Clip(21000, 25000)))
        val v6WithClips = v5.copy(
            canvas = Canvas.Tall,
            fillCanvas = false,
            look = Look.Warm,
            brightness = 15,
            contrast = -20,
            saturation = 30
        )
        val v6SingleClip = clip.copy(canvas = Canvas.Square, look = Look.Mono)

        listOf("1" to v1, "2" to v2, "3" to v3, "4" to v4, "5" to v5, "6" to v6WithClips, "6" to v6SingleClip).forEach { (ver, edit) ->
            val encoded = edit.encode()
            assertTrue("Expected version $ver prefix for $encoded", encoded.startsWith("$ver\n"))
            assertEquals(edit, Edit.decode(encoded))
        }
    }
}
