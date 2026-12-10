package com.jeeb.app.data.repository

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.jeeb.app.BuildConfig
import com.jeeb.app.data.prefs.SessionPreferences
import com.jeeb.app.data.remote.FirestorePaths
import com.jeeb.app.data.remote.ServerlessBackend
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
    private val backend: ServerlessBackend,
    private val prefs: SessionPreferences,
) : InvitationRepository {

    /** Invitations are admin-only and need the server anyway, so they are not cached in Room. */
    override fun invitations(workspaceId: String): Flow<List<Invitation>> = callbackFlow {
        val reg = backend.invitationsQuery(workspaceId)
            .addSnapshotListener { snap, err ->
                if (err != null) { close(err); return@addSnapshotListener }
                trySend(snap?.documents?.map { it.toInvitation() }.orEmpty())
            }
        awaitClose { reg.remove() }
    }

    override suspend fun create(
        workspaceId: String, role: Role, permissions: Set<Permission>, expiresInHours: Int?, maxUses: Int?,
    ): CreatedInvitation {
        return backend.createInvitation(workspaceId, role, permissions, expiresInHours, maxUses)
    }

    override suspend fun revoke(workspaceId: String, inviteId: String) = backend.revokeInvitation(workspaceId, inviteId)

    override suspend fun preview(token: String): InvitePreview = backend.previewInvitation(token)

    override suspend fun accept(token: String): String {
        val ws = backend.acceptInvitation(token)
        prefs.setActiveWorkspace(ws)
        prefs.setPendingInviteToken(null)
        return ws
    }

    override val pendingToken: Flow<String?> = prefs.pendingInviteToken
    override suspend fun setPendingToken(token: String?) = prefs.setPendingInviteToken(token).let { }

    companion object {
        fun inviteLink(token: String) = ServerlessBackend.inviteLink(token)

        /** Accepts a raw token or any invite link (https://host/invite/TOKEN or jeeb://invite/TOKEN). */
        fun extractToken(input: String): String? {
            val trimmed = input.trim()
            val candidate = if (trimmed.contains("/invite/")) trimmed.substringAfter("/invite/").substringBefore('?').substringBefore('#').trimEnd('/') else trimmed
            return candidate.takeIf { Regex("^[A-Za-z0-9_-]{20,64}$").matches(it) }
        }
    }
}
