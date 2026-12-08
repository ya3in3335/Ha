package com.jeeb.app.ui.screens.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.jeeb.app.R
import com.jeeb.app.domain.model.Membership
import com.jeeb.app.domain.model.UserProfile
import com.jeeb.app.domain.repository.AuthRepository
import com.jeeb.app.domain.repository.AuthState
import com.jeeb.app.domain.repository.WorkspaceRepository
import com.jeeb.app.ui.components.Avatar
import com.jeeb.app.ui.components.BaseViewModel
import com.jeeb.app.ui.components.JeebTopBar
import com.jeeb.app.ui.components.SectionHeader
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class ProfileViewModel @Inject constructor(private val auth: AuthRepository, private val workspaces: WorkspaceRepository) : BaseViewModel() {
    val profile: StateFlow<UserProfile?> = auth.authState.map { (it as? AuthState.Ready)?.profile }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val memberships: StateFlow<List<Membership>> = workspaces.memberships.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    fun saveName(n: String) = launchSafely { auth.updateDisplayName(n); message("تم الحفظ") }
    val activeId: StateFlow<String?> = workspaces.activeWorkspaceId.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    fun switchTo(id: String) = launchSafely { workspaces.setActiveWorkspace(id); message("تم التبديل") }
}

@Composable
fun ProfileScreen(onBack: () -> Unit, vm: ProfileViewModel = hiltViewModel()) {
    val profile by vm.profile.collectAsStateWithLifecycle()
    val memberships by vm.memberships.collectAsStateWithLifecycle()
    val activeId by vm.activeId.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
    var name by remember(profile?.displayName) { mutableStateOf(profile?.displayName.orEmpty()) }
    Scaffold(topBar = { JeebTopBar(stringResource(R.string.profile_title), onBack = onBack) }, snackbarHost = { SnackbarHost(snackbar) }) { p ->
        val pr = profile ?: return@Scaffold
        Column(Modifier.padding(p).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Avatar(pr.displayName ?: pr.username, pr.photoUrl, 88)
            Text("@${pr.username}", style = MaterialTheme.typography.headlineSmall)
            pr.email?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            OutlinedTextField(name, { name = it.take(100) }, label = { Text(stringResource(R.string.profile_display_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                trailingIcon = { if (name != pr.displayName.orEmpty() && name.isNotBlank()) TextButton(onClick = { vm.saveName(name) }) { Text(stringResource(R.string.save)) } })
            SectionHeader(stringResource(R.string.profile_workspaces))
            Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                memberships.forEach { m ->
                    ListItem(
                        headlineContent = { Text(m.workspaceName) }, supportingContent = { Text(m.role.labelAr) },
                        trailingContent = {
                            if (m.workspaceId == activeId) Text(stringResource(R.string.workspace_current), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                            else TextButton(onClick = { vm.switchTo(m.workspaceId) }) { Text(stringResource(R.string.workspace_switch)) }
                        },
                        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
                    )
                }
            }
        }
    }
}
