package com.sonora.music.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.sonora.music.R

// ---- Palette: pure black + electric neon green ----
val Neon = Color(0xFFC6FF1A)          // primary accent
val NeonSoft = Color(0xFF9BE000)      // pressed / secondary accent
val NeonGlow = Color(0x66C6FF1A)      // glow & tints
val Ink = Color(0xFF000000)           // app background
val Panel = Color(0xFF0D0D0D)         // cards, sheets
val PanelHigh = Color(0xFF161616)     // raised surfaces, mini player
val Line = Color(0xFF262626)          // hairline borders
val Muted = Color(0xFF8E8E8E)         // secondary text

private val NeonScheme = darkColorScheme(
    primary = Neon,
    onPrimary = Ink,
    primaryContainer = Color(0xFF263300),
    onPrimaryContainer = Neon,
    secondary = NeonSoft,
    onSecondary = Ink,
    // Selected chips, nav indicator, segmented buttons: solid neon with black content.
    secondaryContainer = Neon,
    onSecondaryContainer = Ink,
    tertiary = Neon,
    background = Ink,
    onBackground = Color.White,
    surface = Ink,
    onSurface = Color.White,
    // Must differ from every surfaceContainer* value: Material picks text color by matching the background color,
    // and surfaceVariant is matched first (its text color is the muted grey).
    surfaceVariant = Color(0xFF1B1B1B),
    onSurfaceVariant = Muted,
    surfaceContainerLowest = Ink,
    surfaceContainerLow = Panel,
    surfaceContainer = Panel,
    surfaceContainerHigh = PanelHigh,
    surfaceContainerHighest = Color(0xFF1E1E1E),
    surfaceTint = Color.Transparent,
    outline = Line,
    outlineVariant = Color(0xFF1C1C1C),
    error = Color(0xFFFF5A5A),
    onError = Ink,
)

// ---- Fonts (both SIL Open Font License, see licenses/) ----
val Grotesk = FontFamily(
    Font(R.font.space_grotesk_medium, FontWeight.Medium),
    Font(R.font.space_grotesk_bold, FontWeight.Bold),
)
val InterFamily = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
)

private fun display(size: Int, line: Int, tracking: Double = -0.02) =
    TextStyle(fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = size.sp, lineHeight = line.sp, letterSpacing = tracking.em)

private fun body(size: Int, line: Int, weight: FontWeight = FontWeight.Normal, tracking: Double = 0.0) =
    TextStyle(fontFamily = InterFamily, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp, letterSpacing = tracking.em)

private val NeonTypography = Typography(
    displayLarge = display(52, 56, -0.04),
    displayMedium = display(42, 46, -0.03),
    displaySmall = display(34, 38),
    headlineLarge = display(30, 36),
    headlineMedium = display(26, 32),
    headlineSmall = display(22, 28),
    titleLarge = display(20, 26, -0.01),
    titleMedium = TextStyle(fontFamily = Grotesk, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = Grotesk, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = body(16, 24),
    bodyMedium = body(14, 20),
    bodySmall = body(12, 16),
    labelLarge = body(14, 20, FontWeight.SemiBold, 0.01),
    labelMedium = body(12, 16, FontWeight.Medium, 0.02),
    labelSmall = body(11, 16, FontWeight.Medium, 0.04),
)

private val NeonShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun SonoraTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = NeonScheme, typography = NeonTypography, shapes = NeonShapes, content = content)
}
