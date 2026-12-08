package com.jeeb.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.jeeb.app.data.prefs.ThemeMode
import androidx.compose.foundation.shape.RoundedCornerShape

val JeebGreen = Color(0xFF1F6E4A)
val JeebGreenLight = Color(0xFF7FD3A8)
val JeebAmber = Color(0xFFE9A23B)

private val LightColors = lightColorScheme(
    primary = JeebGreen,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD5EEDF),
    onPrimaryContainer = Color(0xFF07311F),
    secondary = Color(0xFF8A5A00),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFE2B5),
    onSecondaryContainer = Color(0xFF2B1A00),
    tertiary = Color(0xFF3C6472),
    tertiaryContainer = Color(0xFFC0E9FA),
    background = Color(0xFFF6F7F5),
    onBackground = Color(0xFF1A1C1A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1A1C1A),
    surfaceVariant = Color(0xFFEEF2EE),
    onSurfaceVariant = Color(0xFF5A635D),
    surfaceContainer = Color(0xFFF0F3F0),
    surfaceContainerHigh = Color(0xFFE9EDE9),
    outline = Color(0xFFC3CBC4),
    outlineVariant = Color(0xFFE1E6E1),
    error = Color(0xFFBA1A1A),
    errorContainer = Color(0xFFFFDAD6),
)

private val DarkColors = darkColorScheme(
    primary = JeebGreenLight,
    onPrimary = Color(0xFF00391F),
    primaryContainer = Color(0xFF0F5235),
    onPrimaryContainer = Color(0xFFD5EEDF),
    secondary = Color(0xFFFFBA4A),
    onSecondary = Color(0xFF462B00),
    secondaryContainer = Color(0xFF643F00),
    onSecondaryContainer = Color(0xFFFFE2B5),
    tertiary = Color(0xFFA4CDDD),
    tertiaryContainer = Color(0xFF234C59),
    background = Color(0xFF101412),
    onBackground = Color(0xFFE1E3DF),
    surface = Color(0xFF171B19),
    onSurface = Color(0xFFE1E3DF),
    surfaceVariant = Color(0xFF222825),
    onSurfaceVariant = Color(0xFFBFC9C1),
    surfaceContainer = Color(0xFF1C211E),
    surfaceContainerHigh = Color(0xFF262B28),
    outline = Color(0xFF4F5852),
    outlineVariant = Color(0xFF353C37),
)

private val JeebTypography = Typography().let { t ->
    t.copy(
        headlineMedium = t.headlineMedium.copy(fontWeight = FontWeight.Bold),
        headlineSmall = t.headlineSmall.copy(fontWeight = FontWeight.Bold),
        titleLarge = t.titleLarge.copy(fontWeight = FontWeight.Bold),
        titleMedium = t.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        titleSmall = t.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        bodyLarge = t.bodyLarge.copy(lineHeight = 26.sp),
        bodyMedium = t.bodyMedium.copy(lineHeight = 22.sp),
        labelLarge = t.labelLarge.copy(fontWeight = FontWeight.SemiBold),
    )
}

val NumberStyle = TextStyle(fontWeight = FontWeight.Bold, fontSize = 26.sp)

private val JeebShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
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
            val window = (view.context as Activity).window
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !dark
            WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = !dark
        }
    }
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        typography = JeebTypography,
        shapes = JeebShapes,
        content = content,
    )
}
