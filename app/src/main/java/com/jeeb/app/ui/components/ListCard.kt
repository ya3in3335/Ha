package com.jeeb.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AlternateEmail
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jeeb.app.R
import com.jeeb.app.domain.model.ListStatus
import com.jeeb.app.domain.model.ShoppingList
import com.jeeb.app.ui.theme.Jeeb

@Composable
fun listAccent(status: ListStatus): Color = when (status) {
    ListStatus.OPEN -> Jeeb.extras.info
    ListStatus.IN_PROGRESS -> Jeeb.extras.warning
    ListStatus.COMPLETED -> Jeeb.extras.success
    ListStatus.CANCELLED -> MaterialTheme.colorScheme.outline
}

@Composable
fun ListCard(list: ShoppingList, total: Int?, done: Int?, creator: String?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val accent = listAccent(list.status)
    ModernCard(modifier.fillMaxWidth(), onClick = onClick) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            // Status accent stripe on the start edge.
            Box(
                Modifier.padding(vertical = 18.dp).width(4.dp).fillMaxHeight()
                    .background(Brush.verticalGradient(listOf(accent, accent.copy(alpha = .35f))), RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp)),
            )
            Column(Modifier.weight(1f).padding(start = 14.dp, end = 16.dp, top = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(list.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (list.pendingSync) {
                        Icon(Icons.Outlined.CloudUpload, stringResource(R.string.sync_pending_item), Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(6.dp))
                    }
                    ListStatusPill(list.status)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    list.requiredDate?.let { MetaChip(Icons.Outlined.Event, Fmt.dueLabel(it)) }
                    creator?.let { MetaChip(Icons.Outlined.AlternateEmail, it) }
                }
                if (total != null && done != null && total > 0) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        GradientProgressBar(done.toFloat() / total, Modifier.weight(1f).padding(end = 12.dp), height = 7.dp)
                        Text(stringResource(R.string.list_progress, done, total), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
fun MetaChip(icon: ImageVector, text: String, modifier: Modifier = Modifier) {
    Row(
        modifier.background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(4.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}
