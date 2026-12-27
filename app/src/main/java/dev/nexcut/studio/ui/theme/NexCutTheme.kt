package dev.nexcut.studio.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.nexcut.studio.R

/**
 * Cutvia One UI Light & Dark theme tokens with Cobalt-Indigo (#4F6BFF) accent.
 * Red ([Danger]) is used only for destructive actions or error states.
 */
@Immutable
data class CutviaColors(
    val isDark: Boolean,
    val accent: Color,
    val onAccent: Color,
    val navy: Color,
    val navyDeep: Color,
    val background: Color,
    val surface: Color,
    val raised: Color,
    val outline: Color,
    val ink: Color,
    val muted: Color,
    val mint: Color,
    val sky: Color,
    val danger: Color
)

val CobaltIndigo = Color(0xFF4F6BFF)

val LightCutviaColors = CutviaColors(
    isDark = false,
    accent = CobaltIndigo,
    onAccent = Color(0xFFFFFFFF),
    navy = Color(0xFFDCE3FF),
    navyDeep = Color(0xFFE8EDFF),
    background = Color(0xFFF4F6FA),
    surface = Color(0xFFFFFFFF),
    raised = Color(0xFFEBEFF7),
    outline = Color(0xFFD9E1F0),
    ink = Color(0xFF121726),
    muted = Color(0xFF5A657D),
    mint = Color(0xFF128759),
    sky = Color(0xFF4F6BFF),
    danger = Color(0xFFD63344)
)

val DarkCutviaColors = CutviaColors(
    isDark = true,
    accent = CobaltIndigo,
    onAccent = Color(0xFFFFFFFF),
    navy = Color(0xFF273459),
    navyDeep = Color(0xFF19223B),
    background = Color(0xFF0C1018),
    surface = Color(0xFF161C29),
    raised = Color(0xFF20283B),
    outline = Color(0xFF2A354D),
    ink = Color(0xFFF3F6FC),
    muted = Color(0xFF98A4BD),
    mint = Color(0xFF3FD698),
    sky = Color(0xFF8199FF),
    danger = Color(0xFFFF6B7A)
)

val LocalCutviaColors = staticCompositionLocalOf { DarkCutviaColors }

val IsDarkTheme: Boolean @Composable @ReadOnlyComposable get() = LocalCutviaColors.current.isDark
val Accent: Color @Composable @ReadOnlyComposable get() = LocalCutviaColors.current.accent
val OnAccent: Color @Composable @ReadOnlyComposable get() = LocalCutviaColors.current.onAccent
val Navy: Color @Composable @ReadOnlyComposable get() = LocalCutviaColors.current.navy
val NavyDeep: Color @Composable @ReadOnlyComposable get() = LocalCutviaColors.current.navyDeep
val Background: Color @Composable @ReadOnlyComposable get() = LocalCutviaColors.current.background
val SurfaceColor: Color @Composable @ReadOnlyComposable get() = LocalCutviaColors.current.surface
val Raised: Color @Composable @ReadOnlyComposable get() = LocalCutviaColors.current.raised
val Outline: Color @Composable @ReadOnlyComposable get() = LocalCutviaColors.current.outline
val Ink: Color @Composable @ReadOnlyComposable get() = LocalCutviaColors.current.ink
val Muted: Color @Composable @ReadOnlyComposable get() = LocalCutviaColors.current.muted
val Mint: Color @Composable @ReadOnlyComposable get() = LocalCutviaColors.current.mint
val Sky: Color @Composable @ReadOnlyComposable get() = LocalCutviaColors.current.sky
val Danger: Color @Composable @ReadOnlyComposable get() = LocalCutviaColors.current.danger

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun manrope(weight: Int) = Font(R.font.manrope, weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)))
@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun inter(weight: Int) = Font(R.font.inter, weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)))

val Heading = FontFamily(manrope(700), manrope(800))
val Body = FontFamily(inter(400), inter(500), inter(600), inter(700))

private val OneUiShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun NexCutTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colors = if (darkTheme) DarkCutviaColors else LightCutviaColors
    val body = TextStyle(fontFamily = Body, fontSize = 14.sp, lineHeight = 20.sp)
    val title = body.copy(
        fontFamily = Heading,
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        lineHeight = 23.sp,
        letterSpacing = (-0.2).sp
    )
    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = colors.accent, onPrimary = colors.onAccent,
            primaryContainer = colors.navyDeep, onPrimaryContainer = colors.ink,
            secondary = colors.sky, onSecondary = colors.background,
            secondaryContainer = colors.navyDeep, onSecondaryContainer = colors.ink,
            tertiary = colors.mint, background = colors.background, onBackground = colors.ink,
            surface = colors.surface, onSurface = colors.ink,
            surfaceVariant = colors.raised, onSurfaceVariant = colors.muted,
            surfaceContainerHighest = colors.raised, surfaceContainerHigh = colors.raised,
            surfaceContainer = colors.surface, surfaceContainerLow = colors.surface,
            outline = colors.outline, outlineVariant = colors.outline, error = colors.danger
        )
    } else {
        lightColorScheme(
            primary = colors.accent, onPrimary = colors.onAccent,
            primaryContainer = colors.navyDeep, onPrimaryContainer = colors.ink,
            secondary = colors.sky, onSecondary = colors.onAccent,
            secondaryContainer = colors.navyDeep, onSecondaryContainer = colors.ink,
            tertiary = colors.mint, background = colors.background, onBackground = colors.ink,
            surface = colors.surface, onSurface = colors.ink,
            surfaceVariant = colors.raised, onSurfaceVariant = colors.muted,
            surfaceContainerHighest = colors.raised, surfaceContainerHigh = colors.raised,
            surfaceContainer = colors.surface, surfaceContainerLow = colors.surface,
            outline = colors.outline, outlineVariant = colors.outline, error = colors.danger
        )
    }
    CompositionLocalProvider(LocalCutviaColors provides colors) {
        MaterialTheme(
            colorScheme = colorScheme,
            shapes = OneUiShapes,
            typography = Typography(
                bodyLarge = body,
                bodyMedium = body,
                bodySmall = body.copy(fontSize = 12.sp, lineHeight = 16.sp),
                headlineSmall = title.copy(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.ExtraBold),
                titleLarge = title,
                titleMedium = title.copy(fontSize = 16.sp, lineHeight = 21.sp),
                labelLarge = body.copy(fontWeight = FontWeight.SemiBold),
                labelMedium = body.copy(fontSize = 12.sp, lineHeight = 16.sp)
            ),
            content = { Surface(color = colors.background, contentColor = colors.ink, content = content) }
        )
    }
}
