package dev.nexcut.studio

import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import dev.nexcut.studio.editor.EditorActions
import dev.nexcut.studio.editor.ExportChoices
import dev.nexcut.studio.editor.ExportOptions
import dev.nexcut.studio.ui.theme.NexCutTheme
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], qualifiers = "w384dp-h832dp-hdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EditorSessionTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private lateinit var files: EditorFiles
    private lateinit var state: StudioState

    @Before fun setUp() {
        File(app.filesDir, "projects").deleteRecursively()
        File(app.filesDir, "edit.v1").delete()
        File(app.filesDir, "recovery.v1").delete()
        files = EditorFiles(app)
        state = StudioState(app)
        EncoderCaps.testProfiles = null
    }

    @After fun tearDown() {
        EncoderCaps.testProfiles = null
        File(app.filesDir, "projects").deleteRecursively()
        File(app.filesDir, "edit.v1").delete()
        File(app.filesDir, "recovery.v1").delete()
    }

    @Test fun moveLayerAndTrimLayerDispatchHonorsGuardsAndUpdatesEdit() {
        val layer = Layer(
            id = "ov-1",
            kind = LayerKind.Text,
            name = "Overlay",
            startMs = 1_000L,
            endMs = 4_000L,
            text = "Hello"
        )
        var current = requireNotNull(Edit("content://video/1", 20_000L).addLayer(layer))

        val actions = EditorActions(
            projects = {},
            info = {},
            undo = {},
            export = {},
            add = {},
            play = {},
            seek = {},
            speed = {},
            fit = {},
            layer = {},
            tool = {},
            moveLayer = { id, startMs ->
                dispatchLayerMove(current, enabled = true, hasPreview = false, id = id, startMs = startMs) {
                    current = it
                }
            },
            trimLayer = { id, startMs, endMs ->
                dispatchLayerTrim(current, enabled = true, hasPreview = false, id = id, startMs = startMs, endMs = endMs) {
                    current = it
                }
            }
        )

        actions.moveLayer("ov-1", 3_500L)
        assertEquals(3_500L, current.layers.single().startMs)
        assertEquals(6_500L, current.layers.single().endMs)

        actions.trimLayer("ov-1", 3_000L, 9_000L)
        assertEquals(3_000L, current.layers.single().startMs)
        assertEquals(9_000L, current.layers.single().endMs)

        // Disabled or preview-active guards block mutations
        val snapshot = current
        dispatchLayerMove(current, enabled = false, hasPreview = false, id = "ov-1", startMs = 500L) {
            current = it
        }
        dispatchLayerTrim(current, enabled = true, hasPreview = true, id = "ov-1", startMs = 500L, endMs = 2_000L) {
            current = it
        }
        assertEquals(snapshot, current)
    }

    @Test fun recoverySnapshotPersistsOnEditAndClearsAfterAutosaveCommit() {
        val projectId = UUID.randomUUID().toString()
        val initial = Edit("content://video/1", 20_000L, title = "Initial")
        assertTrue(state.autosave(files, projectId, initial))

        // Transient URIs must not persist recovery snapshots
        val edited = initial.copy(title = "Edited before crash")
        assertNull(persistSessionRecovery(files, projectId, edited.encode(), transientUri = true))
        assertNull(files.readRecovery())

        // Non-transient edit persists immediately to recovery.v1 before debounced Drafts commit
        val decoded = persistSessionRecovery(files, projectId, edited.encode(), transientUri = false)
        assertEquals(edited, decoded)
        val recovered = state.recoverDraft(files)
        assertNotNull(recovered)
        assertEquals(projectId, recovered!!.first)
        assertEquals("Edited before crash", recovered.second.title)

        // Completing autosave commits to Drafts and clears recovery.v1
        assertTrue(state.autosave(files, projectId, decoded!!))
        assertNull(files.readRecovery())
        assertEquals("Edited before crash", files.projects.latestValid(projectId)?.edit?.title)
    }

    @Test fun exportOptionsReceivesEffectiveLengthWhenLayersExtendPastPrimaryTrack() {
        EncoderCaps.testProfiles = listOf(
            EncoderCaps.CodecProfile(
                name = "c2.test.avc.hw",
                mime = "video/avc",
                hardwareAccelerated = true,
                bitrateRange = 500_000..40_000_000,
                supportsSizeAndRate = { _, _, _ -> true },
                supportsPerformancePoint = { _, _, _ -> true }
            )
        )

        // Primary track is 10s, but an overlay layer extends to 60s
        val base = Edit("content://video/1", 10_000L)
        val extended = requireNotNull(
            base.addLayer(
                Layer(
                    id = "tail-text",
                    kind = LayerKind.Text,
                    name = "Credits",
                    startMs = 10_000L,
                    endMs = 60_000L,
                    text = "Fin"
                )
            )
        )
        assertEquals(10_000L, extended.length)
        assertEquals(60_000L, extended.effectiveLength)
        assertEquals(60_000L, exportDurationMs(extended))

        val probe = SourceProbe(1920, 1080, SourceFacts(1080, 30.0), hasAudio = true)
        val choices = ExportChoices(probe)
        val settings = ExportSettings(1080, 30, false, 60)
        val expectedEstimate = choices.estimate(settings, extended.effectiveLength)
        val shorterEstimate = choices.estimate(settings, extended.length)
        assertNotEquals(shorterEstimate, expectedEstimate)

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        activity.setContent {
            NexCutTheme(darkTheme = false) {
                Column(Modifier.fillMaxSize().padding(16.dp)) {
                    ExportOptions(choices, settings, exportDurationMs(extended), true, {}) {}
                }
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        val content = activity.findViewById<View>(android.R.id.content)
        val texts = collectTexts(content).joinToString("\n")
        assertTrue("Expected effectiveLength estimate ~$expectedEstimate in:\n$texts", texts.contains("~$expectedEstimate"))
        shadowOf(Looper.getMainLooper()).idle()
        controller.pause().stop().destroy()
    }

    private fun collectTexts(root: View): List<String> {
        val out = mutableListOf<String>()
        fun walkSemantics(node: SemanticsNode) {
            node.config.getOrNull(SemanticsProperties.Text)?.forEach { out.add(it.text) }
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.let { out.addAll(it) }
            node.children.forEach(::walkSemantics)
        }
        fun walkView(v: View) {
            if (v is ViewRootForTest) walkSemantics(v.semanticsOwner.unmergedRootSemanticsNode)
            if (v is android.view.ViewGroup) {
                for (i in 0 until v.childCount) walkView(v.getChildAt(i))
            }
        }
        walkView(root)
        return out
    }
}
