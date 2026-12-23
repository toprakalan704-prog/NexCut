package dev.nexcut.studio

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dev.nexcut.studio.account.Cloud
import dev.nexcut.studio.ui.theme.NexCutTheme

class Studio : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val clear = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(clear, clear)
        Cloud.init(this)
        if (savedInstanceState == null) Cloud.finishBrowser(intent?.data)
        setContent { NexCutTheme { EditorScreen(this) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        Cloud.finishBrowser(intent.data)
    }
}
