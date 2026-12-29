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
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Storefront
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
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.jeeb.app.ui.components.pressable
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
import com.jeeb.app.ui.screens.workspace.WorkspaceGateScreen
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

private val shopTabs = listOf(
    Tab(Route.Home, Route.Home::class, Icons.Outlined.Home, R.string.nav_home),
    Tab(Route.Lists, Route.Lists::class, Icons.AutoMirrored.Outlined.ListAlt, R.string.nav_lists),
    Tab(Route.Branches, Route.Branches::class, Icons.Outlined.Category, R.string.nav_branches),
    Tab(Route.Team, Route.Team::class, Icons.Outlined.Groups, R.string.nav_team),
    Tab(Route.Settings, Route.Settings::class, Icons.Outlined.Settings, R.string.nav_settings),
)

/** A delivery company swaps lists/branches for its customers and their map. */
private val deliveryTabs = listOf(
    Tab(Route.Home, Route.Home::class, Icons.Outlined.Home, R.string.nav_home),
    Tab(Route.Customers, Route.Customers::class, Icons.Outlined.Storefront, R.string.nav_customers),
    Tab(Route.DeliveryMap(), Route.DeliveryMap::class, Icons.Outlined.Map, R.string.nav_map),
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
    val kind by vm.activeKind.collectAsStateWithLifecycle()
    val delivery = kind == com.jeeb.app.domain.model.WorkspaceKind.DELIVERY
    val tabs = if (delivery) deliveryTabs else shopTabs
    val invitesLink by vm.invitesLink.collectAsStateWithLifecycle()
    LaunchedEffect(invitesLink) { if (invitesLink) { vm.consumeInvitesLink(); nav.navigate(Route.Invites) } }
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
    val supportLink by vm.supportLink.collectAsStateWithLifecycle()
    LaunchedEffect(supportLink, ws) {
        if (supportLink && ws != null) { vm.consumeSupportLink(); nav.navigate(Route.Support) }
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
            AnimatedVisibility(
                showBottomBar,
                enter = slideInVertically(spring(dampingRatio = 0.8f, stiffness = 380f)) { it } + fadeIn(),
                exit = slideOutVertically(tween(220)) { it } + fadeOut(tween(180)),
            ) {
                FloatingNavBar(
                    tabs = tabs,
                    selectedIndex = tabs.indexOfFirst { t -> dest?.hierarchy?.any { it.hasRoute(t.klass) } == true },
                    onSelect = { tab ->
                        nav.navigate(tab.route) {
                            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                )
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(bottom = padding.calculateBottomPadding())) {
            SyncBanner(sync)
            if (ws != null) com.jeeb.app.ui.screens.plans.UpgradePromptHost(onOpenPlans = { nav.navigate(Route.Plans) })
            NavHost(
                nav, startDestination = startRoute, modifier = Modifier.weight(1f),
                // Shared-axis style motion: new screens glide in from the reading side and fade.
                enterTransition = { fadeIn(tween(260, 60)) + slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Start, tween(340, easing = EaseOutCubic)) { it / 7 } },
                exitTransition = { fadeOut(tween(160)) + scaleOut(tween(260), targetScale = 0.96f) },
                popEnterTransition = { fadeIn(tween(260, 60)) + scaleIn(tween(300, easing = EaseOutCubic), initialScale = 0.96f) },
                popExitTransition = { fadeOut(tween(160)) + slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.End, tween(280)) { it / 7 } },
            ) {
                composable<Route.Onboarding> {
                    WorkspaceGateScreen(gate.profile, onCreate = { nav.navigate(Route.CreateWorkspace) }, onJoin = { nav.navigate(Route.Join()) })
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
                    if (delivery) com.jeeb.app.ui.screens.delivery.DeliveryHomeScreen(
                        onCustomers = { nav.navigate(Route.Customers) { launchSingleTop = true } },
                        onMap = { nav.navigate(Route.DeliveryMap()) { launchSingleTop = true } },
                        onNewCustomer = { ws?.let { nav.navigate(Route.CustomerEditor(it)) } },
                        onTeam = { nav.navigate(Route.Team) { launchSingleTop = true } },
                        onActivate = { nav.navigate(Route.Plans) },
                        onOpenCustomer = { id -> ws?.let { nav.navigate(Route.CustomerEditor(it, id)) } },
                        invites = { com.jeeb.app.ui.screens.delivery.InvitesCard() },
                        promo = { com.jeeb.app.ui.screens.appnova.AppnovaBannerSlot({ nav.navigate(Route.Appnova) { launchSingleTop = true } }) },
                    ) else HomeScreen(
                        onOpenList = { w, id -> nav.navigate(Route.ListDetails(w, id)) },
                        onCreateList = { w -> nav.navigate(Route.ListEditor(w)) },
                        onNavigate = { nav.navigate(it) },
                        nudge = { com.jeeb.app.ui.screens.plans.PlanNudgeCard({ nav.navigate(Route.Plans) }) },
                        invites = { com.jeeb.app.ui.screens.delivery.InvitesCard() },
                        promo = { com.jeeb.app.ui.screens.appnova.AppnovaBannerSlot({ nav.navigate(Route.Appnova) { launchSingleTop = true } }) },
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
                        onPlans = { nav.navigate(Route.Plans) },
                        onSupport = { nav.navigate(Route.Support) },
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
                    NotificationsScreen(onBack = nav::popBackStack, onOpen = { w, l -> vm.onOpenList(w, l) }, onSupport = { nav.navigate(Route.Support) },
                        onInvites = { nav.navigate(Route.Invites) }, onCustomers = { nav.navigate(Route.Customers) })
                }
                composable<Route.Profile> { ProfileScreen(onBack = nav::popBackStack) }
                composable<Route.Plans> {
                    com.jeeb.app.ui.screens.plans.PlansScreen(onBack = nav::popBackStack, onOpenSupport = { nav.navigate(Route.Support) })
                }
                composable<Route.Appnova> { com.jeeb.app.ui.screens.appnova.AppnovaScreen(onBack = nav::popBackStack) }
                composable<Route.Support> { com.jeeb.app.ui.screens.support.SupportScreen(onBack = nav::popBackStack) }
                composable<Route.Customers> {
                    com.jeeb.app.ui.screens.delivery.CustomersScreen(
                        onAdd = { ws?.let { nav.navigate(Route.CustomerEditor(it)) } },
                        onEdit = { id -> ws?.let { nav.navigate(Route.CustomerEditor(it, id)) } },
                        onActivate = { nav.navigate(Route.Plans) },
                    )
                }
                composable<Route.DeliveryMap> { e ->
                    com.jeeb.app.ui.screens.delivery.DeliveryMapScreen(
                        onEdit = { id -> ws?.let { nav.navigate(Route.CustomerEditor(it, id)) } },
                        focusId = e.toRoute<Route.DeliveryMap>().focusId,
                    )
                }
                composable<Route.CustomerEditor> { e ->
                    val r = e.toRoute<Route.CustomerEditor>()
                    com.jeeb.app.ui.screens.delivery.CustomerEditorScreen(r.ws, r.id, onDone = nav::popBackStack)
                }
                composable<Route.Invites> {
                    com.jeeb.app.ui.screens.delivery.InvitesScreen(onBack = { if (!nav.popBackStack()) nav.navigateClearing(Route.Home) }, onAccepted = { nav.navigateClearing(Route.Home) })
                }
                composable<Route.Search> {
                    SearchScreen(onBack = nav::popBackStack, onOpenList = { w, id -> nav.navigate(Route.ListDetails(w, id)) })
                }
            }
            if (DemoMode.enabled) DemoStrip()
        }
    }
}

/** Floating, rounded bottom bar; the selected tab grows into a pill with its label. */
@Composable
private fun FloatingNavBar(tabs: List<Tab>, selectedIndex: Int, onSelect: (Tab) -> Unit) {
    val x = com.jeeb.app.ui.theme.Jeeb.extras
    Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row(
            Modifier.fillMaxWidth()
                .shadow(20.dp, RoundedCornerShape(30.dp), ambientColor = x.shadow, spotColor = x.shadow)
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(30.dp))
                .border(1.dp, x.cardBorder, RoundedCornerShape(30.dp))
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEachIndexed { i, tab ->
                val selected = i == selectedIndex
                val bg by animateColorAsState(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent, tween(300), label = "tabBg")
                val fg by animateColorAsState(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, tween(300), label = "tabFg")
                Row(
                    Modifier.pressable({ onSelect(tab) }, shape = RoundedCornerShape(22.dp))
                        .background(bg, RoundedCornerShape(22.dp))
                        .animateContentSize(spring(dampingRatio = 0.75f, stiffness = 400f))
                        .padding(horizontal = if (selected) 14.dp else 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(tab.icon, stringResource(tab.label), tint = fg, modifier = Modifier.size(22.dp))
                    if (selected) {
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(tab.label), color = fg, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                    }
                }
            }
        }
    }
}

private fun NavHostController.navigateClearing(route: Route) {
    navigate(route) {
        popUpTo(graph.id) { inclusive = true }
        launchSingleTop = true
    }
}
