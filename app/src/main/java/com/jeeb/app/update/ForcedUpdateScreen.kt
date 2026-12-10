package com.jeeb.app.update

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.EaseInOutSine
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.jeeb.app.BuildConfig
import com.jeeb.app.R
import com.jeeb.app.ui.components.AuroraBlobs
import com.jeeb.app.ui.components.GradientProgressBar
import com.jeeb.app.ui.components.enterRise
import com.jeeb.app.ui.components.pressable
import com.jeeb.app.ui.components.rememberAmbientMotion
import com.jeeb.app.ui.theme.Jeeb

/**
 * Full-screen, non-dismissable update card. Back is swallowed and touches never reach the app below:
 * the only way forward is installing the new version.
 */
@Composable
fun ForcedUpdateScreen(
    info: UpdateInfo,
    phase: DownloadPhase,
    onUpdate: () -> Unit,
    onBrowser: () -> Unit,
    currentVersion: String = BuildConfig.VERSION_NAME,
) {
    BackHandler(enabled = true) { /* mandatory update: nothing behind this card */ }
    val x = Jeeb.extras
    val scheme = MaterialTheme.colorScheme
    val ambient = rememberAmbientMotion()
    val pulse = if (ambient) {
        rememberInfiniteTransition(label = "pulse")
            .animateFloat(1f, 1.08f, infiniteRepeatable(tween(1400, easing = EaseInOutSine), RepeatMode.Reverse), label = "s").value
    } else 1f

    Box(
        Modifier.fillMaxSize()
            .background(Color.Black.copy(alpha = .55f))
            .clickable(remember { MutableInteractionSource() }, indication = null) {},
    ) {
        Box(Modifier.fillMaxSize().background(x.heroGradient)) { AuroraBlobs() }
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Spacer(Modifier.height(24.dp))
            Box(
                Modifier.enterRise(0, 40.dp).size(132.dp).graphicsLayer { scaleX = pulse; scaleY = pulse }
                    .background(Brush.radialGradient(listOf(Color.White.copy(alpha = .28f), Color.Transparent)), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.size(84.dp).shadow(20.dp, CircleShape).background(Color.White, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Outlined.SystemUpdate, null, tint = scheme.primary, modifier = Modifier.size(42.dp)) }
            }
            Spacer(Modifier.height(20.dp))
            Column(
                Modifier.enterRise(1).fillMaxWidth()
                    .shadow(28.dp, RoundedCornerShape(28.dp), ambientColor = Color.Black, spotColor = Color.Black)
                    .background(scheme.surface, RoundedCornerShape(28.dp))
                    .padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) { CompositionLocalProvider(LocalContentColor provides scheme.onSurface) {
                Text(
                    stringResource(R.string.update_badge),
                    color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.background(x.accentGradient, RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 5.dp),
                )
                Spacer(Modifier.height(14.dp))
                Text(stringResource(R.string.update_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.update_body), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                // Version jump: current → new
                Row(
                    Modifier.fillMaxWidth().background(scheme.surfaceVariant, RoundedCornerShape(16.dp)).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    VersionCell(stringResource(R.string.update_current), currentVersion, scheme.onSurfaceVariant)
                    Text("←", color = scheme.primary, style = MaterialTheme.typography.titleLarge)
                    VersionCell(stringResource(R.string.update_new), info.versionName.ifBlank { "#${info.versionCode}" }, scheme.primary)
                }
                if (info.notes.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    Text(stringResource(R.string.update_whats_new), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    info.notes.forEachIndexed { i, note ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).enterRise(2 + i), verticalAlignment = Alignment.Top) {
                            Icon(Icons.Outlined.CheckCircle, null, tint = x.success, modifier = Modifier.size(18.dp).padding(top = 2.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(note, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
                UpdateButton(phase, onUpdate)
                if (phase is DownloadPhase.Failed) {
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.update_failed), color = x.danger, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                }
                TextButton(onClick = onBrowser) { Text(stringResource(R.string.update_browser)) }
                Text(stringResource(R.string.update_required_note), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, textAlign = TextAlign.Center)
            } }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun VersionCell(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = color)
    }
}

@Composable
private fun UpdateButton(phase: DownloadPhase, onUpdate: () -> Unit) {
    val x = Jeeb.extras
    val shape = RoundedCornerShape(18.dp)
    val busy = phase is DownloadPhase.Downloading
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().height(56.dp)
                .shadow(14.dp, shape, ambientColor = x.shadow, spotColor = x.shadow)
                .pressable(if (busy) null else onUpdate, shape = shape)
                .background(x.accentGradient, shape),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AnimatedContent(phase::class, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "btn") { _ ->
                when (phase) {
                    is DownloadPhase.Downloading -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        val pct = phase.progress?.let { " ${(it * 100).toInt()}%" }.orEmpty()
                        Text(stringResource(R.string.update_downloading) + pct, color = Color.White, fontWeight = FontWeight.SemiBold)
                    }
                    is DownloadPhase.Ready -> Text(stringResource(R.string.update_install), color = Color.White, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
                    else -> Text(stringResource(R.string.update_now), color = Color.White, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
        if (busy) {
            Spacer(Modifier.height(10.dp))
            GradientProgressBar((phase as DownloadPhase.Downloading).progress ?: 0f, Modifier.fillMaxWidth())
        }
    }
}

