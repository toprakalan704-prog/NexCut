package dev.nexcut.studio.account

import dev.nexcut.studio.Canvas
import dev.nexcut.studio.Drafts
import dev.nexcut.studio.Edit
import androidx.core.net.toUri
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.BufferedReader
import java.io.File
import java.nio.file.Files

/** The real client against a real Home Cloud server (Node), when the Ozvia repository is checked out next to this one. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class CloudTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val drafts get() = Drafts(File(app.filesDir, "projects"))
    private val edit = Edit("content://video", 9000, title = "Hi", canvas = Canvas.Tall)
    private val a = "11111111-1111-4111-8111-111111111111"
    private val b = "22222222-2222-4222-8222-222222222222"
    private var process: Process? = null

    @Before fun setUp() { Cloud.init(app, again = true); Cloud.forget(); drafts.all().forEach { it.file.delete() } }
    @After fun tearDown() { process?.destroyForcibly(); Cloud.forget() }

    @Test fun onlyHttpsAddressesAreAccepted() {
        assertEquals(listOf("https://pc.example.com", "https://b.example:8443"),
            Cloud.parseServers("pc.example.com/\nhttps://PC.example.com\nhttps://b.example:8443/x\nhttp://plain.example\nhttps://u:p@evil.example\nnot a url"))
    }

    @Test fun loginLinksNobodyStartedDoNothing() {
        assertFalse(Cloud.finishBrowser("https://example.com".toUri()))
        assertFalse(Cloud.finishBrowser(null))
        assertTrue(Cloud.finishBrowser("cutvia://login?code=stolen".toUri()))
        assertFalse(Cloud.state.value.busy); assertNull(Cloud.state.value.email); assertFalse(Cloud.returned.value)
    }

    @Test fun verifyCodeRejectsMissingCodeSentToWithoutCallingServer() {
        val noCode = done { Cloud.verifyCode("123456") }
        assertTrue(noCode.isError)
        assertEquals("Ask for a new code", noCode.message)
        assertNull(noCode.email)

        // Even if codeServer preference exists, cancelCode() clears codeSentTo and blocks verifyCode().
        app.getSharedPreferences("home_cloud", android.content.Context.MODE_PRIVATE)
            .edit().putString("codeServer", "http://127.0.0.1:1").commit()
        Cloud.cancelCode()
        val afterCancel = done { Cloud.verifyCode("123456") }
        assertTrue(afterCancel.isError)
        assertEquals("Ask for a new code", afterCancel.message)
        assertNull(afterCancel.email)
    }

    private fun done(work: () -> Unit): CloudState {
        work()
        val end = System.currentTimeMillis() + 20_000
        while (Cloud.state.value.busy && System.currentTimeMillis() < end) Thread.sleep(20)
        return Cloud.state.value.also { assertFalse("timed out", it.busy) }
    }

    @Test fun backUpAndRestoreRoundTrip() {
        val module = listOf("../../ozvia/cloud/server.mjs", "../ozvia/cloud/server.mjs").map { File(it).canonicalFile }.firstOrNull { it.exists() }
        assumeTrue("Home Cloud server not checked out here", module != null)
        assumeTrue(runCatching { ProcessBuilder("node", "--version").start().waitFor() == 0 }.getOrDefault(false))
        val dirPath = Files.createTempDirectory("home-cloud")
        val dir = dirPath.toString().replace("\\", "/")
        val js = """
            import { createServer } from "${module!!.toURI()}";
            const s = createServer({ secret: "s".repeat(32), invited: ["me@example.com"], email: { resendKey: "x" }, dataDir: "$dir" }, { sendMail: async (_, to, code, title) => console.log(title + " " + code) });
            s.listen(0, "127.0.0.1", () => console.log(s.address().port));
        """.trimIndent()
        val script = dirPath.resolve("test-server.mjs").toFile().apply { writeText(js) }
        val p = ProcessBuilder("node", script.absolutePath).redirectError(ProcessBuilder.Redirect.INHERIT).start().also { process = it }
        val out: BufferedReader = p.inputStream.bufferedReader()
        val url = "http://127.0.0.1:" + out.readLine()

        assertEquals(setOf("email"), done { Cloud.job { Cloud.use(listOf(url)) } }.signIn)
        done { Cloud.sendCode("me@example.com") }
        val mail = out.readLine().split(" ")
        assertEquals("Cutvia", mail[0])
        assertEquals("me@example.com", done { Cloud.verifyCode(mail[1]) }.email)

        assertTrue(done { Cloud.save() }.isError) // nothing to back up yet
        drafts.save(a, edit); drafts.save(b, edit.copy(title = "Two"))
        done { Cloud.save() }.let { assertFalse(it.message, it.isError) }
        drafts.delete(a); drafts.save(b, edit.copy(title = "Newer"))
        done { Cloud.save() }.let { assertFalse(it.message, it.isError) }  // the deleted project stays backed up
        drafts.delete(b)
        done { Cloud.restore() }.let { assertFalse(it.message, it.isError); assertEquals(1, it.restored) }
        val back = drafts.all().groupBy { it.id }.mapValues { it.value.first().edit }
        assertEquals(edit, back[a]); assertEquals("Newer", back[b]?.title)

        done { Cloud.deleteData() }.let { assertNull(it.email); assertFalse(it.message, it.isError) }
    }
}
