package com.yashpandit.eventradar.ui.theme

import android.content.Context
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class ThemeMode(val label: String, val prefValue: String) {
    SYSTEM("System", "system"),
    LIGHT("Light", "light"),
    DARK("Dark", "dark");

    companion object {
        fun fromPref(raw: String?): ThemeMode =
            entries.firstOrNull { it.prefValue == raw } ?: SYSTEM
    }
}

object ThemePreferences {
    private const val PREFS_NAME = "event_radar_appearance"
    private const val KEY_THEME_MODE = "theme_mode"

    fun load(context: Context): ThemeMode {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_THEME_MODE, ThemeMode.SYSTEM.prefValue)
        return ThemeMode.fromPref(raw)
    }

    fun save(context: Context, mode: ThemeMode) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_THEME_MODE, mode.prefValue)
            .apply()
    }
}

// Fixed brand colors used outside light/dark toggling (e.g., always-dark splash).
object RadarSplashTokens {
    val Background = Color(0xFF111111)
    val Accent = Color(0xFFE86F3E)
    val Text = Color(0xFFF3EEE3)
    val MutedText = Color(0xFFA8A29A)
    val Core = Color(0xFFFFB698)
}

// Shape tokens defined in one place.
object RadarRadii {
    val Badge = RoundedCornerShape(8.dp)
    val Chip = RoundedCornerShape(12.dp)
    val Button = RoundedCornerShape(16.dp)
    val Card = RoundedCornerShape(20.dp)
    val SheetTop = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    val Dialog = RoundedCornerShape(28.dp)
    val Pill = RoundedCornerShape(999.dp)
}

val RadarShapes = Shapes(
    extraSmall = RadarRadii.Badge,
    small = RadarRadii.Chip,
    medium = RadarRadii.Button,
    large = RadarRadii.Card,
    extraLarge = RadarRadii.Dialog
)

// Single Typography scale used everywhere. Minimum text size is 12sp.
val RadarTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 38.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.4).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.3).sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.sp
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.1.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.15.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.15.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.25.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.2.sp
    )
)

// Exact Cream / Ink Black / Burnt Orange tokens (dynamic color OFF).
private val LightRadarColorScheme = lightColorScheme(
    primary = Color(0xFF111111),
    onPrimary = Color(0xFFF3EEE3),
    primaryContainer = Color(0xFFE4DDD0),
    onPrimaryContainer = Color(0xFF111111),
    secondary = Color(0xFF59554E),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE4DDD0),
    onSecondaryContainer = Color(0xFF111111),
    tertiary = Color(0xFFD9541E),
    onTertiary = Color(0xFF111111),
    tertiaryContainer = Color(0xFFFBE6DC),
    onTertiaryContainer = Color(0xFF8C310C),
    background = Color(0xFFF3EEE3),
    onBackground = Color(0xFF111111),
    surface = Color(0xFFF3EEE3),
    onSurface = Color(0xFF111111),
    surfaceVariant = Color(0xFFE4DDD0),
    onSurfaceVariant = Color(0xFF59554E),
    surfaceDim = Color(0xFFE4DDD0),
    surfaceBright = Color(0xFFFFFDF8),
    surfaceContainerLowest = Color(0xFFFFFDF8),
    surfaceContainerLow = Color(0xFFFAF7F0),
    surfaceContainer = Color(0xFFF7F3EA),
    surfaceContainerHigh = Color(0xFFEDE7DB),
    surfaceContainerHighest = Color(0xFFE4DDD0),
    surfaceTint = Color(0xFF111111),
    outline = Color(0xFF7A746A),
    outlineVariant = Color(0xFFD6CFC2),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
    inverseSurface = Color(0xFF111111),
    inverseOnSurface = Color(0xFFF3EEE3),
    inversePrimary = Color(0xFFF3EEE3),
    scrim = Color(0xFF000000)
)

private val DarkRadarColorScheme = darkColorScheme(
    primary = Color(0xFFF3EEE3),
    onPrimary = Color(0xFF111111),
    primaryContainer = Color(0xFF302E2B),
    onPrimaryContainer = Color(0xFFF3EEE3),
    secondary = Color(0xFFCFC8BC),
    onSecondary = Color(0xFF111111),
    secondaryContainer = Color(0xFF2B2A27),
    onSecondaryContainer = Color(0xFFF3EEE3),
    tertiary = Color(0xFFE86F3E),
    onTertiary = Color(0xFF111111),
    tertiaryContainer = Color(0xFF3D2115),
    onTertiaryContainer = Color(0xFFFFB698),
    background = Color(0xFF111111),
    onBackground = Color(0xFFF3EEE3),
    surface = Color(0xFF111111),
    onSurface = Color(0xFFF3EEE3),
    surfaceVariant = Color(0xFF302E2B),
    onSurfaceVariant = Color(0xFFA8A29A),
    surfaceDim = Color(0xFF111111),
    surfaceBright = Color(0xFF302E2B),
    surfaceContainerLowest = Color(0xFF0C0C0C),
    surfaceContainerLow = Color(0xFF1A1918),
    surfaceContainer = Color(0xFF201F1D),
    surfaceContainerHigh = Color(0xFF272624),
    surfaceContainerHighest = Color(0xFF302E2B),
    surfaceTint = Color(0xFFF3EEE3),
    outline = Color(0xFF837D74),
    outlineVariant = Color(0xFF383531),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFF9DEDC),
    inverseSurface = Color(0xFFF3EEE3),
    inverseOnSurface = Color(0xFF111111),
    inversePrimary = Color(0xFF111111),
    scrim = Color(0xFF000000)
)

val LocalIsDarkTheme = staticCompositionLocalOf { false }

data class RadarGlassTokens(
    val barTintAlpha: Float,
    val fallbackBarTintAlpha: Float,
    val blurRadius: Dp,
    val cardFill: Color,
    val edgeTop: Color,
    val edgeBottom: Color,
    val cardNeedsOutlineVariant: Boolean,
    val sheetAlpha: Float,
    val fallbackSheetAlpha: Float,
    val bgGlowPrimary: Color,
    val bgGlowSecondary: Color
)

// Raised bar tint opacity from 75%/70% to 85%/88% so onSurfaceVariant stays >= 4.5:1
// even directly over a solid ink/cream score pill scrolling underneath.
// Sheets/dialogs use sheetAlpha only when cross-window blur is enabled; otherwise solid.
private val LightGlassTokens = RadarGlassTokens(
    barTintAlpha = 0.85f,
    fallbackBarTintAlpha = 0.95f,
    blurRadius = 24.dp,
    cardFill = Color(0xFFFFFDF8).copy(alpha = 0.70f),
    edgeTop = Color(0xFFFFFFFF).copy(alpha = 0.80f),
    edgeBottom = Color(0xFFFFFFFF).copy(alpha = 0.20f),
    cardNeedsOutlineVariant = true,
    sheetAlpha = 0.94f,
    fallbackSheetAlpha = 1.0f,
    bgGlowPrimary = Color(0xFFFFFDF8).copy(alpha = 0.85f),
    bgGlowSecondary = Color(0xFFD6CEC0).copy(alpha = 0.65f)
)

private val DarkGlassTokens = RadarGlassTokens(
    barTintAlpha = 0.88f,
    fallbackBarTintAlpha = 0.95f,
    blurRadius = 24.dp,
    cardFill = Color(0xFFF3EEE3).copy(alpha = 0.06f),
    edgeTop = Color(0xFFFFFFFF).copy(alpha = 0.18f),
    edgeBottom = Color(0xFFFFFFFF).copy(alpha = 0.04f),
    cardNeedsOutlineVariant = false,
    sheetAlpha = 0.94f,
    fallbackSheetAlpha = 1.0f,
    bgGlowPrimary = Color(0xFF282623).copy(alpha = 0.90f),
    bgGlowSecondary = Color(0xFF1F1D1B).copy(alpha = 0.80f)
)

val LocalRadarGlass = staticCompositionLocalOf { LightGlassTokens }

/**
 * Single visual identity: Cream, Ink Black, and Burnt Orange with frosted glass tokens.
 * Dynamic color is intentionally OFF so every device matches the brand system.
 */
@Composable
fun EventRadarTheme(
    darkTheme: Boolean,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkRadarColorScheme else LightRadarColorScheme
    val glassTokens = if (darkTheme) DarkGlassTokens else LightGlassTokens
    val selectionColors = TextSelectionColors(
        handleColor = colorScheme.tertiary,
        backgroundColor = colorScheme.tertiary.copy(alpha = 0.24f)
    )
    CompositionLocalProvider(
        LocalIsDarkTheme provides darkTheme,
        LocalRadarGlass provides glassTokens,
        LocalTextSelectionColors provides selectionColors
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = RadarTypography,
            shapes = RadarShapes,
            content = content
        )
    }
}
