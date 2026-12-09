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
val JeebGreen = Color(0xFF0B6E4F)          // deep emerald
val JeebEmerald = Color(0xFF10B981)        // vivid emerald
val JeebTeal = Color(0xFF0EA5A4)
val JeebMint = Color(0xFF6EE7B7)
val JeebGreenLight = Color(0xFF7FE0B8)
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
    heroGradient = Brush.linearGradient(listOf(Color(0xFF064E3B), Color(0xFF0B6E4F), Color(0xFF0E9F77), Color(0xFF14B8A6))),
    accentGradient = Brush.linearGradient(listOf(JeebEmerald, JeebTeal)),
    progressGradient = Brush.horizontalGradient(listOf(JeebTeal, JeebEmerald, JeebMint)),
    glass = Color.White.copy(alpha = .16f),
    glassBorder = Color.White.copy(alpha = .28f),
    cardBorder = Color(0xFF0B1F17).copy(alpha = .06f),
    shadow = Color(0xFF0B3B2C).copy(alpha = .16f),
    success = Color(0xFF0E9F6E),
    warning = Color(0xFFD97706),
    danger = Color(0xFFE5484D),
    info = Color(0xFF0284C7),
    violet = JeebViolet,
    isDark = false,
)

private fun darkExtras() = JeebExtras(
    heroGradient = Brush.linearGradient(listOf(Color(0xFF022C22), Color(0xFF064E3B), Color(0xFF0B6E4F), Color(0xFF0F766E))),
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
    primaryContainer = Color(0xFFD1FAE5),
    onPrimaryContainer = Color(0xFF053B2B),
    secondary = Color(0xFFB45309),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFEDD5),
    onSecondaryContainer = Color(0xFF4A2300),
    tertiary = Color(0xFF0E7490),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD7F3FB),
    onTertiaryContainer = Color(0xFF053544),
    background = Color(0xFFF4F7F6),
    onBackground = Color(0xFF0F1A16),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F1A16),
    surfaceVariant = Color(0xFFEDF2F0),
    onSurfaceVariant = Color(0xFF5B6B65),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF8FAF9),
    surfaceContainer = Color(0xFFF1F5F3),
    surfaceContainerHigh = Color(0xFFEAF0ED),
    surfaceContainerHighest = Color(0xFFE3EAE7),
    outline = Color(0xFFC5D0CB),
    outlineVariant = Color(0xFFE4EAE7),
    error = Color(0xFFD92D20),
    onError = Color.White,
    errorContainer = Color(0xFFFEE4E2),
    onErrorContainer = Color(0xFF55160C),
)

private val DarkColors = darkColorScheme(
    primary = JeebGreenLight,
    onPrimary = Color(0xFF00382A),
    primaryContainer = Color(0xFF0B4D3A),
    onPrimaryContainer = Color(0xFFCFF7E6),
    secondary = Color(0xFFFFB648),
    onSecondary = Color(0xFF462B00),
    secondaryContainer = Color(0xFF5A3A07),
    onSecondaryContainer = Color(0xFFFFE3BC),
    tertiary = Color(0xFF7DD3EA),
    onTertiary = Color(0xFF003544),
    tertiaryContainer = Color(0xFF0D4A5C),
    onTertiaryContainer = Color(0xFFD7F3FB),
    background = Color(0xFF0A0F0D),
    onBackground = Color(0xFFE6ECE9),
    surface = Color(0xFF121916),
    onSurface = Color(0xFFE6ECE9),
    surfaceVariant = Color(0xFF1C2421),
    onSurfaceVariant = Color(0xFFA5B3AD),
    surfaceContainerLowest = Color(0xFF0D1311),
    surfaceContainerLow = Color(0xFF111815),
    surfaceContainer = Color(0xFF161E1B),
    surfaceContainerHigh = Color(0xFF1D2622),
    surfaceContainerHighest = Color(0xFF242E2A),
    outline = Color(0xFF3E4B46),
    outlineVariant = Color(0xFF26302C),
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
