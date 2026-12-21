package com.sonora.music.ui.theme

import android.graphics.drawable.ColorDrawable
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.LocalActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sonora.music.data.Settings
import com.sonora.music.data.ThemeMode
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.sonora.music.R

// ---- Palette: pure black + electric neon green (dark), white + neon fills and deep green text (light) ----
val Neon = Color(0xFFC6FF1A)          // neon fill (put black content on it); the accent in dark mode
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

/** Deep green: neon text on white is unreadable, so light mode uses this for accent text and icons (5.2:1 on white). */
val NeonDeep = Color(0xFF447A00)
private val Paper = Color(0xFFFFFFFF)
private val InkText = Color(0xFF0A0A0A)

private val LightScheme = lightColorScheme(
    primary = NeonDeep,
    onPrimary = Color.White,
    primaryContainer = Neon,
    onPrimaryContainer = Ink,
    secondary = Color(0xFF3A6600),
    onSecondary = Color.White,
    // Selected chips, nav indicator, segmented buttons: the same solid neon with black content as dark mode.
    secondaryContainer = Neon,
    onSecondaryContainer = Ink,
    tertiary = NeonDeep,
    onTertiary = Color.White,
    background = Paper,
    onBackground = InkText,
    surface = Paper,
    onSurface = InkText,
    // Must differ from every surfaceContainer* value (see the dark scheme).
    surfaceVariant = Color(0xFFE9E9E4),
    onSurfaceVariant = Color(0xFF5F5F5F),
    surfaceContainerLowest = Paper,
    surfaceContainerLow = Color(0xFFF5F5F1),
    surfaceContainer = Color(0xFFF5F5F1),
    surfaceContainerHigh = Color(0xFFEEEEE9),
    surfaceContainerHighest = Color(0xFFE6E6E0),
    surfaceTint = Color.Transparent,
    outline = Color(0xFFD6D6D0),
    outlineVariant = Color(0xFFE4E4DF),
    error = Color(0xFFC62828),
    onError = Color.White,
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

/** Whether the app is dark right now, from Settings → Appearance (System follows the phone). */
@Composable
fun sonoraIsDark(): Boolean {
    val mode by Settings.theme.collectAsStateWithLifecycle()
    return when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
}

@Composable
fun SonoraTheme(dark: Boolean = sonoraIsDark(), content: @Composable () -> Unit) {
    val scheme = if (dark) NeonScheme else LightScheme
    val activity = LocalActivity.current as? ComponentActivity
    if (activity != null) {
        LaunchedEffect(dark) {
            // Status bar and navigation bar icons: light on dark, dark on light, whatever the phone's own setting.
            val transparent = android.graphics.Color.TRANSPARENT
            activity.enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.auto(transparent, transparent) { dark },
                navigationBarStyle = SystemBarStyle.auto(LightNavScrim, DarkNavScrim) { dark },
            )
            activity.window.setBackgroundDrawable(ColorDrawable(scheme.background.toArgb()))
        }
    }
    MaterialTheme(colorScheme = scheme, typography = NeonTypography, shapes = NeonShapes, content = content)
}

// Scrims behind 3-button navigation (same values androidx.activity uses).
private val LightNavScrim = android.graphics.Color.argb(0xE6, 0xFF, 0xFF, 0xFF)
private val DarkNavScrim = android.graphics.Color.argb(0x80, 0x1B, 0x1B, 0x1B)
