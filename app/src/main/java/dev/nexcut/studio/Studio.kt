package dev.nexcut.studio

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import dev.nexcut.studio.ui.theme.NexCutTheme

class Studio : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { NexCutTheme { EditorScreen(this) } }
    }
}
