package dev.nexcut.studio.editor

import dev.nexcut.studio.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

// Guards the merge of the 0.2.0 settings action with the preview scrub callbacks,
// and covers Step-2 multi-layer, keyframe, mask, transition, and gated export helpers.
class EditorActionsTest {
    private fun actions(seek: (Long) -> Unit) =
        EditorActions({}, {}, {}, {}, {}, {}, seek, {}, {}, {}, {})

    @After fun tearDown() {
        EncoderCaps.testProfiles = null
    }

    @Test fun scrubCallbacksFallBackToSeek() {
        val seen = mutableListOf<Long>()
        val a = actions { seen += it }
        a.scrubStart()
        a.scrub(1200)
        a.scrubEnd(1500)
        a.settings()
        assertEquals(listOf(1200L, 1500L), seen)
    }

    @Test fun settingsAndScrubAreIndependent() {
        val events = mutableListOf<String>()
        val a = actions { events += "seek $it" }.copy(
            settings = { events += "settings" },
            scrubStart = { events += "start" },
            scrub = { events += "scrub $it" },
            scrubEnd = { events += "end $it" },
        )
        a.settings(); a.scrubStart(); a.scrub(10); a.scrubEnd(20); a.seek(30)
        assertEquals(listOf("settings", "start", "scrub 10", "end 20", "seek 30"), events)
    }

    @Test fun redoAndSplitDefaultToNothingAndStaySeparateFromUndo() {
        val events = mutableListOf<String>()
        val plain = EditorActions({}, {}, { events += "undo" }, {}, {}, {}, {}, {}, {}, {}, {})
        plain.redo(); plain.split()
        plain.moveLayer("l1", 100L); plain.trimLayer("l1", 100L, 500L)
        assertTrue(events.isEmpty())
        val wired = plain.copy(
            redo = { events += "redo" },
            split = { events += "split" },
            moveLayer = { id, start -> events += "moveLayer $id:$start" },
            trimLayer = { id, s, e -> events += "trimLayer $id:$s-$e" }
        )
        wired.undo(); wired.redo(); wired.split()
        wired.moveLayer("l1", 200L); wired.trimLayer("l1", 200L, 900L)
        assertEquals(
            listOf("undo", "redo", "split", "moveLayer l1:200", "trimLayer l1:200-900"),
            events
        )
    }

    @Test fun keyframesAndMultiLayerMaskTransitionEditsComposeCleanly() {
        var edit = Edit("content://video/1", 20_000L)
        edit = requireNotNull(edit.split(0, 8_000L))
        edit = requireNotNull(edit.setClipSpeed(0, 1.5f))
        edit = requireNotNull(edit.setClipTransition(1, Transition(TransitionType.CrossFade, 600L)))
        edit = edit.copy(
            mask = MaskSpec(MaskShape.Circle, feather = 0.08f),
            blendMode = BlendMode.Screen,
            duckMusic = true
        )
        edit = edit.withKeyframe(
            KeyframeProperty.Scale,
            Keyframe(0L, 1.0f, EasingType.CubicBezier, CubicBezierCurve.EaseInOut)
        )
        edit = edit.withKeyframe(
            KeyframeProperty.Scale,
            Keyframe(2_000L, 1.3f, EasingType.EaseOut)
        )
        val layer = Layer(
            id = "text-1",
            kind = LayerKind.Text,
            name = "Title Overlay",
            startMs = 1_000L,
            endMs = 4_000L,
            text = "Roadtrip",
            blendMode = BlendMode.Overlay
        )
        edit = requireNotNull(edit.addLayer(layer))
        edit = requireNotNull(edit.moveLayer("text-1", 1_500L))
        edit = requireNotNull(edit.trimLayer("text-1", 1_500L, 5_000L))

        assertEquals(1.5f, edit.clips[0].speed, 0.001f)
        assertEquals(TransitionType.CrossFade, edit.clips[1].transitionIn?.type)
        assertEquals(MaskShape.Circle, edit.mask.shape)
        assertEquals(BlendMode.Screen, edit.blendMode)
        assertTrue(edit.duckMusic)
        assertEquals(2, edit.keyframes.single().keyframes.size)
        assertEquals(1_500L, edit.layers.single().startMs)
        assertEquals(5_000L, edit.layers.single().endMs)

        val decoded = Edit.decode(edit.encode())
        assertEquals(edit, decoded)
    }

    @Test fun exportChoicesGates2K120And4K60Honestly() {
        val probe = SourceProbe(3840, 2160, SourceFacts(2160, 120.0), hasAudio = true)

        // Hardware only up to 1080p @ 60fps
        EncoderCaps.testProfiles = listOf(
            EncoderCaps.CodecProfile(
                name = "c2.midrange.avc.hw",
                mime = "video/avc",
                hardwareAccelerated = true,
                bitrateRange = 500_000..30_000_000,
                supportsSizeAndRate = { w, h, fps -> maxOf(w, h) <= 1920 && fps <= 60.5 },
                supportsPerformancePoint = { w, h, fps -> maxOf(w, h) <= 1920 && fps <= 60 }
            )
        )
        val midChoices = ExportChoices(probe)
        assertNotNull(midChoices.recommended)
        assertEquals(1080, midChoices.recommended!!.size)
        val midPresets = midChoices.presets(30_000L)
        val twoK = midPresets.first { it.label == "2K · 120 fps" }
        val fourK = midPresets.first { it.label == "4K · 60 fps" }
        assertFalse(twoK.supported)
        assertFalse(fourK.supported)
        assertTrue(twoK.reason!!.contains("hardware"))
        assertTrue(fourK.reason!!.contains("hardware"))

        // Flagship hardware HEVC supports both 2K@120 and 4K@60
        EncoderCaps.testProfiles = listOf(
            EncoderCaps.CodecProfile(
                name = "c2.flagship.hevc.hw",
                mime = "video/hevc",
                hardwareAccelerated = true,
                bitrateRange = 500_000..120_000_000,
                supportsSizeAndRate = { _, _, _ -> true },
                supportsPerformancePoint = { _, _, _ -> true }
            )
        )
        val hiChoices = ExportChoices(probe)
        val hiPresets = hiChoices.presets(30_000L)
        assertTrue(hiPresets.first { it.label == "2K · 120 fps" }.supported)
        assertTrue(hiPresets.first { it.label == "4K · 60 fps" }.supported)
        assertNull(hiPresets.first { it.label == "2K · 120 fps" }.reason)
    }
}
