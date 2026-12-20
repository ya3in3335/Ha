package com.jeeb.app.ui.screens.team

import androidx.lifecycle.viewModelScope
import com.jeeb.app.domain.model.CreatedInvitation
import com.jeeb.app.domain.model.Invitation
import com.jeeb.app.domain.model.Member
import com.jeeb.app.domain.model.Permission
import com.jeeb.app.domain.model.Role
import com.jeeb.app.domain.repository.InvitationRepository
import com.jeeb.app.domain.repository.WorkspaceRepository
import com.jeeb.app.ui.components.BaseViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject

data class TeamUi(
    val workspaceId: String = "",
    val workspaceName: String = "",
    val members: List<Member> = emptyList(),
    val me: Member? = null,
    val loaded: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TeamViewModel @Inject constructor(
    private val workspaces: WorkspaceRepository,
    private val planGuard: com.jeeb.app.domain.usecase.PlanGuard,
) : BaseViewModel() {
    /** Invitations by username still waiting for an answer (admins). */
    val pending: StateFlow<List<com.jeeb.app.domain.model.WorkspaceInvite>> = workspaces.activeWorkspaceId.filterNotNull()
        .flatMapLatest { ws -> workspaces.me(ws).flatMapLatest { me ->
            if (me?.role == Role.ADMIN) workspaces.sentInvites(ws) else kotlinx.coroutines.flow.flowOf(emptyList())
        } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _inviting = MutableStateFlow(false)
    val inviting: StateFlow<Boolean> = _inviting
    private val _invited = kotlinx.coroutines.channels.Channel<String>(kotlinx.coroutines.channels.Channel.CONFLATED)
    val invited = _invited.receiveAsFlow()

    fun inviteByUsername(username: String, role: Role) {
        if (username.isBlank()) { message("اكتب اسم المستخدم"); return }
        _inviting.value = true
        launchSafely(onError = { _inviting.value = false; message(it) }) {
            val ws = ws()
            planGuard.check(ws, com.jeeb.app.domain.model.LimitKind.MEMBERS)
            val name = workspaces.inviteByUsername(ws, username, role)
            _inviting.value = false
            message("أُرسلت الدعوة إلى @$name — تظهر له في التطبيق ليقبل أو يرفض")
            _invited.send(name)
        }
    }

    fun cancelInvite(inviteeUid: String) = launchSafely { workspaces.cancelInvite(ws(), inviteeUid); message("أُلغيت الدعوة") }

    val ui: StateFlow<TeamUi> = workspaces.activeWorkspaceId.filterNotNull().flatMapLatest { ws ->
        combine(workspaces.members(ws), workspaces.me(ws), workspaces.memberships) { m, me, ms ->
            TeamUi(ws, ms.firstOrNull { it.workspaceId == ws }?.workspaceName.orEmpty(), m.sortedWith(compareBy({ it.role != Role.ADMIN }, { it.username })), me, true)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), TeamUi())

    private suspend fun ws() = workspaces.activeWorkspaceId.filterNotNull().first()

    fun updateMember(uid: String, role: Role, perms: Set<Permission>) = launchSafely {
        workspaces.updateMember(ws(), uid, role, perms); message("تم حفظ الصلاحيات")
    }
    fun remove(uid: String) = launchSafely { workspaces.removeMember(ws(), uid); message("تمت إزالة العضو") }
    fun rename(name: String) = launchSafely { workspaces.renameWorkspace(ws(), name); message("تم تعديل الاسم") }
}

data class InviteUi(
    val role: Role = Role.MEMBER,
    val permissions: Set<Permission> = Permission.memberDefaults,
    val expiresInHours: Int? = 24 * 7,
    val maxUses: Int? = 1,
    val creating: Boolean = false,
    val created: CreatedInvitation? = null,
    val workspaceName: String = "",
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class InviteViewModel @Inject constructor(
    private val workspaces: WorkspaceRepository,
    private val invitations: InvitationRepository,
    private val planGuard: com.jeeb.app.domain.usecase.PlanGuard,
) : BaseViewModel() {
    private val _ui = MutableStateFlow(InviteUi())
    val ui: StateFlow<InviteUi> = _ui

    val isAdmin: StateFlow<Boolean?> = workspaces.activeWorkspaceId.filterNotNull()
        .flatMapLatest { workspaces.me(it) }
        .map { me -> me?.let { it.role == Role.ADMIN } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val invitationsList: StateFlow<List<Invitation>> = workspaces.activeWorkspaceId.filterNotNull()
        .flatMapLatest { ws -> invitations.invitations(ws).catch { emit(emptyList()) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        launchSafely {
            val ws = workspaces.activeWorkspaceId.filterNotNull().first()
            val name = workspaces.memberships.first().firstOrNull { it.workspaceId == ws }?.workspaceName.orEmpty()
            _ui.update { it.copy(workspaceName = name) }
        }
    }

    fun update(block: (InviteUi) -> InviteUi) = _ui.update(block)
    fun togglePermission(p: Permission) = _ui.update { it.copy(permissions = if (p in it.permissions) it.permissions - p else it.permissions + p) }

    fun create() {
        val u = _ui.value
        _ui.update { it.copy(creating = true, created = null) }
        launchSafely(onError = { _ui.update { s -> s.copy(creating = false) }; message(it) }) {
            val ws = workspaces.activeWorkspaceId.filterNotNull().first()
            planGuard.check(ws, com.jeeb.app.domain.model.LimitKind.MEMBERS)
            val c = invitations.create(ws, u.role, u.permissions, u.expiresInHours, u.maxUses)
            _ui.update { it.copy(creating = false, created = c) }
        }
    }

    /** Re-create an invitation with the same settings (tokens are never stored, so links cannot be re-shown). */
    fun regenerate(inv: Invitation) {
        val hours = inv.expiresAt?.let { exp -> inv.createdAt?.let { ((exp - it) / 3_600_000L).toInt().coerceAtLeast(1) } }
        _ui.update { it.copy(role = inv.role, permissions = inv.permissions, expiresInHours = hours, maxUses = inv.maxUses) }
        create()
    }

    fun revoke(inv: Invitation) = launchSafely {
        invitations.revoke(workspaces.activeWorkspaceId.filterNotNull().first(), inv.id)
        message("تم إلغاء الدعوة")
    }
}
