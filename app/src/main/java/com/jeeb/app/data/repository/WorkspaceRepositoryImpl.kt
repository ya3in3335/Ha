package com.jeeb.app.data.repository

import com.google.firebase.auth.FirebaseAuth
import com.jeeb.app.data.local.JeebDatabase
import com.jeeb.app.data.local.toDomain
import com.jeeb.app.data.prefs.SessionPreferences
import com.jeeb.app.data.remote.ServerlessBackend
import com.jeeb.app.domain.model.Member
import com.jeeb.app.domain.model.Membership
import com.jeeb.app.domain.model.Permission
import com.jeeb.app.domain.model.Role
import com.jeeb.app.domain.model.WorkspaceInvite
import com.jeeb.app.domain.repository.WorkspaceRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class WorkspaceRepositoryImpl @Inject constructor(
    private val auth: FirebaseAuth,
    private val db: JeebDatabase,
    private val prefs: SessionPreferences,
    private val backend: ServerlessBackend,
    private val authUid: AuthUidProvider,
) : WorkspaceRepository {

    override val memberships: Flow<List<Membership>> = authUid.uid.flatMapLatest { uid ->
        if (uid == null) flowOf(emptyList()) else db.membershipDao().observe(uid).map { l -> l.map { it.toDomain() } }
    }

    override val activeWorkspaceId: Flow<String?> = prefs.activeWorkspaceId

    override suspend fun setActiveWorkspace(workspaceId: String) = prefs.setActiveWorkspace(workspaceId).let { }

    override suspend fun createWorkspace(name: String, kind: com.jeeb.app.domain.model.WorkspaceKind): String {
        val id = backend.createWorkspace(name, kind)
        prefs.setActiveWorkspace(id)
        return id
    }

    override suspend fun renameWorkspace(workspaceId: String, name: String) {
        backend.renameWorkspace(workspaceId, name)
    }

    override fun members(workspaceId: String): Flow<List<Member>> =
        db.memberDao().observe(workspaceId).map { l -> l.map { it.toDomain() } }

    override fun me(workspaceId: String): Flow<Member?> = authUid.uid.flatMapLatest { uid ->
        if (uid == null) flowOf(null) else db.memberDao().observeOne(workspaceId, uid).map { it?.toDomain() }
    }

    override suspend fun updateMember(workspaceId: String, uid: String, role: Role, permissions: Set<Permission>) {
        backend.updateMember(workspaceId, uid, role, permissions)
    }

    override suspend fun removeMember(workspaceId: String, uid: String) {
        backend.removeMember(workspaceId, uid)
    }

    override suspend fun leaveWorkspace(workspaceId: String) {
        backend.leaveWorkspace(workspaceId)
        prefs.setActiveWorkspace(null)
    }

    // ── invitations by username ──
    override suspend fun inviteByUsername(workspaceId: String, username: String, role: Role): String =
        backend.inviteByUsername(workspaceId, username, role)

    override fun sentInvites(workspaceId: String): Flow<List<WorkspaceInvite>> =
        backend.pendingInvitesQuery(workspaceId).liveList { it.toWorkspaceInvite() }
            .map { l -> l.sortedByDescending { it.createdAt ?: Long.MAX_VALUE } }

    override suspend fun cancelInvite(workspaceId: String, inviteeUid: String) = backend.cancelInvite(workspaceId, inviteeUid)

    override val myInvites: Flow<List<WorkspaceInvite>> = authUid.uid.flatMapLatest { uid ->
        if (uid == null) flowOf(emptyList())
        else backend.myInvitesQuery().liveList { it.toWorkspaceInvite() }.map { l -> l.sortedByDescending { it.createdAt ?: Long.MAX_VALUE } }
    }

    override suspend fun acceptInvite(workspaceId: String) {
        backend.acceptUsernameInvite(workspaceId)
        prefs.setActiveWorkspace(workspaceId)
    }

    override suspend fun declineInvite(workspaceId: String) = backend.declineInvite(workspaceId)
}
