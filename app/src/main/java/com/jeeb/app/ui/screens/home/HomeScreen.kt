package com.jeeb.app.ui.screens.home

import android.app.Activity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.automirrored.outlined.PlaylistAddCheck
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.AddBusiness
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jeeb.app.R
import com.jeeb.app.domain.model.Permission
import com.jeeb.app.domain.model.Role
import com.jeeb.app.ui.components.ActivityText
import com.jeeb.app.ui.components.AnimatedCounter
import com.jeeb.app.ui.components.AuroraBlobs
import com.jeeb.app.ui.components.Avatar
import com.jeeb.app.ui.components.EmptyState
import com.jeeb.app.ui.components.Fmt
import com.jeeb.app.ui.components.GlassIconButton
import com.jeeb.app.ui.components.IconTile
import com.jeeb.app.ui.components.ListCard
import com.jeeb.app.ui.components.LoadingBox
import com.jeeb.app.ui.components.ModernCard
import com.jeeb.app.ui.components.ProgressRing
import com.jeeb.app.ui.components.SectionHeader
import com.jeeb.app.ui.components.enterRise
import com.jeeb.app.ui.components.pressable
import com.jeeb.app.ui.navigation.Route
import com.jeeb.app.ui.theme.Jeeb
import com.jeeb.app.ui.theme.JeebAmber
import com.jeeb.app.ui.theme.JeebCoral
import com.jeeb.app.ui.theme.JeebSky
import com.jeeb.app.ui.theme.JeebViolet
import com.jeeb.app.ui.theme.NumberStyle

@Composable
fun HomeScreen(
    onOpenList: (String, String) -> Unit,
    onCreateList: (String) -> Unit,
    onNavigate: (Route) -> Unit,
    vm: HomeViewModel = hiltViewModel(),
    /** Plan nudge card (admins), supplied by the root so this screen stays testable without Hilt. */
    nudge: (@Composable () -> Unit)? = null,
    /** Invitations by username waiting for an answer, supplied by the root. */
    invites: (@Composable () -> Unit)? = null,
    /** Appnova banner (workspaces not activated as paid), supplied by the root. */
    promo: (@Composable () -> Unit)? = null,
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    if (ui.loading) { LoadingBox(); return }
    val canCreate = ui.me?.has(Permission.CREATE_LISTS) == true
    val isAdmin = ui.me?.role == Role.ADMIN
    val members = ui.members.associateBy { it.uid }
    val state = rememberLazyListState()
    val fabExpanded by remember { derivedStateOf { state.firstVisibleItemIndex == 0 } }
    val extras = Jeeb.extras

    // The hero is a dark gradient behind the status bar → light status-bar icons while Home is shown.
    val view = LocalView.current
    DisposableEffect(extras.isDark) {
        val window = (view.context as? Activity)?.window
        val ctl = window?.let { WindowCompat.getInsetsController(it, view) }
        ctl?.isAppearanceLightStatusBars = false
        onDispose { ctl?.isAppearanceLightStatusBars = !extras.isDark }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            if (canCreate) GradientFab(stringResource(R.string.list_new), fabExpanded) { onCreateList(ui.workspaceId) }
        },
    ) { p ->
        LazyColumn(Modifier.padding(p), state = state, contentPadding = PaddingValues(bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item { Hero(ui, vm::switchWorkspace, onNavigate) }
            if (promo != null) item { Box(Modifier.padding(horizontal = 20.dp)) { promo() } }
            if (invites != null) item { Box(Modifier.padding(horizontal = 20.dp)) { invites() } }
            if (isAdmin && nudge != null) item { Box(Modifier.padding(horizontal = 20.dp)) { nudge() } }

            item {
                Column(Modifier.padding(horizontal = 20.dp).enterRise(1)) {
                    SectionHeader(stringResource(R.string.home_quick_actions))
                    Spacer(Modifier.height(6.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        item { QuickAction(Icons.AutoMirrored.Outlined.ListAlt, stringResource(R.string.nav_lists), extras.success) { onNavigate(Route.Lists) } }
                        if (canCreate) item { QuickAction(Icons.AutoMirrored.Outlined.PlaylistAddCheck, stringResource(R.string.list_new), JeebAmber) { onCreateList(ui.workspaceId) } }
                        item { QuickAction(Icons.Outlined.Category, stringResource(R.string.nav_branches), JeebSky) { onNavigate(Route.Branches) } }
                        item { QuickAction(Icons.Outlined.Groups, stringResource(R.string.team_title), JeebViolet) { onNavigate(Route.Team) } }
                        if (isAdmin) item { QuickAction(Icons.Outlined.Link, stringResource(R.string.nav_invites), JeebCoral) { onNavigate(Route.Invite) } }
                        item { QuickAction(Icons.Outlined.Settings, stringResource(R.string.nav_settings), MaterialTheme.colorScheme.onSurfaceVariant) { onNavigate(Route.Settings) } }
                    }
                }
            }

            item {
                SectionHeader(stringResource(R.string.home_recent_lists), Modifier.padding(horizontal = 20.dp).enterRise(2)) {
                    TextButton(onClick = { onNavigate(Route.Lists) }) { Text(stringResource(R.string.home_see_all)) }
                }
            }
            if (ui.recentLists.isEmpty()) {
                item { EmptyState(Icons.AutoMirrored.Outlined.ListAlt, stringResource(R.string.home_no_lists)) }
            }
            itemsIndexed(ui.recentLists, key = { _, s -> s.list.id }) { i, s ->
                ListCard(
                    s.list, s.total, s.done, members[s.list.createdBy]?.username,
                    onClick = { onOpenList(ui.workspaceId, s.list.id) },
                    modifier = Modifier.padding(horizontal = 20.dp).enterRise(3 + i).animateItem(),
                )
            }

            if (ui.activity.isNotEmpty()) {
                item {
                    SectionHeader(stringResource(R.string.home_recent_activity), Modifier.padding(horizontal = 20.dp)) {
                        TextButton(onClick = { onNavigate(Route.Activity) }) { Text(stringResource(R.string.home_see_all)) }
                    }
                }
                item {
                    ModernCard(Modifier.padding(horizontal = 20.dp).fillMaxWidth().enterRise(6)) {
                        Column(Modifier.padding(vertical = 8.dp)) {
                            ui.activity.forEachIndexed { i, a ->
                                TimelineRow(ActivityText.icon(a), ActivityText.describe(a), Fmt.relative(a.createdAt), first = i == 0, last = i == ui.activity.lastIndex)
                            }
                        }
                    }
                }
            }

            item {
                Column(Modifier.padding(horizontal = 20.dp)) {
                    SectionHeader(stringResource(R.string.home_members) + " (${ui.members.size})") {
                        TextButton(onClick = { onNavigate(Route.Team) }) { Text(stringResource(R.string.home_see_all)) }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(ui.members, key = { it.uid }) { m ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(68.dp)) {
                                Box(Modifier.border(2.dp, if (m.role == Role.ADMIN) extras.success else MaterialTheme.colorScheme.outlineVariant, CircleShape).padding(3.dp)) {
                                    Avatar(m.displayName ?: m.username, m.photoUrl, 50)
                                }
                                Spacer(Modifier.height(4.dp))
                                Text("@${m.username}", style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Hero(ui: HomeUi, onSwitch: (String) -> Unit, onNavigate: (Route) -> Unit) {
    val x = Jeeb.extras
    var menu by remember { mutableStateOf(false) }
    val total = ui.stats.totalItems
    val received = ui.stats.receivedItems
    val progress = if (total > 0) received.toFloat() / total else 0f
    val shape = RoundedCornerShape(bottomStart = 36.dp, bottomEnd = 36.dp)

    Box(Modifier.fillMaxWidth().shadow(18.dp, shape, ambientColor = x.shadow, spotColor = x.shadow).clip(shape).background(x.heroGradient)) {
        AuroraBlobs(Modifier.matchParentSize())
        Column(Modifier.statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 24.dp)) {
            // Top row: workspace switcher + actions
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    Row(
                        Modifier.pressable({ menu = true }, shape = RoundedCornerShape(50))
                            .background(x.glass, RoundedCornerShape(50)).border(1.dp, x.glassBorder, RoundedCornerShape(50))
                            .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(ui.workspaceName, color = Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        Icon(Icons.Default.KeyboardArrowDown, stringResource(R.string.workspace_switch), tint = Color.White)
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, shape = MaterialTheme.shapes.medium) {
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
                Spacer(Modifier.width(10.dp))
                GlassIconButton(Icons.Outlined.Search, stringResource(R.string.search), { onNavigate(Route.Search) })
                Spacer(Modifier.width(8.dp))
                GlassIconButton(Icons.Outlined.Notifications, stringResource(R.string.nav_notifications), { onNavigate(Route.Notifications) }, badge = ui.unread)
            }

            Spacer(Modifier.height(22.dp))
            Text(
                stringResource(R.string.home_greeting, ui.me?.displayName?.takeIf { it.isNotBlank() } ?: "@${ui.me?.username.orEmpty()}"),
                color = Color.White, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.enterRise(0),
            )
            Text(
                stringResource(R.string.home_subtitle),
                color = Color.White.copy(alpha = .78f), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.enterRise(1),
            )
            Spacer(Modifier.height(20.dp))

            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.enterRise(2)) {
                ProgressRing(progress, size = 118.dp, stroke = 11.dp, trackColor = Color.White.copy(alpha = .16f)) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        AnimatedCounter((progress * 100).toInt(), NumberStyle.copy(fontSize = 26.sp), Color.White, suffix = "%")
                        Text(stringResource(R.string.home_overall), color = Color.White.copy(alpha = .8f), style = MaterialTheme.typography.labelSmall)
                    }
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HeroStat(Icons.AutoMirrored.Outlined.ListAlt, ui.stats.activeLists, stringResource(R.string.stat_active_lists))
                    HeroStat(Icons.Outlined.HourglassEmpty, ui.stats.pendingItems, stringResource(R.string.stat_pending))
                    HeroStat(Icons.Outlined.CheckCircle, ui.stats.receivedItems, stringResource(R.string.stat_received))
                }
            }
        }
    }
}

@Composable
private fun HeroStat(icon: ImageVector, value: Int, label: String) {
    val x = Jeeb.extras
    Row(
        Modifier.fillMaxWidth().background(x.glass, RoundedCornerShape(16.dp)).border(1.dp, x.glassBorder, RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, color = Color.White.copy(alpha = .85f), style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        AnimatedCounter(value, MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), Color.White)
    }
}

@Composable
private fun QuickAction(icon: ImageVector, label: String, tint: Color, onClick: () -> Unit) {
    ModernCard(onClick = onClick, shape = MaterialTheme.shapes.medium, elevation = 6.dp) {
        Column(
            Modifier.width(96.dp).padding(vertical = 14.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            IconTile(icon, tint)
            Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun TimelineRow(icon: ImageVector, text: String, time: String, first: Boolean, last: Boolean) {
    val line = MaterialTheme.colorScheme.outlineVariant
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.width(34.dp), contentAlignment = Alignment.TopCenter) {
            // connecting line
            Box(
                Modifier.padding(top = if (first) 18.dp else 0.dp).width(2.dp).height(if (last) 18.dp else 58.dp).background(line),
            )
            Box(
                Modifier.padding(top = 6.dp).size(28.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, null, Modifier.size(15.dp), tint = MaterialTheme.colorScheme.primary) }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(text, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(time, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Gradient FAB that collapses to an icon once the user scrolls. */
@Composable
fun GradientFab(text: String, expanded: Boolean, onClick: () -> Unit) {
    val x = Jeeb.extras
    Row(
        Modifier.shadow(16.dp, RoundedCornerShape(22.dp), ambientColor = x.success, spotColor = x.success)
            .pressable(onClick, shape = RoundedCornerShape(22.dp))
            .background(x.accentGradient, RoundedCornerShape(22.dp))
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Default.Add, text, tint = Color.White)
        AnimatedVisibility(expanded, enter = fadeIn() + expandHorizontally(), exit = fadeOut() + shrinkHorizontally()) {
            Text(text, color = Color.White, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 8.dp).offset(y = 0.dp))
        }
    }
}
