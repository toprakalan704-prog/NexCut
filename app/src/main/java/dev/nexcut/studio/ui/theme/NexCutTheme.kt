package dev.nexcut.studio.ui.theme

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
 * Cutvia v2 — "Obsidian Signal" design tokens (Dark-first with calibrated Studio Paper Light theme).
 * Color-neutral OLED darkroom prevents tinting color grading/chroma key, paired with semantic multi-track
 * colors so Video, Audio, Text, Stickers, Effects, Keyframes, and Beat Markers scan at a glance.
 */
@Immutable
data class CutviaColors(
    val isDark: Boolean,
    val accent: Color,
    val onAccent: Color,
    val accentSoft: Color,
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
    val danger: Color,
    val trackAudio: Color,
    val trackAudioBg: Color,
    val trackText: Color,
    val trackTextBg: Color,
    val trackFx: Color,
    val trackFxBg: Color,
    val trackSticker: Color,
    val trackStickerBg: Color,
    val trackKeyframe: Color
)

val SignalCoral = Color(0xFFFF5E4D)
val SignalVermilionLight = Color(0xFFDC3B2A)

val DarkCutviaColors = CutviaColors(
    isDark = true,
    accent = SignalCoral,
    onAccent = Color(0xFFFFFFFF),
    accentSoft = Color(0x2EFF5E4D),
    navy = Color(0xFF232736),
    navyDeep = Color(0xFF191C27),
    background = Color(0xFF090A0E),
    surface = Color(0xFF13151D),
    raised = Color(0xFF1C1F2B),
    outline = Color(0xFF262A3A),
    ink = Color(0xFFF5F7FA),
    muted = Color(0xFF8D95A8),
    mint = Color(0xFF2DD4BF),
    sky = Color(0xFF38BDF8),
    danger = Color(0xFFFF4D5E),
    trackAudio = Color(0xFF2DD4BF),
    trackAudioBg = Color(0x2E2DD4BF),
    trackText = Color(0xFF38BDF8),
    trackTextBg = Color(0x2E38BDF8),
    trackFx = Color(0xFFA78BFA),
    trackFxBg = Color(0x2EA78BFA),
    trackSticker = Color(0xFFFB7185),
    trackStickerBg = Color(0x2EFB7185),
    trackKeyframe = Color(0xFFFBBF24)
)

val LightCutviaColors = CutviaColors(
    isDark = false,
    accent = SignalVermilionLight,
    onAccent = Color(0xFFFFFFFF),
    accentSoft = Color(0x1FDC3B2A),
    navy = Color(0xFFEAEAE4),
    navyDeep = Color(0xFFF0F0EB),
    background = Color(0xFFF6F6F3),
    surface = Color(0xFFFFFFFF),
    raised = Color(0xFFECECE7),
    outline = Color(0xFFDFDFDA),
    ink = Color(0xFF14161D),
    muted = Color(0xFF636978),
    mint = Color(0xFF0D9488),
    sky = Color(0xFF0284C7),
    danger = Color(0xFFC81E2B),
    trackAudio = Color(0xFF0D9488),
    trackAudioBg = Color(0x1F0D9488),
    trackText = Color(0xFF0284C7),
    trackTextBg = Color(0x1F0284C7),
    trackFx = Color(0xFF7C3AED),
    trackFxBg = Color(0x1F7C3AED),
    trackSticker = Color(0xFFE11D48),
    trackStickerBg = Color(0x1FE11D48),
    trackKeyframe = Color(0xFFD97706)
)

val LocalCutviaColors = staticCompositionLocalOf { DarkCutviaColors }

val IsDarkTheme: Boolean @Composable @ReadOnlyComposable get() = LocalCutviaColors.current.isDark
val Accent: Color @Composable @ReadOnlyComposable get() = LocalCutviaColors.current.accent
val OnAccent: Color @Composable @ReadOnlyComposable get() = LocalCutviaColors.current.onAccent
val AccentSoft: Color @Composable @ReadOnlyComposable get() = LocalCutviaColors.current.accentSoft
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
val TrackAudio: Color @Composable @ReadOnlyComposable get() = LocalCutviaColors.current.trackAudio
val TrackAudioBg: Color @Composable @ReadOnlyComposable get() = LocalCutviaColors.current.trackAudioBg
val TrackText: Color @Composable @ReadOnlyComposable get() = LocalCutviaColors.current.trackText
val TrackTextBg: Color @Composable @ReadOnlyComposable get() = LocalCutviaColors.current.trackTextBg
val TrackFx: Color @Composable @ReadOnlyComposable get() = LocalCutviaColors.current.trackFx
val TrackFxBg: Color @Composable @ReadOnlyComposable get() = LocalCutviaColors.current.trackFxBg
val TrackSticker: Color @Composable @ReadOnlyComposable get() = LocalCutviaColors.current.trackSticker
val TrackStickerBg: Color @Composable @ReadOnlyComposable get() = LocalCutviaColors.current.trackStickerBg
val TrackKeyframe: Color @Composable @ReadOnlyComposable get() = LocalCutviaColors.current.trackKeyframe

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun manrope(weight: Int) = Font(
    R.font.manrope,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight))
)

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun inter(weight: Int) = Font(
    R.font.inter,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight))
)

val Heading = FontFamily(manrope(700), manrope(800))
val Body = FontFamily(inter(400), inter(500), inter(600), inter(700))

private val CutviaShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp)
)

@Composable
fun NexCutTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colors = if (darkTheme) DarkCutviaColors else LightCutviaColors
    val body = TextStyle(fontFamily = Body, fontSize = 14.sp, lineHeight = 20.sp)
    val title = body.copy(
        fontFamily = Heading,
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        lineHeight = 23.sp,
        letterSpacing = (-0.3).sp
    )
    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = colors.accent, onPrimary = colors.onAccent,
            primaryContainer = colors.raised, onPrimaryContainer = colors.ink,
            secondary = colors.trackAudio, onSecondary = colors.background,
            secondaryContainer = colors.raised, onSecondaryContainer = colors.ink,
            tertiary = colors.trackKeyframe, background = colors.background, onBackground = colors.ink,
            surface = colors.surface, onSurface = colors.ink,
            surfaceVariant = colors.raised, onSurfaceVariant = colors.muted,
            surfaceContainerHighest = colors.raised, surfaceContainerHigh = colors.raised,
            surfaceContainer = colors.surface, surfaceContainerLow = colors.surface,
            outline = colors.outline, outlineVariant = colors.outline, error = colors.danger
        )
    } else {
        lightColorScheme(
            primary = colors.accent, onPrimary = colors.onAccent,
            primaryContainer = colors.raised, onPrimaryContainer = colors.ink,
            secondary = colors.trackAudio, onSecondary = colors.onAccent,
            secondaryContainer = colors.raised, onSecondaryContainer = colors.ink,
            tertiary = colors.trackKeyframe, background = colors.background, onBackground = colors.ink,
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
            shapes = CutviaShapes,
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
