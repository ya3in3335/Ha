package com.jeeb.app.ui.screens.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.AddBusiness
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.automirrored.outlined.PlaylistAddCheck
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jeeb.app.R
import com.jeeb.app.domain.model.Permission
import com.jeeb.app.domain.model.Role
import com.jeeb.app.ui.components.ActivityText
import com.jeeb.app.ui.components.Avatar
import com.jeeb.app.ui.components.EmptyState
import com.jeeb.app.ui.components.Fmt
import com.jeeb.app.ui.components.ListCard
import com.jeeb.app.ui.components.LoadingBox
import com.jeeb.app.ui.components.SectionHeader
import com.jeeb.app.ui.navigation.Route
import com.jeeb.app.ui.theme.NumberStyle

@Composable
fun HomeScreen(
    onOpenList: (String, String) -> Unit,
    onCreateList: (String) -> Unit,
    onNavigate: (Route) -> Unit,
    vm: HomeViewModel = hiltViewModel(),
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    if (ui.loading) { LoadingBox(); return }
    val canCreate = ui.me?.has(Permission.CREATE_LISTS) == true
    val isAdmin = ui.me?.role == Role.ADMIN
    val members = ui.members.associateBy { it.uid }

    Scaffold(
        topBar = { HomeTopBar(ui, vm::switchWorkspace, onNavigate) },
        floatingActionButton = {
            if (canCreate) ExtendedFloatingActionButton(
                onClick = { onCreateList(ui.workspaceId) },
                icon = { Icon(Icons.Default.Add, null) },
                text = { Text(stringResource(R.string.list_new)) },
            )
        },
    ) { p ->
        LazyColumn(Modifier.padding(p), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        StatCard(stringResource(R.string.stat_active_lists), ui.stats.activeLists, Icons.AutoMirrored.Outlined.ListAlt, MaterialTheme.colorScheme.primaryContainer, Modifier.weight(1f))
                        StatCard(stringResource(R.string.stat_total_items), ui.stats.totalItems, Icons.Outlined.Inventory2, MaterialTheme.colorScheme.tertiaryContainer, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        StatCard(stringResource(R.string.stat_received), ui.stats.receivedItems, Icons.Outlined.CheckCircle, MaterialTheme.colorScheme.primaryContainer, Modifier.weight(1f))
                        StatCard(stringResource(R.string.stat_pending), ui.stats.pendingItems, Icons.Outlined.HourglassEmpty, MaterialTheme.colorScheme.secondaryContainer, Modifier.weight(1f))
                    }
                }
            }
            item {
                SectionHeader(stringResource(R.string.home_quick_actions))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    item { QuickAction(Icons.AutoMirrored.Outlined.ListAlt, stringResource(R.string.nav_lists)) { onNavigate(Route.Lists) } }
                    item { QuickAction(Icons.Outlined.Category, stringResource(R.string.nav_branches)) { onNavigate(Route.Branches) } }
                    if (canCreate) item { QuickAction(Icons.AutoMirrored.Outlined.PlaylistAddCheck, stringResource(R.string.list_new)) { onCreateList(ui.workspaceId) } }
                    item { QuickAction(Icons.Outlined.Groups, stringResource(R.string.team_title)) { onNavigate(Route.Team) } }
                    if (isAdmin) item { QuickAction(Icons.Outlined.Link, stringResource(R.string.nav_invites)) { onNavigate(Route.Invite) } }
                    item { QuickAction(Icons.Outlined.Settings, stringResource(R.string.nav_settings)) { onNavigate(Route.Settings) } }
                }
            }
            item {
                SectionHeader(stringResource(R.string.home_recent_lists)) {
                    TextButton(onClick = { onNavigate(Route.Lists) }) { Text(stringResource(R.string.home_see_all)) }
                }
            }
            if (ui.recentLists.isEmpty()) {
                item { EmptyState(Icons.AutoMirrored.Outlined.ListAlt, stringResource(R.string.home_no_lists)) }
            }
            items(ui.recentLists, key = { it.list.id }) { s ->
                ListCard(s.list, s.total, s.done, members[s.list.createdBy]?.username, onClick = { onOpenList(ui.workspaceId, s.list.id) })
            }
            if (ui.activity.isNotEmpty()) {
                item {
                    SectionHeader(stringResource(R.string.home_recent_activity)) {
                        TextButton(onClick = { onNavigate(Route.Activity) }) { Text(stringResource(R.string.home_see_all)) }
                    }
                }
                item {
                    Card(shape = MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(Modifier.padding(vertical = 4.dp)) {
                            ui.activity.forEachIndexed { i, a ->
                                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(ActivityText.icon(a), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                                    Spacer(Modifier.width(12.dp))
                                    Text(ActivityText.describe(a), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text(Fmt.relative(a.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (i < ui.activity.lastIndex) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                            }
                        }
                    }
                }
            }
            item {
                SectionHeader(stringResource(R.string.home_members) + " (${ui.members.size})") {
                    TextButton(onClick = { onNavigate(Route.Team) }) { Text(stringResource(R.string.home_see_all)) }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(ui.members, key = { it.uid }) { m ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(64.dp)) {
                            Avatar(m.displayName ?: m.username, m.photoUrl, 48)
                            Text("@${m.username}", style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun HomeTopBar(ui: HomeUi, onSwitch: (String) -> Unit, onNavigate: (Route) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    androidx.compose.material3.TopAppBar(
        title = {
            Box {
                Row(Modifier.clickable { menu = true }, verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text(ui.workspaceName, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        ui.me?.let { Text("@${it.username} · ${it.role.labelAr}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    Icon(Icons.Default.ArrowDropDown, stringResource(R.string.workspace_switch))
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    ui.memberships.forEach { m ->
                        DropdownMenuItem(
                            text = { Text(m.workspaceName) },
                            onClick = { menu = false; onSwitch(m.workspaceId) },
                            trailingIcon = { if (m.workspaceId == ui.workspaceId) Icon(Icons.Default.Check, null) },
                        )
                    }
                    HorizontalDivider()
                    DropdownMenuItem(text = { Text(stringResource(R.string.workspace_new)) }, leadingIcon = { Icon(Icons.Outlined.AddBusiness, null) }, onClick = { menu = false; onNavigate(Route.CreateWorkspace) })
                    DropdownMenuItem(text = { Text(stringResource(R.string.workspace_join)) }, leadingIcon = { Icon(Icons.Outlined.Link, null) }, onClick = { menu = false; onNavigate(Route.Join()) })
                }
            }
        },
        actions = {
            IconButton(onClick = { onNavigate(Route.Search) }) { Icon(Icons.Outlined.Search, stringResource(R.string.search)) }
            IconButton(onClick = { onNavigate(Route.Notifications) }) {
                BadgedBox(badge = { if (ui.unread > 0) Badge { Text(if (ui.unread > 99) "99+" else ui.unread.toString()) } }) {
                    Icon(Icons.Outlined.Notifications, stringResource(R.string.nav_notifications))
                }
            }
        },
        colors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
    )
}

@Composable
private fun StatCard(label: String, value: Int, icon: ImageVector, tint: Color, modifier: Modifier = Modifier) {
    Card(modifier, shape = MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = tint)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, null, Modifier.size(22.dp))
            Text(value.toString(), style = NumberStyle)
            Text(label, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun QuickAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    Card(onClick = onClick, shape = MaterialTheme.shapes.medium, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.width(92.dp).padding(vertical = 14.dp, horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
