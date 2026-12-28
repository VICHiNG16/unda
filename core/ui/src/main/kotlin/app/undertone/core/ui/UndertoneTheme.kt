package app.undertone.core.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ---------------------------------------------------------------------------
// Undertone Design System — Stitch "Onda"
// Soft obsidian & graphite surfaces, warm alabaster ink, subtle 1dp hairlines,
// organic rounded geometry, and calm sage as the single signature accent.
// ---------------------------------------------------------------------------

// Core palette (all legacy exported names preserved)
val UndertoneBg = Color(0xFF101113)
val UndertoneSurface = Color(0xFF181A1E)
val UndertoneSurfaceHigh = Color(0xFF22252A)
val UndertonePrimary = Color(0xFF9CC7B0)
val UndertoneSecondary = Color(0xFF9CC7B0)
val UndertoneWarning = Color(0xFFE5B869)
val UndertoneError = Color(0xFFE06C75)
val UndertoneTextPrimary = Color(0xFFEDEFF2)
val UndertoneTextSecondary = Color(0xFF8A8F99)

// Extended hairline & tone tokens
val UndertoneSurfaceHighest = Color(0xFF2A2E35)
val UndertoneHairline = Color(0xFF1D2026)
val UndertoneHairlineStrong = Color(0xFF282C34)
val UndertoneAccentMuted = Color(0xFF1E2A24)
val UndertoneOnPrimary = Color(0xFF0E1712)
val UndertoneWarningMuted = Color(0xFF262015)
val UndertoneErrorMuted = Color(0xFF2B181B)
val UndertoneTextTertiary = Color(0xFF5C616B)

// Spacing & geometry tokens
object UndertoneSpacing {
    val Xxs = 4.dp
    val Xs = 8.dp
    val Sm = 12.dp
    val Md = 16.dp
    val Lg = 24.dp
    val Xl = 32.dp
    val ScreenHorizontal = 16.dp
    val CardPadding = 14.dp
    val SectionGap = 20.dp
}

object UndertoneRadius {
    val Sharp = 4.dp
    val Xs = 6.dp
    val Sm = 8.dp
    val Control = 12.dp
    val Card = 16.dp
    val Modal = 20.dp
    val Pill = 999.dp
}

// Signature Stitch "Onda" typography styles
val UndertoneDisplayStyle = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontWeight = FontWeight.Medium,
    fontSize = 24.sp,
    lineHeight = 30.sp,
    letterSpacing = (-0.48).sp,
    color = UndertoneTextPrimary,
)

val UndertoneMonoStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontWeight = FontWeight.Normal,
    fontSize = 11.sp,
    lineHeight = 16.sp,
    letterSpacing = 0.22.sp,
    fontFeatureSettings = "tnum",
    color = UndertoneTextSecondary,
)

val UndertoneLabelStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontWeight = FontWeight.Medium,
    fontSize = 10.sp,
    lineHeight = 14.sp,
    letterSpacing = 0.8.sp,
    fontFeatureSettings = "tnum",
    color = UndertoneTextSecondary,
)

val UndertoneTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 32.sp,
        lineHeight = 38.sp,
        letterSpacing = (-0.64).sp,
    ),
    displayMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.52).sp,
    ),
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.48).sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.48).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.3).sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.22).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.16).sp,
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = (-0.08).sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp,
        letterSpacing = 0.05.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.24.sp,
        fontFeatureSettings = "tnum",
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Normal,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.22.sp,
        fontFeatureSettings = "tnum",
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.4.sp,
        fontFeatureSettings = "tnum",
    ),
)

val UndertoneShapes = Shapes(
    extraSmall = RoundedCornerShape(UndertoneRadius.Xs),
    small = RoundedCornerShape(UndertoneRadius.Sm),
    medium = RoundedCornerShape(UndertoneRadius.Control),
    large = RoundedCornerShape(UndertoneRadius.Card),
    extraLarge = RoundedCornerShape(UndertoneRadius.Modal),
)

private val DarkPalette = darkColorScheme(
    primary = UndertonePrimary,
    onPrimary = UndertoneOnPrimary,
    primaryContainer = UndertoneAccentMuted,
    onPrimaryContainer = UndertonePrimary,
    secondary = UndertoneSecondary,
    onSecondary = UndertoneOnPrimary,
    secondaryContainer = UndertoneAccentMuted,
    onSecondaryContainer = UndertonePrimary,
    tertiary = UndertoneWarning,
    onTertiary = UndertoneBg,
    tertiaryContainer = UndertoneWarningMuted,
    onTertiaryContainer = UndertoneWarning,
    background = UndertoneBg,
    onBackground = UndertoneTextPrimary,
    surface = UndertoneSurface,
    onSurface = UndertoneTextPrimary,
    surfaceVariant = UndertoneSurfaceHigh,
    onSurfaceVariant = UndertoneTextSecondary,
    surfaceContainerLowest = UndertoneBg,
    surfaceContainerLow = UndertoneSurface,
    surfaceContainer = UndertoneSurface,
    surfaceContainerHigh = UndertoneSurfaceHigh,
    surfaceContainerHighest = UndertoneSurfaceHighest,
    outline = UndertoneHairlineStrong,
    outlineVariant = UndertoneHairline,
    error = UndertoneError,
    onError = UndertoneBg,
    errorContainer = UndertoneErrorMuted,
    onErrorContainer = UndertoneError,
)

@Composable
fun UndertoneTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkPalette,
        typography = UndertoneTypography,
        shapes = UndertoneShapes,
        content = content,
    )
}
