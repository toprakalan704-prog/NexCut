package dev.nexcut.studio.account

import android.content.Context
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UpdateCheckTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val requests = mutableListOf<String>()
    private val fake: (String) -> Update? = { repo -> requests += repo; Update("9.9.9", "https://github.com/$repo/releases/tag/v9.9.9") }

    @Before fun freshInstall() {
        context.getSharedPreferences("updates", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test fun offByDefaultAndFirstLaunchMakesNoRequest() = runBlocking {
        val updates = UpdateCheck(context, fake)
        assertFalse(UpdateCheck.DEFAULT_ENABLED)
        assertFalse(updates.enabled)
        assertNull(updates.check())
        assertTrue("No request expected on a fresh install", requests.isEmpty())
        assertFalse(context.getSharedPreferences("updates", Context.MODE_PRIVATE).contains("checkedAt"))
    }

    @Test fun userCanSwitchItOn() = runBlocking {
        UpdateCheck(context, fake).enabled = true
        val updates = UpdateCheck(context, fake)
        assertTrue(updates.enabled)
        val found = updates.check()
        assertEquals(1, requests.size)
        assertEquals("9.9.9", found?.version)
        // Second call the same day uses the cached answer.
        updates.check()
        assertEquals(1, requests.size)
        updates.enabled = false
        assertNull(UpdateCheck(context, fake).check())
        assertEquals(1, requests.size)
    }
}
