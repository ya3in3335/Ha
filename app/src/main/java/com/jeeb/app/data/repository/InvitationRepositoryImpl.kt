package com.jeeb.app.data.repository

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.jeeb.app.BuildConfig
import com.jeeb.app.data.prefs.SessionPreferences
import com.jeeb.app.data.remote.FirestorePaths
import com.jeeb.app.data.remote.FunctionsDataSource
import com.jeeb.app.data.remote.toInvitation
import com.jeeb.app.domain.model.CreatedInvitation
import com.jeeb.app.domain.model.Invitation
import com.jeeb.app.domain.model.InvitePreview
import com.jeeb.app.domain.model.Permission
import com.jeeb.app.domain.model.Role
import com.jeeb.app.domain.repository.InvitationRepository
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class InvitationRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val functions: FunctionsDataSource,
    private val prefs: SessionPreferences,
) : InvitationRepository {

    /** Invitations are admin-only and need the server anyway, so they are not cached in Room. */
    override fun invitations(workspaceId: String): Flow<List<Invitation>> = callbackFlow {
        val reg = firestore.collection(FirestorePaths.invitations(workspaceId))
            .orderBy("createdAt", Query.Direction.DESCENDING).limit(50)
            .addSnapshotListener { snap, err ->
                if (err != null) { close(err); return@addSnapshotListener }
                trySend(snap?.documents?.map { it.toInvitation() }.orEmpty())
            }
        awaitClose { reg.remove() }
    }

    override suspend fun create(
        workspaceId: String, role: Role, permissions: Set<Permission>, expiresInHours: Int?, maxUses: Int?,
    ): CreatedInvitation {
        val r = functions.call(
            "createInvitation",
            mapOf(
                "workspaceId" to workspaceId, "role" to role.wire, "permissions" to Permission.toMap(permissions),
                "expiresInHours" to expiresInHours, "maxUses" to maxUses,
            ),
        )
        val token = r["token"] as String
        return CreatedInvitation(
            inviteId = r["inviteId"] as String,
            token = token,
            link = inviteLink(token),
            expiresAt = (r["expiresAt"] as? Number)?.toLong(),
            maxUses = (r["maxUses"] as? Number)?.toInt(),
        )
    }

    override suspend fun revoke(workspaceId: String, inviteId: String) {
        functions.call("revokeInvitation", mapOf("workspaceId" to workspaceId, "inviteId" to inviteId))
    }

    @Suppress("UNCHECKED_CAST")
    override suspend fun preview(token: String): InvitePreview {
        val r = functions.call("previewInvitation", mapOf("token" to token))
        return InvitePreview(
            workspaceId = r["workspaceId"] as String,
            workspaceName = r["workspaceName"] as? String ?: "",
            invitedBy = r["invitedBy"] as? String,
            role = Role.from(r["role"] as? String),
            permissions = Permission.fromMap(r["permissions"] as? Map<String, Boolean>),
            valid = r["valid"] == true,
            problem = r["problem"] as? String,
            alreadyMember = r["alreadyMember"] == true,
        )
    }

    override suspend fun accept(token: String): String {
        val r = functions.call("acceptInvitation", mapOf("token" to token))
        val ws = r["workspaceId"] as String
        prefs.setActiveWorkspace(ws)
        prefs.setPendingInviteToken(null)
        return ws
    }

    override val pendingToken: Flow<String?> = prefs.pendingInviteToken
    override suspend fun setPendingToken(token: String?) = prefs.setPendingInviteToken(token).let { }

    companion object {
        fun inviteLink(token: String) = "https://${BuildConfig.INVITE_HOST}/invite/$token"

        /** Accepts a raw token or any invite link (https://host/invite/TOKEN or jeeb://invite/TOKEN). */
        fun extractToken(input: String): String? {
            val trimmed = input.trim()
            val candidate = if (trimmed.contains("/invite/")) trimmed.substringAfter("/invite/").substringBefore('?').substringBefore('#').trimEnd('/') else trimmed
            return candidate.takeIf { Regex("^[A-Za-z0-9_-]{20,64}$").matches(it) }
        }
    }
}
