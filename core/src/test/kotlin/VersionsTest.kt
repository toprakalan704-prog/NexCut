package dev.nexcut.studio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionsTest {
    @Test fun ordersNumbersAndStages() {
        assertTrue(Versions.isNewer("0.2.0-alpha02", "0.2.0-alpha01"))
        assertTrue(Versions.isNewer("v0.2.0", "0.2.0-rc1"))
        assertTrue(Versions.isNewer("0.2.0-beta1", "0.2.0-alpha09"))
        assertTrue(Versions.isNewer("0.10.0", "0.9.9"))
        assertFalse(Versions.isNewer("0.2.0-alpha01", "0.2.0-alpha01"))
        assertFalse(Versions.isNewer("0.1.9", "0.2.0-alpha01"))
        assertFalse(Versions.isNewer("garbage", "0.2.0"))
    }

    @Test fun localBuildSuffixRanksAsItsPreRelease() {
        // Box builds are named like 0.2.0-alpha01-rev2: same rank as alpha01 for the update check.
        assertFalse(Versions.isNewer("0.2.0-alpha01", "0.2.0-alpha01-rev2"))
        assertFalse(Versions.isNewer("0.2.0-alpha01-rev2", "0.2.0-alpha01"))
        assertTrue(Versions.isNewer("0.2.0-alpha02", "0.2.0-alpha01-rev2"))
        assertTrue(Versions.isNewer("0.2.0", "0.2.0-alpha01-rev2"))
    }

    @Test fun readsProductVersionFromNotes() {
        val notes = "Cutvia Mobile 0.2.0-alpha02\nCutvia Studio: v0.5.1\n"
        assertEquals("0.2.0-alpha02", Versions.forProduct("Cutvia Mobile", "v0.5.1", notes))
        assertEquals("0.5.1", Versions.forProduct("Cutvia Studio", "v0.5.1", notes))
        assertEquals("0.3.0", Versions.forProduct("Cutvia Mobile", "v0.3.0", "No product lines"))
        assertEquals(
            "0.2.0-alpha03",
            Versions.forProduct(
                "NexCut Mobile",
                "test-2026-12-16",
                "| `NexCut-Mobile.apk` | NexCut Mobile, Android 8+ | 0.2.0-alpha03-rev4 (versionCode 11) |",
            ),
        )
        assertEquals(null, Versions.forProduct("Cutvia Mobile", "test-2026-12-16", "No product lines"))
    }
}
