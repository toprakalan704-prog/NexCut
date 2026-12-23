package dev.nexcut.studio.ui.theme

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.sp
import dev.nexcut.studio.R

// Cutvia brand tokens, see design/BRAND.md. Same values as windows/App.xaml and site/site.css.
// White, green, black and dark blue. Red is only ever used for deleting.
val Accent = Color(0xFF2FD08C)
val OnAccent = Color(0xFF04160E)
val Navy = Color(0xFF1D4A86)
val NavyDeep = Color(0xFF0F2747)
val Background = Color(0xFF05080F)
val SurfaceColor = Color(0xFF0B1424)
val Raised = Color(0xFF14213A)
val Outline = Color(0xFF243757)
val Ink = Color(0xFFF6F9FD)
val Muted = Color(0xFFA3B3CC)
val Mint = Color(0xFF9BEBCB)
val Sky = Color(0xFF8DB9FF)
val Danger = Color(0xFFFF8A8A)

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun manrope(weight: Int) = Font(R.font.manrope, weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)))
@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun inter(weight: Int) = Font(R.font.inter, weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)))

val Heading = FontFamily(manrope(700), manrope(800))
val Body = FontFamily(inter(400), inter(500), inter(600), inter(700))

@Composable
fun NexCutTheme(content: @Composable () -> Unit) {
    val body = TextStyle(fontFamily = Body, fontSize = 14.sp, lineHeight = 20.sp)
    val title = body.copy(fontFamily = Heading, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 23.sp, letterSpacing = (-0.2).sp)
    MaterialTheme(
        colorScheme = darkColorScheme(primary = Accent, onPrimary = OnAccent,
            primaryContainer = NavyDeep, onPrimaryContainer = Ink,
            secondary = Sky, onSecondary = Background, secondaryContainer = NavyDeep, onSecondaryContainer = Ink,
            tertiary = Mint, background = Background, onBackground = Ink,
            surface = SurfaceColor, onSurface = Ink, surfaceVariant = Raised, onSurfaceVariant = Muted,
            surfaceContainerHighest = Raised, surfaceContainerHigh = Raised, surfaceContainer = SurfaceColor,
            surfaceContainerLow = SurfaceColor, outline = Outline, outlineVariant = Outline, error = Danger),
        typography = Typography(bodyLarge = body, bodyMedium = body, bodySmall = body.copy(fontSize = 12.sp, lineHeight = 16.sp),
            headlineSmall = title.copy(fontSize = 22.sp, lineHeight = 27.sp, fontWeight = FontWeight.ExtraBold),
            titleLarge = title, titleMedium = title.copy(fontSize = 16.sp, lineHeight = 21.sp),
            labelLarge = body.copy(fontWeight = FontWeight.SemiBold), labelMedium = body.copy(fontSize = 12.sp, lineHeight = 16.sp)),
        content = { Surface(color = Background, contentColor = Ink, content = content) }
    )
}
