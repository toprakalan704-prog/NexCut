package dev.nexcut.studio.ui.theme

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.sp
import dev.nexcut.studio.R

val Background = Color(0xFF121016)
val SurfaceColor = Color(0xFF1E1A24)
val Primary = Color(0xFF9B7DFF)
val Ink = Color(0xFFF3F0F7)
val Muted = Color(0xFFBDB7C9)
val Outline = Color(0xFF393542)
val Lavender = Color(0xFFC9B6FF)
val Pink = Color(0xFFEF609D)
val Action = Color(0xFF7646D6)
@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
val Heading = FontFamily(Font(R.font.spacegrotesk, weight = FontWeight.Bold,
    variationSettings = FontVariation.Settings(FontVariation.weight(700))))
val Body = FontFamily(Font(R.font.inter))

@Composable
fun NexCutTheme(content: @Composable () -> Unit) {
    val body = TextStyle(fontFamily = Body, fontSize = 14.sp, lineHeight = 18.sp)
    val title = body.copy(fontFamily = Heading, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 22.sp)
    MaterialTheme(
        colorScheme = darkColorScheme(primary = Primary, onPrimary = Background,
            background = Background, surface = SurfaceColor, onBackground = Ink,
            onSurface = Ink, secondary = Lavender, outline = Outline),
        typography = Typography(bodyLarge = body, bodyMedium = body, titleLarge = title,
            titleMedium = title, labelLarge = body.copy(fontWeight = FontWeight.Medium)),
        content = { Surface(color = Background, contentColor = Ink, content = content) }
    )
}
