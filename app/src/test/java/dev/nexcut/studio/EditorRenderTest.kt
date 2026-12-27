package dev.nexcut.studio

import android.graphics.BitmapFactory
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.nexcut.studio.editor.*
import dev.nexcut.studio.ui.theme.NexCutTheme
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], qualifiers = "w480dp-h853dp-hdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EditorRenderTest {
    @After fun tearDown() {
        EncoderCaps.testProfiles = null
    }

    /** Draws the view for real; the image is kept only with -PrecordEditor=true. */
    private fun capture(view: View, name: String): android.graphics.Bitmap {
        val bitmap = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bitmap))
        val colors = (0 until 400).mapTo(HashSet()) { bitmap.getPixel(it * 7919 % view.width, it * 104729 % view.height) }
        check(colors.size > 3) { "$name rendered blank" }
        if (System.getProperty("editor.record") == "true") {
            File(System.getProperty("editor.renders"), "$name.png").outputStream().use {
                check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
            }
        }
        return bitmap
    }

    private fun collectTexts(root: View): List<String> {
        val out = mutableListOf<String>()
        fun walkSemantics(node: SemanticsNode) {
            node.config.getOrNull(SemanticsProperties.Text)?.forEach { out.add(it.text) }
            node.config.getOrNull(SemanticsProperties.EditableText)?.let { out.add(it.text) }
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.let { out.addAll(it) }
            node.config.getOrNull(SemanticsProperties.StateDescription)?.let { out.add(it) }
            node.children.forEach(::walkSemantics)
        }
        fun walkView(v: View) {
            if (v is ViewRootForTest) {
                walkSemantics(v.semanticsOwner.unmergedRootSemanticsNode)
            }
            if (v is android.view.ViewGroup) {
                for (i in 0 until v.childCount) walkView(v.getChildAt(i))
            }
        }
        walkView(root)
        return out
    }

    private fun picture(name: String) = requireNotNull(javaClass.getResourceAsStream("/$name.jpg")).use { BitmapFactory.decodeStream(it) }

    @Test fun activityStarts() {
        val controller = Robolectric.buildActivity(Studio::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        check(controller.get().findViewById<View>(android.R.id.content).width > 0)
        controller.pause().stop().destroy()
    }

    @Test fun editor() = render("editor", 1f)
    @Test @Config(qualifiers = "w360dp-h720dp-hdpi") fun compact() = render("editor-compact", 1f)
    @Test @Config(qualifiers = "w360dp-h720dp-hdpi") fun large() = render("editor-large", 2f)
    @Test @Config(qualifiers = "w360dp-h640dp-hdpi") fun empty() = render("editor-empty", 1f, true)

    // Home: One UI Light & Dark themes, crash recovery, relink, and empty state.
    @Test @Config(qualifiers = "w360dp-h760dp-hdpi") fun home() { home("home", false, darkTheme = true) }
    @Test @Config(qualifiers = "w360dp-h760dp-hdpi") fun homeLight() {
        val lightBmp = home("home-light", false, darkTheme = false)
        val darkBmp = home("home-dark-compare", false, darkTheme = true)
        val lightBg = lightBmp.getPixel(4, 4)
        val darkBg = darkBmp.getPixel(4, 4)
        assertTrue("Light and Dark One UI backgrounds must differ", lightBg != darkBg)
        assertTrue("Light theme background must be bright", android.graphics.Color.luminance(lightBg) > 0.7f)
        assertTrue("Dark theme background must be dark", android.graphics.Color.luminance(darkBg) < 0.2f)
    }
    @Test @Config(qualifiers = "w360dp-h640dp-hdpi") fun homeEmpty() { home("home-empty", true) }
    @Test @Config(qualifiers = "w800dp-h1280dp-mdpi") fun homeTablet() { home("home-tablet", false) }
    @Test @Config(qualifiers = "w1280dp-h800dp-mdpi") fun homeLandscape() { home("home-landscape-tablet", false) }

    @Test @Config(qualifiers = "w384dp-h832dp-hdpi") fun homeRecoveryAndRelinkPrompt() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        val cards = listOf(
            ProjectCard("a", "Mountain Hike", "2 hours ago", 42_000, 2, 3, current = true),
            ProjectCard("b", "Moved Clip", "Yesterday", null, 1, 2)
        )
        val recoveredEdit = Edit("content://fixture/recovered", 30_000L, projectName = "Sunset B-Roll")
        val noop: (String) -> Unit = {}
        activity.setContent {
            NexCutTheme(darkTheme = false) {
                HomeScreen(
                    projects = cards,
                    covers = emptyMap(),
                    enabled = true,
                    notice = null,
                    actions = HomeActions({}, noop, {}, noop, noop, noop, {}),
                    recovery = RecoveryOffer("rec-1", "Sunset B-Roll", recoveredEdit, {}, {}),
                    missingSource = MissingSourceOffer("a", "Source video is missing. Choose the video again to relink.") {}
                )
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        val content = activity.findViewById<View>(android.R.id.content)
        capture(content, "home-recovery-relink")
        val texts = collectTexts(content).joinToString("\n")
        assertTrue(texts.contains("Crash recovery available"))
        assertTrue(texts.contains("Restore draft"))
        assertTrue(texts.contains("Source video needs relinking"))
        assertTrue(texts.contains("Relink"))
        shadowOf(Looper.getMainLooper()).idle()
        controller.pause().stop().destroy()
    }

    private fun home(name: String, empty: Boolean, darkTheme: Boolean = true): android.graphics.Bitmap {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        val bitmap = picture("nightfall")
        val cards = if (empty) emptyList() else listOf(
            ProjectCard("a", "Nightfall", "2 minutes ago", 268000, 3, 4, current = true),
            ProjectCard("b", "Harbour walk", "Yesterday", 94000, 1, 2),
            ProjectCard("c", "Untitled project", "Dec 12", 31000, 1, 1),
            ProjectCard("d", "Damaged project", "Dec 9", null, 0, 1)
        )
        val noop: (String) -> Unit = {}
        activity.setContent {
            NexCutTheme(darkTheme = darkTheme) {
                HomeScreen(
                    cards,
                    mapOf("a" to bitmap, "b" to picture("harbour")),
                    true,
                    null,
                    HomeActions({}, noop, {}, noop, noop, noop, {})
                )
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        val content = activity.findViewById<View>(android.R.id.content)
        check(content.width > 0 && content.height > 0)
        val rendered = capture(content, name)
        controller.pause().stop().destroy()
        return rendered
    }

    // Split clips: cut marks on the timeline, transition chips, and an active Redo next to Undo.
    @Test @Config(qualifiers = "w360dp-h720dp-hdpi") fun split() = render("editor-split", 1f, clips = true)
    @Test @Config(qualifiers = "w800dp-h1280dp-mdpi") fun tablet() = render("editor-tablet", 1f, clips = true)
    @Test @Config(qualifiers = "w1280dp-h800dp-mdpi") fun landscapeTablet() = render("editor-landscape-tablet", 1f, clips = true)
    @Test @Config(qualifiers = "w1280dp-h800dp-mdpi") fun landscapeTabletText() =
        render("editor-landscape-tablet-text", 1f, clips = true, tool = Glyph.Text)
    @Test @Config(qualifiers = "w780dp-h360dp-xhdpi") fun landscapePhone() = render("editor-landscape-phone", 1f, clips = true)
    @Test @Config(qualifiers = "w360dp-h720dp-hdpi") fun phoneText() = render("editor-text", 1f, clips = true, tool = Glyph.Text)

    @Test @Config(qualifiers = "w360dp-h720dp-hdpi") fun phoneAdjust() = render(
        "editor-adjust", 1f, clips = true, tool = Glyph.Adjust,
        look = { it.copy(look = Look.Warm, contrast = 20) }
    )
    @Test @Config(qualifiers = "w384dp-h832dp-hdpi") fun phoneAdjustBigText() =
        render("editor-adjust-big-text", 1.5f, clips = true, tool = Glyph.Adjust)
    @Test @Config(qualifiers = "w360dp-h720dp-hdpi") fun phoneCanvas() = render(
        "editor-canvas", 1f, clips = true, tool = Glyph.Ratio,
        look = { it.copy(canvas = Canvas.Tall, title = "Swipe up") }
    )
    @Test @Config(qualifiers = "w360dp-h720dp-hdpi") fun phonePlain() =
        render("editor-plain", 1f, look = { it.copy(title = "", audio = null) })

    @Test @Config(qualifiers = "w384dp-h832dp-hdpi") fun editorLightAndKeyframes() {
        render(
            "editor-keyframes-light",
            1f,
            clips = true,
            tool = Glyph.Keyframe,
            darkTheme = false,
            look = {
                it.withKeyframe(
                    KeyframeProperty.Scale,
                    Keyframe(0L, 1.0f, EasingType.CubicBezier, CubicBezierCurve.EaseInOut)
                ).withKeyframe(
                    KeyframeProperty.Scale,
                    Keyframe(42_000L, 1.25f, EasingType.EaseInOut)
                )
            }
        )
        render(
            "editor-keyframes-dark",
            1f,
            clips = true,
            tool = Glyph.Keyframe,
            darkTheme = true,
            look = {
                it.withKeyframe(
                    KeyframeProperty.Scale,
                    Keyframe(0L, 1.0f, EasingType.EaseInOut)
                )
            }
        )
    }

    @Test @Config(qualifiers = "w384dp-h832dp-hdpi") fun editorLayersAndMaskPanels() {
        render(
            "editor-mask-transition",
            1f,
            clips = false,
            tool = Glyph.Mask,
            darkTheme = true,
            look = {
                it.split(0, 30_000L)!!
                    .copy(mask = MaskSpec(MaskShape.Rectangle, feather = 0.06f), blendMode = BlendMode.Overlay)
                    .setClipTransition(1, Transition(TransitionType.CrossFade, 500L))!!
            }
        )
        render(
            "editor-layers",
            1f,
            clips = false,
            tool = Glyph.Layers,
            darkTheme = false,
            look = {
                it.addLayer(Layer("l1", LayerKind.Text, "Summer", 0L, 12_000L, text = "Summer Roadtrip"))!!
                    .addLayer(Layer("l2", LayerKind.Shape, "Badge", 4_000L, 18_000L, shapeKind = ShapeKind.Pill))!!
            }
        )
    }

    // The size of a Galaxy S25 FE screen, with normal and large text.
    @Test @Config(qualifiers = "w384dp-h832dp-hdpi") fun exportSheet() = export("export-options", 1f)
    @Test @Config(qualifiers = "w384dp-h832dp-hdpi") fun exportSheetBigText() = export("export-options-big-text", 1.3f)

    @Test @Config(qualifiers = "w384dp-h832dp-hdpi") fun exportSheetGatedAndSupportedStates() {
        val probe = SourceProbe(3840, 2160, SourceFacts(2160, 120.0), true)

        // Device 1: capped at 1080p@60 -> 2K@120 and 4K@60 show honest hardware gate reasons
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
        val gatedTexts = renderExport(probe, ExportSettings(1080, 60, false, 60), darkTheme = false, name = "export-gated-light")
        assertTrue(gatedTexts.contains("2K · 120 fps"))
        assertTrue(gatedTexts.contains("4K · 60 fps"))
        assertTrue(gatedTexts.contains("hardware encoder"))
        assertTrue(gatedTexts.contains("Free · No watermark · Export stays on your device"))

        // Device 2: flagship hardware HEVC -> 2K@120 & 4K@60 selectable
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
        val okTexts = renderExport(probe, ExportSettings(2160, 60, true, 75), darkTheme = true, name = "export-4k60-dark")
        assertTrue(okTexts.contains("3840×2160"))
        assertTrue(okTexts.contains("Free · No watermark · Export stays on your device"))
    }

    private fun renderExport(probe: SourceProbe, settings: ExportSettings, darkTheme: Boolean, name: String): String {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        val choices = ExportChoices(probe)
        activity.setContent {
            NexCutTheme(darkTheme = darkTheme) {
                Column(Modifier.fillMaxSize().padding(16.dp)) {
                    ExportOptions(choices, settings, 30_000L, true, {}) {}
                }
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        val content = activity.findViewById<View>(android.R.id.content)
        capture(content, name)
        val texts = collectTexts(content).joinToString("\n")
        shadowOf(Looper.getMainLooper()).idle()
        controller.pause().stop().destroy()
        return texts
    }

    private fun export(name: String, fontScale: Float) {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        val choices = ExportChoices(SourceProbe(9, 16, SourceFacts(720, 30.0), true))
        activity.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                NexCutTheme {
                    Column(Modifier.fillMaxSize().padding(20.dp)) {
                        androidx.compose.foundation.layout.Row(
                            Modifier.padding(16.dp),
                            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)
                        ) {
                            Stat("1080p", "1080×1920", Modifier.weight(1f))
                            Stat("30 fps", "H.264", Modifier.weight(1f))
                            Stat("151 MB", "At most", Modifier.weight(1f))
                        }
                        ExportOptions(choices, ExportSettings(1080, null, false, 60), 19000, true, {}) {}
                    }
                }
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        capture(activity.findViewById(android.R.id.content), name)
        controller.pause().stop().destroy()
    }

    @Test @Config(qualifiers = "w360dp-h820dp-hdpi") fun homeCloud() {
        val base = dev.nexcut.studio.account.CloudState(
            servers = listOf("https://pc.example.com"),
            online = mapOf("https://pc.example.com" to "Desk PC")
        )
        cloud("cloud-sign-in", base.copy(signIn = setOf("google", "microsoft", "email")))
        cloud("cloud-signed-in", base.copy(email = "you@example.com", message = "3 projects saved to 1 of 1 servers"))
    }

    private fun cloud(name: String, state: dev.nexcut.studio.account.CloudState) {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        dev.nexcut.studio.account.Cloud.show(state)
        activity.setContent {
            NexCutTheme {
                Column(
                    Modifier.fillMaxSize().padding(16.dp),
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)
                ) { dev.nexcut.studio.account.CloudCard() }
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        capture(activity.findViewById(android.R.id.content), name)
        controller.pause().stop().destroy()
    }

    private fun render(
        name: String,
        fontScale: Float,
        empty: Boolean = false,
        clips: Boolean = false,
        tool: Glyph? = null,
        darkTheme: Boolean = true,
        look: (Edit) -> Edit = { it }
    ) {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        val bitmap = picture("nightfall")
        val whole = look(Edit("content://fixture", 268000, title = "Into the night", audio = "content://track"))
        val edit = if (!clips) whole else requireNotNull(requireNotNull(whole.split(0, 30000)).split(1, 90000))
        val random = Random(11)
        val wave = Wave(
            FloatArray(2048) { (0.25f + 0.75f * random.nextFloat()) * (0.35f + 0.65f * kotlin.math.abs(kotlin.math.sin(it / 90f))) },
            edit.length
        )
        val actions = EditorActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})
        activity.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                NexCutTheme(darkTheme = darkTheme) {
                    EditorScreen(
                        if (empty) null else edit,
                        if (empty) "Cutvia Mobile" else "Nightfall",
                        if (empty) "Projects" else "Saved · just now",
                        !empty,
                        true,
                        false,
                        1f,
                        { 42000L },
                        emptySet(),
                        List(12) { bitmap },
                        wave,
                        actions,
                        canRedo = clips,
                        selected = tool ?: Glyph.Edit,
                        panel = tool?.let { t -> { QuickControls(t, edit, {}, {}, 1f, {}) {} } }
                    ) {
                        Image(bitmap.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    }
                }
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        val content = activity.findViewById<View>(android.R.id.content)
        check(content.width > 0 && content.height > 0)
        capture(content, name)
        controller.pause().stop().destroy()
    }
}
