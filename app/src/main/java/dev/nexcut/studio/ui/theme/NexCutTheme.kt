package dev.nexcut.studio.ui.theme

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.sp
import dev.nexcut.studio.R

// Brand tokens, see design/BRAND.md. Same values as windows/App.xaml.
val Gold = Color(0xFFF2C36F)
val OnGold = Color(0xFF24123F)
val BrandPurple = Color(0xFF8545E8)
val DeepPurple = Color(0xFF24123F)
val Cyan = Color(0xFF38BDF8)
val Background = Color(0xFF11111B)
val SurfaceColor = Color(0xFF1A1726)
val Raised = Color(0xFF241F35)
val Primary = BrandPurple
val Ink = Color(0xFFF4F3F7)
val Muted = Color(0xFFB3ADC6)
val Outline = Color(0xFF332D47)
val Lavender = Color(0xFFC9B6FF)
val Pink = Cyan
val Action = BrandPurple
@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
val Heading = FontFamily(Font(R.font.spacegrotesk, weight = FontWeight.Bold,
    variationSettings = FontVariation.Settings(FontVariation.weight(700))))
val Body = FontFamily(Font(R.font.inter))

@Composable
fun NexCutTheme(content: @Composable () -> Unit) {
    val body = TextStyle(fontFamily = Body, fontSize = 14.sp, lineHeight = 18.sp)
    val title = body.copy(fontFamily = Heading, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 22.sp)
    MaterialTheme(
        colorScheme = darkColorScheme(primary = Primary, onPrimary = Color.White,
            background = Background, surface = SurfaceColor, onBackground = Ink,
            onSurface = Ink, secondary = Lavender, outline = Outline,
            surfaceContainerHigh = Raised, surfaceContainer = SurfaceColor, tertiary = Gold),
        typography = Typography(bodyLarge = body, bodyMedium = body, titleLarge = title,
            titleMedium = title, labelLarge = body.copy(fontWeight = FontWeight.Medium)),
        content = { Surface(color = Background, contentColor = Ink, content = content) }
    )
}
