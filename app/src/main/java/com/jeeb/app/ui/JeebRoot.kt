package com.jeeb.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.jeeb.app.R
import com.jeeb.app.ui.components.SyncBanner
import com.jeeb.app.ui.components.DemoStrip
import com.jeeb.app.data.demo.DemoMode
import com.jeeb.app.ui.navigation.Route
import com.jeeb.app.ui.screens.activity.ActivityScreen
import com.jeeb.app.ui.screens.auth.LoginScreen
import com.jeeb.app.ui.screens.auth.UsernameScreen
import com.jeeb.app.ui.screens.branches.BranchesScreen
import com.jeeb.app.ui.screens.home.HomeScreen
import com.jeeb.app.ui.screens.items.ItemEditorScreen
import com.jeeb.app.ui.screens.lists.ListDetailsScreen
import com.jeeb.app.ui.screens.lists.ListEditorScreen
import com.jeeb.app.ui.screens.lists.ListsScreen
import com.jeeb.app.ui.screens.notifications.NotificationsScreen
import com.jeeb.app.ui.screens.profile.ProfileScreen
import com.jeeb.app.ui.screens.search.SearchScreen
import com.jeeb.app.ui.screens.settings.SettingsScreen
import com.jeeb.app.ui.screens.setup.SplashContent
import com.jeeb.app.ui.screens.team.InviteScreen
import com.jeeb.app.ui.screens.team.TeamScreen
import com.jeeb.app.ui.screens.workspace.CreateWorkspaceScreen
import com.jeeb.app.ui.screens.workspace.JoinWorkspaceScreen
import com.jeeb.app.ui.screens.workspace.OnboardingScreen
import kotlin.reflect.KClass

@Composable
fun JeebRoot(vm: AppViewModel) {
    val gate by vm.gate.collectAsStateWithLifecycle()
    when (val g = gate) {
        Gate.Loading -> SplashContent()
        Gate.SignedOut -> LoginScreen()
        Gate.NeedsUsername -> UsernameScreen()
        is Gate.Main -> MainNav(vm, g)
    }
}

private data class Tab(val route: Route, val klass: KClass<*>, val icon: ImageVector, val label: Int)

private val tabs = listOf(
    Tab(Route.Home, Route.Home::class, Icons.Outlined.Home, R.string.nav_home),
    Tab(Route.Lists, Route.Lists::class, Icons.AutoMirrored.Outlined.ListAlt, R.string.nav_lists),
    Tab(Route.Branches, Route.Branches::class, Icons.Outlined.Category, R.string.nav_branches),
    Tab(Route.Team, Route.Team::class, Icons.Outlined.Groups, R.string.nav_team),
    Tab(Route.Settings, Route.Settings::class, Icons.Outlined.Settings, R.string.nav_settings),
)

@Composable
private fun MainNav(vm: AppViewModel, gate: Gate.Main) {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val dest = backStack?.destination
    val sync by vm.syncState.collectAsStateWithLifecycle()
    val pendingInvite by vm.pendingInvite.collectAsStateWithLifecycle()
    val listLink by vm.listLink.collectAsStateWithLifecycle()
    val ws = gate.activeWorkspaceId
    val startRoute: Route = remember { if (ws == null) Route.Onboarding else Route.Home }

    // Route between onboarding and the main app whenever the active workspace changes.
    LaunchedEffect(ws) {
        val onOnboarding = dest?.hierarchy?.any { d ->
            d.hasRoute(Route.Onboarding::class) || d.hasRoute(Route.CreateWorkspace::class) || d.hasRoute(Route.Join::class)
        } ?: true
        if (ws == null && !onOnboarding) nav.navigateClearing(Route.Onboarding)
        if (ws != null && onOnboarding && dest?.hasRoute(Route.Join::class) != true) nav.navigateClearing(Route.Home)
    }
    LaunchedEffect(pendingInvite) {
        pendingInvite?.let { token ->
            vm.consumeInvite()
            nav.navigate(Route.Join(token))
        }
    }
    LaunchedEffect(listLink, ws) {
        val link = listLink ?: return@LaunchedEffect
        if (ws == link.workspaceId) {
            vm.consumeListLink()
            nav.navigate(Route.ListDetails(link.workspaceId, link.listId))
        }
    }

    val showBottomBar = ws != null && tabs.any { t -> dest?.hierarchy?.any { it.hasRoute(t.klass) } == true }

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    tabs.forEach { tab ->
                        val selected = dest?.hierarchy?.any { it.hasRoute(tab.klass) } == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                nav.navigate(tab.route) {
                                    popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(tab.icon, null) },
                            label = { Text(stringResource(tab.label), style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(bottom = padding.calculateBottomPadding())) {
            SyncBanner(sync)
            NavHost(nav, startDestination = startRoute, modifier = Modifier.weight(1f)) {
                composable<Route.Onboarding> {
                    OnboardingScreen(gate.profile, onCreate = { nav.navigate(Route.CreateWorkspace) }, onJoin = { nav.navigate(Route.Join()) })
                }
                composable<Route.CreateWorkspace> { CreateWorkspaceScreen(onBack = nav::popBackStack, onCreated = { nav.navigateClearing(Route.Home) }) }
                composable<Route.Join> { e ->
                    JoinWorkspaceScreen(
                        initialToken = e.toRoute<Route.Join>().token,
                        onBack = { if (!nav.popBackStack()) nav.navigateClearing(if (ws == null) Route.Onboarding else Route.Home) },
                        onJoined = { nav.navigateClearing(Route.Home) },
                    )
                }
                composable<Route.Home> {
                    HomeScreen(
                        onOpenList = { w, id -> nav.navigate(Route.ListDetails(w, id)) },
                        onCreateList = { w -> nav.navigate(Route.ListEditor(w)) },
                        onNavigate = { nav.navigate(it) },
                    )
                }
                composable<Route.Lists> {
                    ListsScreen(
                        onOpenList = { w, id -> nav.navigate(Route.ListDetails(w, id)) },
                        onCreateList = { w -> nav.navigate(Route.ListEditor(w)) },
                        onSearch = { nav.navigate(Route.Search) },
                    )
                }
                composable<Route.Branches> { BranchesScreen() }
                composable<Route.Team> { TeamScreen(onInvite = { nav.navigate(Route.Invite) }, onActivity = { nav.navigate(Route.Activity) }) }
                composable<Route.Settings> {
                    SettingsScreen(
                        onProfile = { nav.navigate(Route.Profile) },
                        onNotifications = { nav.navigate(Route.Notifications) },
                        onActivity = { nav.navigate(Route.Activity) },
                        onInvites = { nav.navigate(Route.Invite) },
                        onJoin = { nav.navigate(Route.Join()) },
                        onCreateWorkspace = { nav.navigate(Route.CreateWorkspace) },
                    )
                }
                composable<Route.ListDetails> { e ->
                    val r = e.toRoute<Route.ListDetails>()
                    ListDetailsScreen(
                        workspaceId = r.ws, listId = r.listId, onBack = nav::popBackStack,
                        onAddItem = { branchId -> nav.navigate(Route.ItemEditor(r.ws, r.listId, branchId = branchId)) },
                        onEditItem = { itemId -> nav.navigate(Route.ItemEditor(r.ws, r.listId, itemId = itemId)) },
                        onEditList = { nav.navigate(Route.ListEditor(r.ws, r.listId)) },
                    )
                }
                composable<Route.ListEditor> { e ->
                    val r = e.toRoute<Route.ListEditor>()
                    ListEditorScreen(
                        workspaceId = r.ws, listId = r.listId, onBack = nav::popBackStack,
                        onSaved = { id ->
                            nav.popBackStack()
                            if (r.listId == null) nav.navigate(Route.ListDetails(r.ws, id))
                        },
                    )
                }
                composable<Route.ItemEditor> { e ->
                    val r = e.toRoute<Route.ItemEditor>()
                    ItemEditorScreen(r.ws, r.listId, r.itemId, r.branchId, onDone = nav::popBackStack)
                }
                composable<Route.Invite> { InviteScreen(onBack = nav::popBackStack) }
                composable<Route.Activity> { ActivityScreen(onBack = nav::popBackStack) }
                composable<Route.Notifications> {
                    NotificationsScreen(onBack = nav::popBackStack, onOpen = { w, l -> vm.onOpenList(w, l) })
                }
                composable<Route.Profile> { ProfileScreen(onBack = nav::popBackStack) }
                composable<Route.Search> {
                    SearchScreen(onBack = nav::popBackStack, onOpenList = { w, id -> nav.navigate(Route.ListDetails(w, id)) })
                }
            }
            if (DemoMode.enabled) DemoStrip()
        }
    }
}

private fun NavHostController.navigateClearing(route: Route) {
    navigate(route) {
        popUpTo(graph.id) { inclusive = true }
        launchSingleTop = true
    }
}
