package com.metrolist.shared.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Depth levels of the glass system. L0 is the opaque screen background; L3 floats highest. */
enum class GlassLevel {
    L0,
    L1,
    L2,
    L3,
}

/** Values for one [GlassLevel]. Alphas are fractions in `0f..1f`. */
@Immutable
data class GlassLevelTokens(
    val blurRadius: Dp,
    val tintAlphaDark: Float,
    val rimWidth: Dp,
    val rimAlphaDark: Float,
    val cornerRadius: Dp,
    /** Opacity of the tint when the surface cannot blur, so text stays readable on a sharp backdrop. */
    val unblurredTintAlpha: Float,
)

/**
 * The single source of every glass value. Screens never write a blur, tint or rim value of their
 * own: they pick a [GlassLevel] and `Modifier.glass` reads the rest from here.
 */
object GlassTokens {
    val L1 = GlassLevelTokens(12.dp, 0.10f, 1.dp, 0.10f, 20.dp, 0.78f)
    val L2 = GlassLevelTokens(24.dp, 0.14f, 1.dp, 0.16f, 28.dp, 0.84f)
    val L3 = GlassLevelTokens(40.dp, 0.18f, 1.5.dp, 0.22f, 32.dp, 0.90f)

    fun of(level: GlassLevel): GlassLevelTokens? =
        when (level) {
            GlassLevel.L0 -> null
            GlassLevel.L1 -> L1
            GlassLevel.L2 -> L2
            GlassLevel.L3 -> L3
        }

    /** Light appearance raises the tint by six points so the glass does not look dirty. */
    const val LIGHT_TINT_BOOST = 0.06f

    /** The lit rim fades from the top edge to the bottom edge; this is what reads as thickness. */
    const val RIM_TOP_ALPHA = 0.22f
    const val RIM_BOTTOM_ALPHA = 0.04f

    /** Tiled grain over every glass surface; it breaks up banding in the blurred gradients. */
    const val GRAIN_ALPHA = 0.03f
    const val GRAIN_TILE_PX = 96

    /** Chroma lift applied to the blurred backdrop, so the glass shines instead of looking washed out. */
    const val SATURATION = 1.7f

    /** Soft ambient shadow instead of a sharp Material elevation shadow. */
    const val AMBIENT_SHADOW_ALPHA = 0.08f
    val AmbientShadowOffset: Dp = 8.dp
    val AmbientShadowSpread: Dp = 18.dp

    /** Edge refraction: how far the backdrop bends inside the rim, and how wide that band is. */
    val RefractionDisplacement: Dp = 36.dp
    val RefractionEdgeWidth: Dp = 18.dp
    const val REFRACTION_STRENGTH = 0.8f
    const val CHROMATIC_ABERRATION = 0.05f

    /** Saturated blue that runs diagonally across every glass surface and fades towards its bottom. */
    val AccentStart = Color(0xFF1F5BFF)
    val AccentEnd = Color(0xFF1FC8FF)
    const val ACCENT_TINT_TOP_ALPHA = 0.42f
    const val ACCENT_TINT_BOTTOM_ALPHA = 0.08f

    /** Solid accent gradient for selected tabs and active buttons. */
    val AccentBrush: Brush =
        Brush.linearGradient(listOf(AccentStart, AccentEnd), start = Offset.Zero, end = Offset.Infinite)

    /** Gap below which neighbouring glass shapes (navigation pill and search button) melt together. */
    val MergeDistance: Dp = 14.dp
}
