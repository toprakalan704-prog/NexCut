package dev.nexcut.studio

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

// UTF-8 text decoded as Windows-1252 and saved again ("\u00e2\u20ac\u00a6" instead of "\u2026")
// shipped once in a user-visible string. Fail if that pattern reappears in app or core sources.
class SourceTextTest {
    @Test fun noDoubleEncodedUtf8InSources() {
        val app = File("src").absoluteFile.takeIf { it.isDirectory } ?: File("app/src").absoluteFile
        val roots = listOf(app, File(app.parentFile.parentFile, "core/src"))
        assertTrue("Source roots not found: $roots", roots.all { it.isDirectory })
        val bad = Regex("\u00e2\u20ac|\u00c3[\u0080-\u00bf]|\u00c2[\u00a0-\u00bf]")
        val hits = roots.flatMap { root ->
            root.walk().filter { it.isFile && it.extension in setOf("kt", "xml") }
                .flatMap { f -> f.readLines().mapIndexedNotNull { i, line ->
                    if (bad.containsMatchIn(line)) "${f.path}:${i + 1}" else null } }.toList()
        }
        assertTrue("Double-encoded UTF-8 found: $hits", hits.isEmpty())
    }
}
