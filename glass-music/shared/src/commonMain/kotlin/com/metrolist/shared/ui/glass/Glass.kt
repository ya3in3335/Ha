package com.metrolist.shared.ui.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import com.metrolist.shared.settings.GlassIntensity
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.ui.theme.GlassLevel
import com.metrolist.shared.ui.theme.GlassLevelTokens
import com.metrolist.shared.ui.theme.GlassTokens
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.OpticalSizeValue
import dev.chrisbanes.haze.glass.RefractionProfile
import dev.chrisbanes.haze.glass.hazeGlass
import dev.chrisbanes.haze.glass.hazeGlassContainer
import dev.chrisbanes.haze.hazeSource
import kotlin.random.Random

/** How much glass this device can render; chosen once per process from the platform. */
enum class GlassTier {
    /** Live blur with edge refraction on every level. */
    FULL,

    /** Live blur only on fixed surfaces (bars, sheets); cards get tint and rim without blur. */
    LIGHT,

    /** No live blur at all: tint, rim and grain over the content. */
    STATIC,
}

/** The device's own capability, before the user's "glass intensity" setting is applied. */
@Composable
internal expect fun rememberDeviceGlassTier(): GlassTier

/** Every glass surface samples the content registered with [glassSource] through this state. */
private val AppGlassHazeState = HazeState()

val LocalGlassHazeState = staticCompositionLocalOf { AppGlassHazeState }

/**
 * Starts a separate glass stack for content drawn over the app, such as the full player, so its glass
 * samples its own backdrop instead of the screen underneath.
 */
@Composable
fun GlassLayer(content: @Composable () -> Unit) {
    val state = remember { HazeState() }
    CompositionLocalProvider(LocalGlassHazeState provides state, content = content)
}

/** The tier actually rendered: the device capability, capped by the user's glass intensity setting. */
@Composable
fun rememberGlassTier(): GlassTier {
    val device = rememberDeviceGlassTier()
    return when (Settings.shared.glassIntensity) {
        GlassIntensity.AUTO -> device
        GlassIntensity.FULL -> if (device == GlassTier.STATIC) GlassTier.STATIC else GlassTier.FULL
        GlassIntensity.LIGHT -> if (device == GlassTier.STATIC) GlassTier.STATIC else GlassTier.LIGHT
        GlassIntensity.OFF -> GlassTier.STATIC
    }
}

private fun GlassTier.blursLive(level: GlassLevel): Boolean =
    when (this) {
        GlassTier.FULL -> true
        GlassTier.LIGHT -> level != GlassLevel.L1
        GlassTier.STATIC -> false
    }

/** Marks content that glass surfaces above it may blur and refract. Never put it on a glass surface. */
@Composable
fun Modifier.glassSource(): Modifier {
    if (rememberGlassTier() == GlassTier.STATIC) return this
    return hazeSource(LocalGlassHazeState.current)
}

/** Lets neighbouring glass children render as one surface that melts together when they come close. */
@Composable
fun Modifier.glassGroup(): Modifier {
    if (rememberGlassTier() == GlassTier.STATIC) return this
    return hazeGlassContainer(mergeDistance = GlassTokens.MergeDistance)
}

/**
 * Turns this element into a glass surface of [level]: backdrop blur with edge refraction, a tint,
 * a lit rim, grain and a soft ambient shadow. All values come from [GlassTokens].
 *
 * @param shape overrides the level's default corner radius, e.g. `CircleShape` for pills.
 * @param live false for surfaces inside scrolling lists: they keep tint, rim and grain but never blur live.
 */
@Composable
fun Modifier.glass(
    level: GlassLevel,
    shape: RoundedCornerShape? = null,
    live: Boolean = true,
): Modifier {
    val tokens = GlassTokens.of(level) ?: return this
    val glassShape = shape ?: RoundedCornerShape(tokens.cornerRadius)
    val surface = MaterialTheme.colorScheme.surface
    val dark = surface.luminance() < 0.5f
    val tier = rememberGlassTier()

    val base =
        if (live && tier.blursLive(level)) {
            val state = LocalGlassHazeState.current
            val tintAlpha = if (dark) tokens.tintAlphaDark else tokens.tintAlphaDark + GlassTokens.LIGHT_TINT_BOOST
            val style =
                remember(tokens, glassShape, surface, tintAlpha) {
                    liveGlassStyle(tokens, glassShape, surface.copy(alpha = tintAlpha))
                }
            hazeGlass(input = HazeInput.Sources(state), style = style)
        } else {
            val tintAlpha =
                if (dark) tokens.unblurredTintAlpha else (tokens.unblurredTintAlpha + GlassTokens.LIGHT_TINT_BOOST).coerceAtMost(1f)
            background(surface.copy(alpha = tintAlpha), glassShape)
        }

    return this
        .ambientShadow(glassShape)
        .then(base)
        .grainAndRim(glassShape, tokens.rimWidth)
}

private fun liveGlassStyle(
    tokens: GlassLevelTokens,
    shape: RoundedCornerShape,
    tint: Color,
): GlassStyle =
    GlassStyle {
        shape(shape)
        optics {
            copy(
                blurRadius = OpticalSizeValue.Fixed(tokens.blurRadius),
                refractionStrength = GlassTokens.REFRACTION_STRENGTH,
                refractionDisplacement = GlassTokens.RefractionDisplacement,
                refractionProfile = RefractionProfile.Edge(GlassTokens.RefractionEdgeWidth),
            )
        }
        tint(tint)
        chromaMultiplier(GlassTokens.SATURATION)
        chromaticAberrationStrength(GlassTokens.CHROMATIC_ABERRATION)
    }

private fun Modifier.ambientShadow(shape: RoundedCornerShape): Modifier =
    drawBehind {
        val spread = GlassTokens.AmbientShadowSpread.toPx()
        val offset = GlassTokens.AmbientShadowOffset.toPx()
        val radius = shape.topStart.toPx(size, this) + spread / 2f
        drawRoundRect(
            brush =
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.5f to Color.Black.copy(alpha = GlassTokens.AMBIENT_SHADOW_ALPHA),
                    1f to Color.Transparent,
                    startY = offset - spread / 2f,
                    endY = size.height + offset + spread,
                ),
            topLeft = Offset(-spread / 2f, offset - spread / 2f),
            size = Size(size.width + spread, size.height + spread),
            cornerRadius = CornerRadius(radius),
        )
    }

private fun Modifier.grainAndRim(
    shape: RoundedCornerShape,
    rimWidth: Dp,
): Modifier =
    drawWithContent {
        val outline = shape.createOutline(size, layoutDirection, this)
        val path = outline.toPath()
        clipPath(path) {
            drawRect(brush = grainBrush, alpha = GlassTokens.GRAIN_ALPHA)
        }
        drawContent()
        drawLitRim(path, rimWidth.toPx())
    }

/** The rim is a gradient, bright at the top and almost gone at the bottom, which is what reads as thickness. */
private fun DrawScope.drawLitRim(
    path: Path,
    widthPx: Float,
) {
    drawPath(
        path = path,
        brush =
            Brush.verticalGradient(
                0f to Color.White.copy(alpha = GlassTokens.RIM_TOP_ALPHA),
                1f to Color.White.copy(alpha = GlassTokens.RIM_BOTTOM_ALPHA),
            ),
        style = Stroke(width = widthPx * 2f),
    )
}

private fun Outline.toPath(): Path =
    when (this) {
        is Outline.Generic -> path
        is Outline.Rectangle -> Path().apply { addRect(rect) }
        is Outline.Rounded -> Path().apply { addRoundRect(roundRect) }
    }

/** One small noise tile, drawn once per process and repeated over every glass surface. */
private val grainBrush: ShaderBrush by lazy {
    val tile = GlassTokens.GRAIN_TILE_PX
    val bitmap = ImageBitmap(tile, tile)
    val canvas = Canvas(bitmap)
    val paint = Paint()
    val random = Random(0x6A55)
    for (y in 0 until tile) {
        for (x in 0 until tile) {
            val v = random.nextFloat()
            paint.color = Color(v, v, v, 1f)
            canvas.drawRect(x.toFloat(), y.toFloat(), x + 1f, y + 1f, paint)
        }
    }
    ShaderBrush(ImageShader(bitmap, TileMode.Repeated, TileMode.Repeated))
}
