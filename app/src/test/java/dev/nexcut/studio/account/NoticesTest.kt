package dev.nexcut.studio.account

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class NoticesTest {
    @Test fun everyShippedDependencyGroupHasANotice() {
        val gradle = File("build.gradle").takeIf { it.exists() } ?: File("app/build.gradle")
        val groups = Regex("""^\s*implementation\s+(?:platform\()?["']([\w.\-]+):""", RegexOption.MULTILINE)
            .findAll(gradle.readText()).map { it.groupValues[1] }.toSet()
        assertTrue("no dependencies found in ${gradle.absolutePath}", groups.isNotEmpty())
        val covered = notices.map { it.group }
        groups.forEach { group ->
            assertTrue("$group has no open-source notice", covered.any { group == it || group.startsWith("$it.") })
        }
    }

    @Test fun noticesAreComplete() {
        notices.forEach { assertTrue(it.name.isNotBlank() && it.licence.isNotBlank() && it.url.startsWith("https://")) }
    }
}
