package com.jeeb.app.ui.components

import android.os.Build
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jeeb.app.ui.theme.Jeeb
import com.jeeb.app.ui.theme.JeebAmber
import com.jeeb.app.ui.theme.JeebCoral
import com.jeeb.app.ui.theme.JeebEmerald
import com.jeeb.app.ui.theme.JeebMint
import com.jeeb.app.ui.theme.JeebSky
import com.jeeb.app.ui.theme.JeebViolet
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Continuous (looping) decorative motion is skipped when the user turned animations off
 * (accessibility "remove animations") and in Robolectric tests, where an endless animation
 * would keep the UI from ever becoming idle. One-shot transitions always run.
 */
@Composable
fun rememberAmbientMotion(): Boolean {
    val context = LocalContext.current
    return remember {
        val scale = runCatching { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) }.getOrDefault(1f)
        scale > 0f && Build.FINGERPRINT != "robolectric"
    }
}

/** Springy "press" feedback: the element shrinks slightly while touched, then bounces back. */
fun Modifier.pressable(
    onClick: (() -> Unit)?,
    pressedScale: Float = 0.965f,
    shape: Shape? = null,
): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) pressedScale else 1f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "press",
    )
    val haptics = LocalHapticFeedback.current
    var m = this.graphicsLayer { scaleX = scale; scaleY = scale }
    if (shape != null) m = m.clip(shape)
    if (onClick != null) m = m.clickable(source, ripple()) { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() }
    m
}

/** Fade + rise entrance, staggered by [index] so a screen "flows" in instead of popping. */
fun Modifier.enterRise(index: Int = 0, distance: Dp = 22.dp): Modifier = composed {
    val px = with(LocalDensity.current) { distance.toPx() }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay((index.coerceAtMost(10) * 55L))
        progress.animateTo(1f, spring(dampingRatio = 0.82f, stiffness = 260f))
    }
    graphicsLayer {
        val p = progress.value
        alpha = p.coerceIn(0f, 1f)
        translationY = (1f - p) * px
        val s = 0.97f + 0.03f * p
        scaleX = s; scaleY = s
    }
}

/** A modern card: soft coloured shadow, hairline border, large radius, press feedback. */
@Composable
fun ModernCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    shape: Shape = MaterialTheme.shapes.large,
    color: Color = MaterialTheme.colorScheme.surface,
    elevation: Dp = 10.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val x = Jeeb.extras
    Box(
        modifier
            .shadow(elevation, shape, ambientColor = x.shadow, spotColor = x.shadow)
            .pressable(onClick, shape = shape)
            .background(color, shape)
            .border(BorderStroke(1.dp, x.cardBorder), shape),
        content = content,
    )
}

/** Integer that counts up/down smoothly whenever it changes (and from 0 on first show). */
@Composable
fun AnimatedCounter(value: Int, style: TextStyle, color: Color = Color.Unspecified, modifier: Modifier = Modifier, suffix: String = "") {
    var target by remember { mutableStateOf(0) }
    LaunchedEffect(value) { target = value }
    val shown by animateIntAsState(target, tween(900, easing = FastOutSlowInEasing), label = "counter")
    Text("$shown$suffix", style = style, color = color, modifier = modifier)
}

/** Circular progress ring with gradient stroke; animates with a spring when [progress] changes. */
@Composable
fun ProgressRing(
    progress: Float,
    modifier: Modifier = Modifier,
    size: Dp = 96.dp,
    stroke: Dp = 10.dp,
    trackColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    colors: List<Color> = listOf(com.jeeb.app.ui.theme.JeebTeal, JeebEmerald, JeebMint, com.jeeb.app.ui.theme.JeebTeal),
    content: @Composable BoxScope.() -> Unit = {},
) {
    var start by remember { mutableStateOf(0f) }
    LaunchedEffect(progress) { start = progress }
    val p by animateFloatAsState(start.coerceIn(0f, 1f), spring(dampingRatio = 0.8f, stiffness = 60f), label = "ring")
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = stroke.toPx()
            val arc = Size(this.size.width - w, this.size.height - w)
            val tl = Offset(w / 2, w / 2)
            drawArc(trackColor, 0f, 360f, false, tl, arc, style = Stroke(w, cap = StrokeCap.Round))
            if (p > 0f) rotate(-90f) {
                drawArc(Brush.sweepGradient(colors), 0f, 360f * p, false, tl, arc, style = Stroke(w, cap = StrokeCap.Round))
            }
        }
        content()
    }
}

/** Thin rounded progress bar with an animated gradient fill. */
@Composable
fun GradientProgressBar(progress: Float, modifier: Modifier = Modifier, height: Dp = 8.dp, track: Color = MaterialTheme.colorScheme.surfaceVariant) {
    var start by remember { mutableStateOf(0f) }
    LaunchedEffect(progress) { start = progress }
    val p by animateFloatAsState(start.coerceIn(0f, 1f), spring(dampingRatio = 0.85f, stiffness = 80f), label = "bar")
    val brush = Jeeb.extras.progressGradient
    Canvas(modifier.fillMaxWidth().height(height)) {
        val r = androidx.compose.ui.geometry.CornerRadius(this.size.height / 2)
        drawRoundRect(track, cornerRadius = r)
        if (p > 0f) {
            // RTL: fill from the right edge (start) towards the left.
            val w = this.size.width * p
            val rtl = layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl
            drawRoundRect(brush, topLeft = Offset(if (rtl) this.size.width - w else 0f, 0f), size = Size(w, this.size.height), cornerRadius = r)
        }
    }
}

/** Frosted circular icon button for use on top of gradients. */
@Composable
fun GlassIconButton(icon: ImageVector, contentDescription: String?, onClick: () -> Unit, modifier: Modifier = Modifier, badge: Int = 0) {
    val x = Jeeb.extras
    Box(modifier) {
        Box(
            Modifier.size(44.dp).pressable(onClick, shape = CircleShape).background(x.glass, CircleShape).border(1.dp, x.glassBorder, CircleShape),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, contentDescription, tint = Color.White) }
        if (badge > 0) {
            Surface(color = JeebCoral, shape = CircleShape, modifier = Modifier.align(Alignment.TopEnd).size(18.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Text(if (badge > 9) "9+" else badge.toString(), color = Color.White, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

/** Slowly drifting soft light blobs behind a hero gradient (ambient motion; static when motion is off). */
@Composable
fun AuroraBlobs(modifier: Modifier = Modifier) {
    val ambient = rememberAmbientMotion()
    val t = if (ambient) {
        val inf = rememberInfiniteTransition(label = "aurora")
        inf.animateFloat(0f, 1f, infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Reverse), label = "t").value
    } else 0.35f
    Canvas(modifier.fillMaxSize()) {
        val w = size.width; val h = size.height
        drawCircle(Brush.radialGradient(listOf(JeebMint.copy(alpha = .35f), Color.Transparent), center = Offset(w * (0.15f + .2f * t), h * (0.2f + .15f * t)), radius = w * .55f), radius = w * .55f, center = Offset(w * (0.15f + .2f * t), h * (0.2f + .15f * t)))
        drawCircle(Brush.radialGradient(listOf(JeebSky.copy(alpha = .22f), Color.Transparent), center = Offset(w * (0.9f - .25f * t), h * (0.85f - .2f * t)), radius = w * .6f), radius = w * .6f, center = Offset(w * (0.9f - .25f * t), h * (0.85f - .2f * t)))
        drawCircle(Brush.radialGradient(listOf(JeebAmber.copy(alpha = .14f), Color.Transparent), center = Offset(w * (0.75f - .1f * t), h * (0.1f + .2f * t)), radius = w * .35f), radius = w * .35f, center = Offset(w * (0.75f - .1f * t), h * (0.1f + .2f * t)))
    }
}

private data class Particle(val angle: Float, val speed: Float, val size: Float, val color: Color, val spin: Float, val rect: Boolean)

/** One-shot confetti burst (≈1.8 s). Re-runs every time [key] changes to a non-null value. */
@Composable
fun ConfettiBurst(key: Any?, modifier: Modifier = Modifier) {
    if (key == null) return
    val particles = remember(key) {
        val palette = listOf(JeebEmerald, JeebMint, JeebAmber, JeebCoral, JeebSky, JeebViolet)
        List(90) {
            Particle(
                angle = Random.nextFloat() * 360f, speed = 0.45f + Random.nextFloat() * 0.75f, size = 6f + Random.nextFloat() * 10f,
                color = palette.random(), spin = Random.nextFloat() * 720f - 360f, rect = Random.nextBoolean(),
            )
        }
    }
    val progress = remember(key) { Animatable(0f) }
    LaunchedEffect(key) { progress.animateTo(1f, tween(1800, easing = LinearEasing)) }
    if (progress.value >= 1f) return
    Canvas(modifier.fillMaxSize()) {
        val t = progress.value
        val origin = Offset(size.width / 2, size.height * 0.32f)
        val reach = size.minDimension * 0.75f
        particles.forEach { p ->
            val rad = Math.toRadians(p.angle.toDouble())
            val d = reach * p.speed * (1 - (1 - t) * (1 - t))
            val gravity = size.height * 0.55f * t * t
            val pos = Offset(origin.x + (cos(rad) * d).toFloat(), origin.y + (sin(rad) * d).toFloat() + gravity)
            val alpha = (1f - t).coerceIn(0f, 1f)
            rotate(p.spin * t, pos) {
                if (p.rect) drawRect(p.color.copy(alpha = alpha), Offset(pos.x - p.size / 2, pos.y - p.size / 4), Size(p.size, p.size / 2))
                else drawCircle(p.color.copy(alpha = alpha), p.size / 2.6f, pos)
            }
        }
    }
}

/** Small rounded square holding an icon on a tinted background (used by tiles and lists). */
@Composable
fun IconTile(icon: ImageVector, tint: Color, modifier: Modifier = Modifier, size: Dp = 44.dp, iconSize: Dp = 22.dp) {
    Box(
        modifier.size(size).background(
            Brush.linearGradient(listOf(tint.copy(alpha = .22f), tint.copy(alpha = .10f))),
            RoundedCornerShape(size * 0.34f),
        ),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = tint, modifier = Modifier.size(iconSize)) }
}
