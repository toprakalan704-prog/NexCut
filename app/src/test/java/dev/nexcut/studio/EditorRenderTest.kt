package dev.nexcut.studio

import android.graphics.BitmapFactory
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import dev.nexcut.studio.editor.*
import dev.nexcut.studio.ui.theme.NexCutTheme
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.Shadows.shadowOf
import java.io.File
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], qualifiers = "w480dp-h853dp-hdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EditorRenderTest {
    /** Draws the view for real; the image is kept only with -PrecordEditor=true. */
    private fun capture(view: View, name: String) {
        val bitmap = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bitmap))
        val colors = (0 until 400).mapTo(HashSet()) { bitmap.getPixel(it * 7919 % view.width, it * 104729 % view.height) }
        check(colors.size > 3) { "$name rendered blank" }
        if (System.getProperty("editor.record") != "true") return
        File(System.getProperty("editor.renders"), "$name.png").outputStream().use {
            check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
        }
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
    // Home: project library with the open project marked, covers and the first-run empty state.
    @Test @Config(qualifiers = "w360dp-h760dp-hdpi") fun home() = home("home", false)
    @Test @Config(qualifiers = "w360dp-h640dp-hdpi") fun homeEmpty() = home("home-empty", true)
    @Test @Config(qualifiers = "w800dp-h1280dp-mdpi") fun homeTablet() = home("home-tablet", false)
    @Test @Config(qualifiers = "w1280dp-h800dp-mdpi") fun homeLandscape() = home("home-landscape-tablet", false)

    private fun home(name: String, empty: Boolean) {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        val bitmap = picture("nightfall")
        val cards = if (empty) emptyList() else listOf(
            ProjectCard("a", "Nightfall", "2 minutes ago", 268000, 3, 4, current = true),
            ProjectCard("b", "Harbour walk", "Yesterday", 94000, 1, 2),
            ProjectCard("c", "Untitled project", "Dec 12", 31000, 1, 1),
            ProjectCard("d", "Damaged project", "Dec 9", null, 0, 1))
        val noop: (String) -> Unit = {}
        activity.setContent {
            NexCutTheme {
                HomeScreen(cards, mapOf("a" to bitmap, "b" to picture("harbour")), true, null,
                    HomeActions({}, noop, {}, noop, noop, noop, {}))
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        val content = activity.findViewById<View>(android.R.id.content)
        check(content.width > 0 && content.height > 0)
        capture(content, name)
        controller.pause().stop().destroy()
    }
    // Split clips: cut marks on the timeline, Split in the transport row and an active Redo next to Undo.
    @Test @Config(qualifiers = "w360dp-h720dp-hdpi") fun split() = render("editor-split", 1f, clips = true)
    @Test @Config(qualifiers = "w800dp-h1280dp-mdpi") fun tablet() = render("editor-tablet", 1f, clips = true)
    // Landscape: tablet with the timeline, tablet with the Text tool open, and a phone on its side.
    @Test @Config(qualifiers = "w1280dp-h800dp-mdpi") fun landscapeTablet() = render("editor-landscape-tablet", 1f, clips = true)
    @Test @Config(qualifiers = "w1280dp-h800dp-mdpi") fun landscapeTabletText() =
        render("editor-landscape-tablet-text", 1f, clips = true, tool = Glyph.Text)
    @Test @Config(qualifiers = "w780dp-h360dp-xhdpi") fun landscapePhone() = render("editor-landscape-phone", 1f, clips = true)
    @Test @Config(qualifiers = "w360dp-h720dp-hdpi") fun phoneText() = render("editor-text", 1f, clips = true, tool = Glyph.Text)

    @Test @Config(qualifiers = "w360dp-h720dp-hdpi") fun phoneAdjust() = render("editor-adjust", 1f, clips = true, tool = Glyph.Adjust,
        look = { it.copy(look = Look.Warm, contrast = 20) })
    @Test @Config(qualifiers = "w384dp-h832dp-hdpi") fun phoneAdjustBigText() = render("editor-adjust-big-text", 1.5f, clips = true, tool = Glyph.Adjust)
    @Test @Config(qualifiers = "w360dp-h720dp-hdpi") fun phoneCanvas() = render("editor-canvas", 1f, clips = true, tool = Glyph.Ratio,
        look = { it.copy(canvas = Canvas.Tall, title = "Swipe up") })
    @Test @Config(qualifiers = "w360dp-h720dp-hdpi") fun phonePlain() = render("editor-plain", 1f, look = { it.copy(title = "", audio = null) })

    // The size of a Galaxy S25 FE screen, with normal and large text.
    @Test @Config(qualifiers = "w384dp-h832dp-hdpi") fun exportSheet() = export("export-options", 1f)
    @Test @Config(qualifiers = "w384dp-h832dp-hdpi") fun exportSheetBigText() = export("export-options-big-text", 1.3f)

    private fun export(name: String, fontScale: Float) {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        val choices = ExportChoices(SourceProbe(9, 16, SourceFacts(720, 30.0), true))
        activity.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                NexCutTheme { androidx.compose.foundation.layout.Column(Modifier.fillMaxSize().padding(20.dp)) {
                    // The test machine has no encoder, so nothing is recommended there. Same three boxes as that card.
                    androidx.compose.foundation.layout.Row(Modifier.padding(16.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                        Stat("1080p", "1080×1920", Modifier.weight(1f)); Stat("30 fps", "H.264", Modifier.weight(1f)); Stat("151 MB", "At most", Modifier.weight(1f)) }
                    ExportOptions(choices, ExportSettings(1080, null, false, 60), 19000, true, {}) {} } }
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        capture(activity.findViewById(android.R.id.content), name)
        controller.pause().stop().destroy()
    }

    @Test @Config(qualifiers = "w360dp-h820dp-hdpi") fun homeCloud() {
        val base = dev.nexcut.studio.account.CloudState(servers = listOf("https://pc.example.com"), online = mapOf("https://pc.example.com" to "Desk PC"))
        cloud("cloud-sign-in", base.copy(signIn = setOf("google", "microsoft", "email")))
        cloud("cloud-signed-in", base.copy(email = "you@example.com", message = "3 projects saved to 1 of 1 servers"))
    }

    private fun cloud(name: String, state: dev.nexcut.studio.account.CloudState) {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        dev.nexcut.studio.account.Cloud.show(state)
        activity.setContent { NexCutTheme { androidx.compose.foundation.layout.Column(Modifier.fillMaxSize().padding(16.dp),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) { dev.nexcut.studio.account.CloudCard() } } }
        shadowOf(Looper.getMainLooper()).idle()
        capture(activity.findViewById(android.R.id.content), name)
        controller.pause().stop().destroy()
    }

    private fun render(name: String, fontScale: Float, empty: Boolean = false, clips: Boolean = false,
                       tool: Glyph? = null, look: (Edit) -> Edit = { it }) {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        // Our own drawing (docs/sample) and synthetic peaks exist only in this test source set.
        val bitmap = picture("nightfall")
        val whole = look(Edit("content://fixture",268000,title="Into the night", audio="content://track"))
        val edit = if (!clips) whole else requireNotNull(requireNotNull(whole.split(0, 30000)).split(1, 90000))
        val random = Random(11)
        val wave = Wave(FloatArray(2048) { (0.25f + 0.75f * random.nextFloat()) * (0.35f + 0.65f * kotlin.math.abs(kotlin.math.sin(it / 90f))) }, edit.length)
        val actions = EditorActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})
        activity.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                NexCutTheme {
                    EditorScreen(if (empty) null else edit, if (empty) "Cutvia Mobile" else "Nightfall",
                        if (empty) "Projects" else "Saved · just now", !empty, true, false, 1f,
                        { 42000L }, emptySet(), List(12) { bitmap }, wave, actions, canRedo = clips,
                        selected = tool ?: Glyph.Edit,
                        panel = tool?.let { t -> { QuickControls(t, edit, {}, {}, 1f, {}) {} } }) {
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
