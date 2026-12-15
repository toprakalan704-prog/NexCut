package dev.nexcut.studio

import android.content.Context
import android.net.Uri

/** Release stub. The sample-clip generator exists only in src/debug and is never compiled here. */
internal object DevTools {
    const val available = false

    @Suppress("UNUSED_PARAMETER", "RedundantSuspendModifier")
    suspend fun sampleClip(context: Context): Uri = error("Debug builds only")
}
