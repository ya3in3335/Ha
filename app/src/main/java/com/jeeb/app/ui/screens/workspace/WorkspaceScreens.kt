package com.jeeb.app.ui.screens.workspace

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.AddBusiness
import androidx.compose.material.icons.outlined.GroupAdd
import androidx.compose.material.icons.outlined.LocalShipping
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jeeb.app.R
import com.jeeb.app.domain.model.Membership
import com.jeeb.app.domain.model.Permission
import com.jeeb.app.domain.model.Role
import com.jeeb.app.domain.model.UserProfile
import com.jeeb.app.domain.model.WorkspaceKind
import com.jeeb.app.ui.components.ErrorText
import com.jeeb.app.ui.components.JeebTopBar
import com.jeeb.app.ui.components.LoadingButton
import com.jeeb.app.ui.screens.setup.AppLogo

/**
 * Shown when no workspace is open. With several workspaces the user picks one (the list comes
 * first); creating or joining another one is always offered underneath. A single workspace is
 * opened automatically by the sync layer, so this screen is not shown for it.
 */
@Composable
fun OnboardingScreen(
    profile: UserProfile,
    onCreate: () -> Unit,
    onJoin: () -> Unit,
    memberships: List<Membership> = emptyList(),
    onPick: (String) -> Unit = {},
    showInvites: Boolean = false,
) {
    val picking = memberships.isNotEmpty()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(Modifier.height(32.dp))
        AppLogo(72)
        Text(stringResource(R.string.workspace_welcome, profile.username.orEmpty()), style = MaterialTheme.typography.headlineSmall)
        if (picking) {
            Text(stringResource(R.string.workspace_pick_body), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.workspace_pick_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
            memberships.forEach { m ->
                ChoiceCard(Icons.Outlined.Storefront, m.workspaceName.ifBlank { "—" }, m.role.labelAr) { onPick(m.workspaceId) }
            }
            Text(
                stringResource(R.string.workspace_pick_other), style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp),
            )
        } else {
            Text(stringResource(R.string.workspace_onboarding), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
        }
        // Invitations by username (e.g. a driver invited by a delivery company) appear right here.
        if (showInvites) com.jeeb.app.ui.screens.delivery.InvitesCard()
        ChoiceCard(Icons.Outlined.AddBusiness, stringResource(R.string.workspace_create), "محل أو شركة توصيل", onCreate)
        ChoiceCard(Icons.Outlined.GroupAdd, stringResource(R.string.workspace_join), stringResource(R.string.join_paste), onJoin)
    }
}

/** Stateful wrapper used by navigation. */
@Composable
fun WorkspaceGateScreen(profile: UserProfile, onCreate: () -> Unit, onJoin: () -> Unit, vm: WorkspacePickerViewModel = hiltViewModel()) {
    val memberships by vm.memberships.collectAsStateWithLifecycle()
    OnboardingScreen(profile, onCreate, onJoin, memberships, vm::open, showInvites = true)
}

@Composable
private fun ChoiceCard(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    ElevatedCard(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
            Column(Modifier.padding(start = 16.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun CreateWorkspaceScreen(onBack: () -> Unit, onCreated: () -> Unit, vm: CreateWorkspaceViewModel = hiltViewModel()) {
    val name by vm.name.collectAsStateWithLifecycle()
    val loading by vm.loading.collectAsStateWithLifecycle()
    val kind by vm.kind.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
    LaunchedEffect(Unit) { vm.created.collect { onCreated() } }
    Scaffold(topBar = { JeebTopBar(stringResource(R.string.workspace_create), onBack = onBack) }, snackbarHost = { SnackbarHost(snackbar) }) { p ->
        Column(Modifier.padding(p).verticalScroll(rememberScrollState()).padding(20.dp).imePadding(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("ماذا تريد أن تنشئ؟", style = MaterialTheme.typography.titleMedium)
            KindCard(Icons.Outlined.Storefront, "محل", "قوائم مشتريات وفروع وفريق المحل", kind == WorkspaceKind.SHOP) { vm.kind.value = WorkspaceKind.SHOP }
            KindCard(Icons.Outlined.LocalShipping, "شركة توصيل", "سجّل زبائنك الأوفياء بالهاتف والموقع بالضبط، خريطة، وادعُ السائقين باسم المستخدم. (اشتراك مدفوع)",
                kind == WorkspaceKind.DELIVERY) { vm.kind.value = WorkspaceKind.DELIVERY }
            OutlinedTextField(
                value = name, onValueChange = { vm.name.value = it.take(60) },
                label = { Text(if (kind == WorkspaceKind.DELIVERY) "اسم الشركة" else stringResource(R.string.workspace_name)) },
                placeholder = { Text(if (kind == WorkspaceKind.DELIVERY) "مثال: توصيل الجزائر السريع" else stringResource(R.string.workspace_create_hint)) },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            LoadingButton(stringResource(R.string.workspace_create), loading, vm::create, Modifier.fillMaxWidth(), enabled = name.trim().length >= 2)
        }
    }
}

@Composable
private fun KindCard(icon: ImageVector, title: String, subtitle: String, selected: Boolean, onClick: () -> Unit) {
    Card(
        onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(if (selected) 2.dp else 1.dp,
            if (selected) MaterialTheme.colorScheme.primary else com.jeeb.app.ui.theme.Jeeb.extras.cardBorder),
    ) {
        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(34.dp))
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (selected) Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
fun JoinWorkspaceScreen(initialToken: String?, onBack: () -> Unit, onJoined: () -> Unit, vm: JoinWorkspaceViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(initialToken) { vm.init(initialToken) }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
    LaunchedEffect(Unit) { vm.joined.collect { onJoined() } }

    Scaffold(topBar = { JeebTopBar(stringResource(R.string.join_title), onBack = onBack) }, snackbarHost = { SnackbarHost(snackbar) }) { p ->
        Column(
            Modifier.padding(p).verticalScroll(rememberScrollState()).padding(20.dp).imePadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            OutlinedTextField(
                value = ui.input, onValueChange = vm::onInput,
                label = { Text(stringResource(R.string.join_paste)) },
                singleLine = true, modifier = Modifier.fillMaxWidth(), isError = ui.error != null,
            )
            ErrorText(ui.error)
            if (ui.preview == null) {
                LoadingButton(stringResource(R.string.join_check), ui.loading, vm::check, Modifier.fillMaxWidth(), enabled = ui.input.isNotBlank())
            }
            ui.preview?.let { p ->
                Card(shape = MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                    Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.join_invited_to), style = MaterialTheme.typography.labelLarge)
                        Text(p.workspaceName, style = MaterialTheme.typography.headlineSmall)
                        p.invitedBy?.let { Text(stringResource(R.string.join_invited_by, it)) }
                        Text(stringResource(R.string.join_your_role, p.role.labelAr))
                        Text(stringResource(R.string.join_permissions), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                        val perms = if (p.role == Role.ADMIN) Permission.entries.toSet() else p.permissions
                        perms.forEach { perm ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Check, null, Modifier.size(18.dp))
                                Text(perm.labelAr, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
                when {
                    p.alreadyMember -> {
                        Text(stringResource(R.string.join_already_member), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedButton(onClick = vm::openExisting, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.join_open_workspace)) }
                    }
                    !p.valid -> ErrorText(p.problem)
                    else -> LoadingButton(stringResource(R.string.join_accept), ui.accepting, vm::accept, Modifier.fillMaxWidth())
                }
            }
        }
    }
}
