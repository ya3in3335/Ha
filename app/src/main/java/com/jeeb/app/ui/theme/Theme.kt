package com.jeeb.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.jeeb.app.R
import com.jeeb.app.data.prefs.ThemeMode

// ── Brand ────────────────────────────────────────────────────────────────────
val JeebGreen = Color(0xFF1D4ED8)          // deep blue
val JeebEmerald = Color(0xFF3B82F6)        // vivid blue
val JeebTeal = Color(0xFF0EA5E9)
val JeebMint = Color(0xFF93C5FD)
val JeebGreenLight = Color(0xFF8AB4FF)
val JeebAmber = Color(0xFFF5A524)
val JeebCoral = Color(0xFFFF6B5B)
val JeebViolet = Color(0xFF7C6CF2)
val JeebSky = Color(0xFF38BDF8)

/** Modern Arabic + Latin typeface (IBM Plex Sans Arabic, SIL OFL 1.1 — see docs/FONT_LICENSE_IBM_PLEX.txt). */
val PlexArabic = FontFamily(
    Font(R.font.plex_arabic_regular, FontWeight.Normal),
    Font(R.font.plex_arabic_medium, FontWeight.Medium),
    Font(R.font.plex_arabic_semibold, FontWeight.SemiBold),
    Font(R.font.plex_arabic_bold, FontWeight.Bold),
)

/** Extra, non-Material tokens: gradients and accent colours used by the modern components. */
@Immutable
data class JeebExtras(
    val heroGradient: Brush,
    val accentGradient: Brush,
    val progressGradient: Brush,
    val glass: Color,
    val glassBorder: Color,
    val cardBorder: Color,
    val shadow: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
    val info: Color,
    val violet: Color,
    val isDark: Boolean,
)

val LocalJeebExtras = staticCompositionLocalOf {
    lightExtras()
}

private fun lightExtras() = JeebExtras(
    heroGradient = Brush.linearGradient(listOf(Color(0xFF0B1E5B), Color(0xFF1D3FBF), Color(0xFF2563EB), Color(0xFF3B9BF6))),
    accentGradient = Brush.linearGradient(listOf(JeebEmerald, JeebTeal)),
    progressGradient = Brush.horizontalGradient(listOf(JeebTeal, JeebEmerald, JeebMint)),
    glass = Color.White.copy(alpha = .16f),
    glassBorder = Color.White.copy(alpha = .28f),
    cardBorder = Color(0xFF0A1630).copy(alpha = .07f),
    shadow = Color(0xFF1D3A8A).copy(alpha = .16f),
    success = Color(0xFF0E9F6E),
    warning = Color(0xFFD97706),
    danger = Color(0xFFE5484D),
    info = Color(0xFF0284C7),
    violet = JeebViolet,
    isDark = false,
)

private fun darkExtras() = JeebExtras(
    heroGradient = Brush.linearGradient(listOf(Color(0xFF050B1F), Color(0xFF0B1E5B), Color(0xFF1737A8), Color(0xFF1E56D8))),
    accentGradient = Brush.linearGradient(listOf(JeebEmerald, JeebTeal)),
    progressGradient = Brush.horizontalGradient(listOf(JeebTeal, JeebEmerald, JeebMint)),
    glass = Color.White.copy(alpha = .10f),
    glassBorder = Color.White.copy(alpha = .16f),
    cardBorder = Color.White.copy(alpha = .07f),
    shadow = Color.Black.copy(alpha = .5f),
    success = Color(0xFF34D399),
    warning = Color(0xFFFBBF24),
    danger = Color(0xFFFF6B6B),
    info = Color(0xFF38BDF8),
    violet = Color(0xFFA99BFF),
    isDark = true,
)

private val LightColors = lightColorScheme(
    primary = JeebGreen,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBE7FF),
    onPrimaryContainer = Color(0xFF0A1E5C),
    secondary = Color(0xFFB45309),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFEDD5),
    onSecondaryContainer = Color(0xFF4A2300),
    tertiary = Color(0xFF0369A1),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD7F3FB),
    onTertiaryContainer = Color(0xFF053544),
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF0B1220),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0B1220),
    surfaceVariant = Color(0xFFF1F4FA),
    onSurfaceVariant = Color(0xFF5A6478),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF8FAFD),
    surfaceContainer = Color(0xFFF3F6FB),
    surfaceContainerHigh = Color(0xFFECF1F9),
    surfaceContainerHighest = Color(0xFFE4EAF5),
    outline = Color(0xFFC6CFDE),
    outlineVariant = Color(0xFFE3E8F1),
    error = Color(0xFFD92D20),
    onError = Color.White,
    errorContainer = Color(0xFFFEE4E2),
    onErrorContainer = Color(0xFF55160C),
)

private val DarkColors = darkColorScheme(
    primary = JeebGreenLight,
    onPrimary = Color(0xFF00205F),
    primaryContainer = Color(0xFF15307A),
    onPrimaryContainer = Color(0xFFDBE7FF),
    secondary = Color(0xFFFFB648),
    onSecondary = Color(0xFF462B00),
    secondaryContainer = Color(0xFF5A3A07),
    onSecondaryContainer = Color(0xFFFFE3BC),
    tertiary = Color(0xFF7DD3EA),
    onTertiary = Color(0xFF003544),
    tertiaryContainer = Color(0xFF0D4A5C),
    onTertiaryContainer = Color(0xFFD7F3FB),
    background = Color(0xFF000000),
    onBackground = Color(0xFFEAEFF7),
    surface = Color(0xFF0B0D12),
    onSurface = Color(0xFFEAEFF7),
    surfaceVariant = Color(0xFF181C24),
    onSurfaceVariant = Color(0xFFA3ADBF),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF080A0E),
    surfaceContainer = Color(0xFF0E1117),
    surfaceContainerHigh = Color(0xFF151922),
    surfaceContainerHighest = Color(0xFF1C212C),
    outline = Color(0xFF3A4252),
    outlineVariant = Color(0xFF222834),
    error = Color(0xFFFF8A80),
    onError = Color(0xFF5C0A05),
    errorContainer = Color(0xFF6E1A14),
    onErrorContainer = Color(0xFFFFDAD5),
)

private val JeebTypography = Typography().let { t ->
    fun TextStyle.plex(weight: FontWeight? = null, size: Int? = null, line: Int? = null, track: Float? = null) = copy(
        fontFamily = PlexArabic,
        fontWeight = weight ?: fontWeight,
        fontSize = size?.sp ?: fontSize,
        lineHeight = line?.sp ?: lineHeight,
        letterSpacing = track?.sp ?: 0.sp, // Arabic must not be letter-spaced
    )
    t.copy(
        displayLarge = t.displayLarge.plex(FontWeight.Bold),
        displayMedium = t.displayMedium.plex(FontWeight.Bold),
        displaySmall = t.displaySmall.plex(FontWeight.Bold, 34, 44),
        headlineLarge = t.headlineLarge.plex(FontWeight.Bold, 30, 40),
        headlineMedium = t.headlineMedium.plex(FontWeight.Bold, 26, 36),
        headlineSmall = t.headlineSmall.plex(FontWeight.Bold, 22, 32),
        titleLarge = t.titleLarge.plex(FontWeight.Bold, 20, 30),
        titleMedium = t.titleMedium.plex(FontWeight.SemiBold, 16, 26),
        titleSmall = t.titleSmall.plex(FontWeight.SemiBold, 14, 22),
        bodyLarge = t.bodyLarge.plex(FontWeight.Normal, 16, 27),
        bodyMedium = t.bodyMedium.plex(FontWeight.Normal, 14, 23),
        bodySmall = t.bodySmall.plex(FontWeight.Normal, 12, 19),
        labelLarge = t.labelLarge.plex(FontWeight.SemiBold, 14, 20),
        labelMedium = t.labelMedium.plex(FontWeight.Medium, 12, 17),
        labelSmall = t.labelSmall.plex(FontWeight.Medium, 11, 15),
    )
}

val NumberStyle = TextStyle(fontFamily = PlexArabic, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp)

private val JeebShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun JeebTheme(mode: ThemeMode = ThemeMode.SYSTEM, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !dark
            WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = !dark
        }
    }
    CompositionLocalProvider(LocalJeebExtras provides if (dark) darkExtras() else lightExtras()) {
        MaterialTheme(
            colorScheme = if (dark) DarkColors else LightColors,
            typography = JeebTypography,
            shapes = JeebShapes,
            content = content,
        )
    }
}

/** Shorthand: `Jeeb.extras.heroGradient` etc. */
object Jeeb {
    val extras: JeebExtras @Composable get() = LocalJeebExtras.current
}
