package com.jeeb.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jeeb.app.data.prefs.SessionPreferences
import com.jeeb.app.data.prefs.ThemeMode
import com.jeeb.app.domain.model.SyncState
import com.jeeb.app.domain.model.UserProfile
import com.jeeb.app.domain.repository.AuthRepository
import com.jeeb.app.domain.repository.AuthState
import com.jeeb.app.domain.repository.InvitationRepository
import com.jeeb.app.domain.repository.SyncRepository
import com.jeeb.app.domain.repository.WorkspaceRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface Gate {
    data object Loading : Gate
    data object SignedOut : Gate
    data object NeedsUsername : Gate
    data class Main(val profile: UserProfile, val activeWorkspaceId: String?) : Gate
}

data class ListDeepLink(val workspaceId: String, val listId: String)

@HiltViewModel
class AppViewModel @Inject constructor(
    auth: AuthRepository,
    private val workspaces: WorkspaceRepository,
    private val invitations: InvitationRepository,
    prefs: SessionPreferences,
    sync: SyncRepository,
    plans: com.jeeb.app.domain.repository.PlanRepository,
) : ViewModel() {

    val theme: StateFlow<ThemeMode> = prefs.themeMode.stateIn(viewModelScope, SharingStarted.Eagerly, ThemeMode.SYSTEM)
    val syncState: StateFlow<SyncState> = sync.state

    val gate: StateFlow<Gate> = combine(auth.authState, workspaces.activeWorkspaceId) { a, ws ->
        when (a) {
            AuthState.Loading -> Gate.Loading
            AuthState.SignedOut -> Gate.SignedOut
            is AuthState.NeedsUsername -> Gate.NeedsUsername
            is AuthState.Ready -> Gate.Main(a.profile, ws)
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, Gate.Loading)

    val pendingInvite: StateFlow<String?> = invitations.pendingToken.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _listLink = MutableStateFlow<ListDeepLink?>(null)
    val listLink: StateFlow<ListDeepLink?> = _listLink

    fun onInviteToken(token: String) = viewModelScope.launch { invitations.setPendingToken(token) }
    fun consumeInvite() = viewModelScope.launch { invitations.setPendingToken(null) }

    fun onOpenList(workspaceId: String, listId: String) = viewModelScope.launch {
        workspaces.setActiveWorkspace(workspaceId)
        _listLink.value = ListDeepLink(workspaceId, listId)
    }
    fun consumeListLink() { _listLink.value = null }

    private val _supportLink = MutableStateFlow(false)
    /** A "support replied" notification was tapped. */
    val supportLink: StateFlow<Boolean> = _supportLink
    fun onOpenSupport() { _supportLink.value = true }
    fun consumeSupportLink() { _supportLink.value = false }

    /** Shop or delivery company: decides the bottom tabs and the home screen. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val activeKind: StateFlow<com.jeeb.app.domain.model.WorkspaceKind> = workspaces.activeWorkspaceId
        .flatMapLatest { ws -> if (ws == null) kotlinx.coroutines.flow.flowOf(com.jeeb.app.domain.model.WorkspaceKind.SHOP) else plans.plan(ws).map { it.kind } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, com.jeeb.app.domain.model.WorkspaceKind.SHOP)

    private val _invitesLink = MutableStateFlow(false)
    /** A "you were invited" notification was tapped. */
    val invitesLink: StateFlow<Boolean> = _invitesLink
    fun onOpenInvites() { _invitesLink.value = true }
    fun consumeInvitesLink() { _invitesLink.value = false }
}
