package com.jeeb.app.ui.screens.notifications

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.jeeb.app.R
import com.jeeb.app.domain.model.AppNotification
import com.jeeb.app.domain.repository.NotificationRepository
import com.jeeb.app.ui.components.BaseViewModel
import com.jeeb.app.ui.components.EmptyState
import com.jeeb.app.ui.components.Fmt
import com.jeeb.app.ui.components.JeebTopBar
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class NotificationsViewModel @Inject constructor(private val repo: NotificationRepository) : BaseViewModel() {
    val items: StateFlow<List<AppNotification>> = repo.notifications().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    fun open(n: AppNotification) = launchSafely { repo.markRead(n.id) }
    fun markAll() = launchSafely { repo.markAllRead() }
    fun delete(n: AppNotification) = launchSafely { repo.delete(n.id) }
}

@Composable
fun NotificationsScreen(onBack: () -> Unit, onOpen: (String, String) -> Unit, vm: NotificationsViewModel = hiltViewModel(), onSupport: () -> Unit = {},
                        onInvites: () -> Unit = {}, onCustomers: () -> Unit = {}) {
    val items by vm.items.collectAsStateWithLifecycle()
    Scaffold(topBar = {
        JeebTopBar(stringResource(R.string.notifications_title), onBack = onBack, actions = {
            IconButton(onClick = vm::markAll) { Icon(Icons.Outlined.DoneAll, stringResource(R.string.notifications_mark_all)) }
        })
    }) { p ->
        if (items.isEmpty()) { EmptyState(Icons.Outlined.NotificationsNone, stringResource(R.string.notifications_empty), Modifier.padding(p)); return@Scaffold }
        LazyColumn(Modifier.padding(p), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(items, key = { it.id }) { n ->
                Card(
                    onClick = {
                        vm.open(n)
                        if (n.type == "support") onSupport()
                        else if (n.type == "workspaceInvite") onInvites()
                        else if (n.type == "customerAdded") onCustomers()
                        else if (!n.workspaceId.isNullOrBlank() && !n.listId.isNullOrBlank()) onOpen(n.workspaceId, n.listId)
                    },
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = if (n.read) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.primaryContainer),
                ) {
                    Row(Modifier.fillMaxWidth().padding(start = 14.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (!n.read) { Icon(Icons.Outlined.Circle, null, Modifier.size(10.dp), tint = MaterialTheme.colorScheme.primary); Spacer(Modifier.width(10.dp)) }
                        Column(Modifier.weight(1f)) {
                            Text(n.title, style = MaterialTheme.typography.titleSmall)
                            Text(n.body, style = MaterialTheme.typography.bodyMedium)
                            Text(Fmt.relative(n.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { vm.delete(n) }) { Icon(Icons.Outlined.Close, stringResource(R.string.delete)) }
                    }
                }
            }
        }
    }
}
