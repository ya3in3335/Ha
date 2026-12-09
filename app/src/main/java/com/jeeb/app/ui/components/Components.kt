package com.jeeb.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.jeeb.app.R
import com.jeeb.app.domain.model.ItemStatus
import com.jeeb.app.domain.model.ListStatus
import com.jeeb.app.domain.model.Priority
import com.jeeb.app.domain.model.SyncState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JeebTopBar(
    title: String,
    onBack: (() -> Unit)? = null,
    subtitle: String? = null,
    actions: @Composable () -> Unit = {},
) {
    TopAppBar(
        title = {
            Column {
                Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleLarge)
                if (subtitle != null) {
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
        },
        navigationIcon = {
            if (onBack != null) {
                // AutoMirrored → points right in RTL automatically
                Box(
                    Modifier.padding(start = 8.dp).size(42.dp)
                        .pressable(onBack, shape = CircleShape)
                        .background(MaterialTheme.colorScheme.surface, CircleShape)
                        .border(1.dp, com.jeeb.app.ui.theme.Jeeb.extras.cardBorder, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), Modifier.size(20.dp)) }
            }
        },
        actions = { actions() },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
    )
}

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(width = 4.dp, height = 18.dp).background(com.jeeb.app.ui.theme.Jeeb.extras.accentGradient, RoundedCornerShape(2.dp)))
        Spacer(Modifier.width(10.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        action?.invoke()
    }
}

@Composable
fun EmptyState(icon: ImageVector, message: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Column(
        modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(96.dp).clip(RoundedCornerShape(32.dp))
                .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.tertiaryContainer))),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(44.dp))
        }
        Text(message, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
        action?.invoke()
    }
}

@Composable
fun LoadingBox(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

@Composable
fun LoadingButton(text: String, loading: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(onClick = onClick, enabled = enabled && !loading, modifier = modifier.height(54.dp), shape = MaterialTheme.shapes.medium) {
        if (loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
        else Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun Pill(text: String, container: Color, content: Color, modifier: Modifier = Modifier, dot: Boolean = true) {
    // Colours glide between states instead of snapping (e.g. "مطلوبة" → "تم").
    val bg by androidx.compose.animation.animateColorAsState(container, androidx.compose.animation.core.tween(350), label = "pillBg")
    val fg by androidx.compose.animation.animateColorAsState(content, androidx.compose.animation.core.tween(350), label = "pillFg")
    Surface(color = bg, contentColor = fg, shape = RoundedCornerShape(50), modifier = modifier) {
        Row(Modifier.padding(start = 9.dp, end = 11.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (dot) {
                Box(Modifier.size(6.dp).background(fg, CircleShape))
                Spacer(Modifier.width(6.dp))
            }
            androidx.compose.animation.AnimatedContent(text, label = "pillText") { t ->
                Text(t, style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
        }
    }
}

@Composable
fun itemStatusColors(status: ItemStatus): Pair<Color, Color> {
    val dark = MaterialTheme.colorScheme.background.luminanceIsDark()
    return when (status) {
        ItemStatus.NOT_ORDERED -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
        ItemStatus.ORDERED -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        ItemStatus.PREPARING -> (if (dark) Color(0xFF3D3470) else Color(0xFFE5DEFF)) to (if (dark) Color(0xFFE5DEFF) else Color(0xFF2E2470))
        ItemStatus.PARTIAL -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        ItemStatus.RECEIVED -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        ItemStatus.UNAVAILABLE -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        ItemStatus.CANCELLED -> MaterialTheme.colorScheme.outlineVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }
}

private fun Color.luminanceIsDark(): Boolean = (0.299 * red + 0.587 * green + 0.114 * blue) < 0.5

@Composable
fun ItemStatusPill(status: ItemStatus, short: Boolean = true, modifier: Modifier = Modifier) {
    val (bg, fg) = itemStatusColors(status)
    Pill(if (short) status.shortAr else status.labelAr, bg, fg, modifier)
}

@Composable
fun ListStatusPill(status: ListStatus, modifier: Modifier = Modifier) {
    val (bg, fg) = when (status) {
        ListStatus.OPEN -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        ListStatus.IN_PROGRESS -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        ListStatus.COMPLETED -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        ListStatus.CANCELLED -> MaterialTheme.colorScheme.outlineVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Pill(status.labelAr, bg, fg, modifier)
}

@Composable
fun PriorityBadge(priority: Priority, modifier: Modifier = Modifier) {
    if (priority == Priority.NORMAL) return
    val (bg, fg) = if (priority == Priority.URGENT)
        MaterialTheme.colorScheme.error to MaterialTheme.colorScheme.onError
    else MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
    Pill(priority.labelAr, bg, fg, modifier, dot = false)
}

@Composable
fun Avatar(name: String?, photoUrl: String?, size: Int = 40) {
    val initial = name?.trim()?.firstOrNull()?.uppercase() ?: "؟"
    Box(
        Modifier.size(size.dp).clip(CircleShape)
            .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.tertiaryContainer))),
        contentAlignment = Alignment.Center,
    ) {
        Text(initial, color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Bold)
        if (!photoUrl.isNullOrBlank()) {
            AsyncImage(model = photoUrl, contentDescription = null, modifier = Modifier.size(size.dp).clip(CircleShape))
        }
    }
}

/** Shown in demo mode so sample data is never mistaken for real data. */
@Composable
fun DemoStrip() {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.tertiaryContainer).padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Default.Science, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onTertiaryContainer)
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.demo_strip), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onTertiaryContainer)
    }
}

/** Thin banner telling the user whether their changes are safely on the server. */
@Composable
fun SyncBanner(state: SyncState) {
    val visible = !state.online || state.pendingChanges > 0 || state.lastError != null
    AnimatedVisibility(visible) {
        val (icon, text, bg) = when {
            state.lastError != null -> Triple(Icons.Default.ErrorOutline, state.lastError, MaterialTheme.colorScheme.errorContainer)
            !state.online -> Triple(
                Icons.Default.CloudOff,
                stringResource(R.string.sync_offline) + if (state.pendingChanges > 0) " · " + stringResource(R.string.sync_pending, state.pendingChanges) else "",
                MaterialTheme.colorScheme.surfaceVariant,
            )
            state.syncing -> Triple(Icons.Default.CloudSync, stringResource(R.string.sync_syncing), MaterialTheme.colorScheme.secondaryContainer)
            else -> Triple(Icons.Default.CloudSync, stringResource(R.string.sync_pending, state.pendingChanges), MaterialTheme.colorScheme.secondaryContainer)
        }
        Row(
            Modifier.fillMaxWidth().background(bg).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(text, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
fun ConfirmDialog(
    title: String,
    body: String,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = true,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = {
            TextButton(onClick = { onConfirm(); onDismiss() }) {
                Text(confirmText, color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun ErrorText(message: String?) {
    if (message != null) Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
}

val ScreenPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
