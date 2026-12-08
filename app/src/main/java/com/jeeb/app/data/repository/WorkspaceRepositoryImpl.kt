package com.jeeb.app.data.repository

import com.google.firebase.auth.FirebaseAuth
import com.jeeb.app.data.local.JeebDatabase
import com.jeeb.app.data.local.toDomain
import com.jeeb.app.data.prefs.SessionPreferences
import com.jeeb.app.data.remote.FunctionsDataSource
import com.jeeb.app.domain.model.Member
import com.jeeb.app.domain.model.Membership
import com.jeeb.app.domain.model.Permission
import com.jeeb.app.domain.model.Role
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
    private val functions: FunctionsDataSource,
    private val authUid: AuthUidProvider,
) : WorkspaceRepository {

    override val memberships: Flow<List<Membership>> = authUid.uid.flatMapLatest { uid ->
        if (uid == null) flowOf(emptyList()) else db.membershipDao().observe(uid).map { l -> l.map { it.toDomain() } }
    }

    override val activeWorkspaceId: Flow<String?> = prefs.activeWorkspaceId

    override suspend fun setActiveWorkspace(workspaceId: String) = prefs.setActiveWorkspace(workspaceId).let { }

    override suspend fun createWorkspace(name: String): String {
        val r = functions.call("createWorkspace", mapOf("name" to name))
        val id = r["workspaceId"] as String
        prefs.setActiveWorkspace(id)
        return id
    }

    override suspend fun renameWorkspace(workspaceId: String, name: String) {
        functions.call("renameWorkspace", mapOf("workspaceId" to workspaceId, "name" to name))
    }

    override fun members(workspaceId: String): Flow<List<Member>> =
        db.memberDao().observe(workspaceId).map { l -> l.map { it.toDomain() } }

    override fun me(workspaceId: String): Flow<Member?> = authUid.uid.flatMapLatest { uid ->
        if (uid == null) flowOf(null) else db.memberDao().observeOne(workspaceId, uid).map { it?.toDomain() }
    }

    override suspend fun updateMember(workspaceId: String, uid: String, role: Role, permissions: Set<Permission>) {
        functions.call(
            "updateMember",
            mapOf("workspaceId" to workspaceId, "uid" to uid, "role" to role.wire, "permissions" to Permission.toMap(permissions)),
        )
    }

    override suspend fun removeMember(workspaceId: String, uid: String) {
        functions.call("removeMember", mapOf("workspaceId" to workspaceId, "uid" to uid))
    }

    override suspend fun leaveWorkspace(workspaceId: String) {
        functions.call("leaveWorkspace", mapOf("workspaceId" to workspaceId))
        prefs.setActiveWorkspace(null)
    }
}
