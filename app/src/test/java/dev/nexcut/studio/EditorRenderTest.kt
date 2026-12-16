package dev.nexcut.studio

import android.graphics.BitmapFactory
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.github.takahirom.roborazzi.captureRoboImage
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
@Config(sdk = [34], qualifiers = "w480dp-h853dp-hdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EditorRenderTest {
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
    // Split clips: cut marks on the timeline, Split in the transport row and an active Redo next to Undo.
    @Test @Config(qualifiers = "w360dp-h720dp-hdpi") fun split() = render("editor-split", 1f, clips = true)

    private fun render(name: String, fontScale: Float, empty: Boolean = false, clips: Boolean = false) {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        // Neutral generated fixture and synthetic peaks exist only in this test source set.
        val bitmap = requireNotNull(javaClass.getResourceAsStream("/fixture.jpg")).use { BitmapFactory.decodeStream(it) }
        val whole = Edit("content://fixture",268000,title="Into the spiral", audio="content://track")
        val edit = if (!clips) whole else requireNotNull(requireNotNull(whole.split(0, 30000)).split(1, 90000))
        val random = Random(11)
        val wave = Wave(FloatArray(2048) { random.nextFloat() }, edit.length)
        val actions = EditorActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})
        activity.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                NexCutTheme {
                    EditorScreen(if (empty) null else edit, if (empty) "NexCut Mobile" else "Nightfall",
                        if (empty) "Projects" else "Saved · just now", !empty, true, false, 1f, false,
                        { 42000L }, emptySet(), List(12) { bitmap }, wave, actions, canRedo = clips) {
                        Image(bitmap.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    }
                }
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        val content = activity.findViewById<View>(android.R.id.content)
        check(content.width > 0 && content.height > 0)
        content.captureRoboImage(File(System.getProperty("editor.renders"), "$name.png").absolutePath)
        controller.pause().stop().destroy()
    }
}
