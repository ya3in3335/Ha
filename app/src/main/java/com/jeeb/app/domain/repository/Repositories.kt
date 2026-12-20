package com.jeeb.app.domain.repository

import com.jeeb.app.domain.model.Activity
import com.jeeb.app.domain.model.AppNotification
import com.jeeb.app.domain.model.Branch
import com.jeeb.app.domain.model.CreatedInvitation
import com.jeeb.app.domain.model.Invitation
import com.jeeb.app.domain.model.InvitePreview
import com.jeeb.app.domain.model.Item
import com.jeeb.app.domain.model.ItemStatus
import com.jeeb.app.domain.model.ListStatus
import com.jeeb.app.domain.model.Member
import com.jeeb.app.domain.model.Membership
import com.jeeb.app.domain.model.NotificationPrefs
import com.jeeb.app.domain.model.Permission
import com.jeeb.app.domain.model.Priority
import com.jeeb.app.domain.model.Role
import com.jeeb.app.domain.model.ShoppingList
import com.jeeb.app.domain.model.SyncState
import com.jeeb.app.domain.model.UserProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

sealed interface AuthState {
    data object Loading : AuthState
    data object SignedOut : AuthState
    data class NeedsUsername(val uid: String) : AuthState
    data class Ready(val profile: UserProfile) : AuthState
}

interface AuthRepository {
    val authState: StateFlow<AuthState>
    val currentUid: String?
    /** Exchanges a Google ID token (from Credential Manager) for a Firebase session. */
    suspend fun signInWithGoogleIdToken(idToken: String)
    suspend fun checkUsername(username: String): Pair<Boolean, String>
    suspend fun claimUsername(username: String)
    suspend fun updateNotificationPrefs(prefs: NotificationPrefs)
    suspend fun updateDisplayName(name: String)
    suspend fun signOut()
}

/** The signed-in user's conversation with the app's support (answered from the admin app). */
interface SupportRepository {
    val messages: Flow<List<com.jeeb.app.domain.model.SupportMessage>>
    /** True when support has replied and the user has not opened the chat since. */
    val unread: Flow<Boolean>
    suspend fun send(text: String, request: com.jeeb.app.domain.model.ActivationRequest? = null)
    suspend fun markRead()
}

interface WorkspaceRepository {
    val memberships: Flow<List<Membership>>
    val activeWorkspaceId: Flow<String?>
    suspend fun setActiveWorkspace(workspaceId: String)
    suspend fun createWorkspace(name: String, kind: com.jeeb.app.domain.model.WorkspaceKind = com.jeeb.app.domain.model.WorkspaceKind.SHOP): String
    suspend fun renameWorkspace(workspaceId: String, name: String)
    fun members(workspaceId: String): Flow<List<Member>>
    fun me(workspaceId: String): Flow<Member?>
    suspend fun updateMember(workspaceId: String, uid: String, role: Role, permissions: Set<Permission>)
    suspend fun removeMember(workspaceId: String, uid: String)
    suspend fun leaveWorkspace(workspaceId: String)

    // ── invitations by username: the invitee accepts or declines in the app ──
    /** Sends an invitation to @username; returns the invitee's display name. */
    suspend fun inviteByUsername(workspaceId: String, username: String, role: Role = Role.MEMBER): String
    /** Invitations of this workspace still waiting for an answer (admins). */
    fun sentInvites(workspaceId: String): Flow<List<com.jeeb.app.domain.model.WorkspaceInvite>>
    suspend fun cancelInvite(workspaceId: String, inviteeUid: String)
    /** Invitations the signed-in user received. */
    val myInvites: Flow<List<com.jeeb.app.domain.model.WorkspaceInvite>>
    suspend fun acceptInvite(workspaceId: String)
    suspend fun declineInvite(workspaceId: String)
}

/** A delivery company's customers: phone, address and exact location (shared by the company's members). */
interface CustomerRepository {
    fun customers(workspaceId: String): Flow<List<com.jeeb.app.domain.model.Customer>>
    fun customer(workspaceId: String, id: String): Flow<com.jeeb.app.domain.model.Customer?>
    suspend fun create(workspaceId: String, draft: com.jeeb.app.domain.model.CustomerDraft): String
    suspend fun update(workspaceId: String, id: String, draft: com.jeeb.app.domain.model.CustomerDraft)
    suspend fun delete(workspaceId: String, id: String)
}

interface InvitationRepository {
    fun invitations(workspaceId: String): Flow<List<Invitation>>
    suspend fun create(workspaceId: String, role: Role, permissions: Set<Permission>, expiresInHours: Int?, maxUses: Int?): CreatedInvitation
    suspend fun revoke(workspaceId: String, inviteId: String)
    suspend fun preview(token: String): InvitePreview
    suspend fun accept(token: String): String
    /** Token captured from a deep link before the user finished signing in. */
    val pendingToken: Flow<String?>
    suspend fun setPendingToken(token: String?)
}

interface BranchRepository {
    fun branches(workspaceId: String): Flow<List<Branch>>
    suspend fun create(workspaceId: String, name: String, description: String): String
    suspend fun update(workspaceId: String, branchId: String, name: String, description: String)
    suspend fun delete(workspaceId: String, branchId: String)
    suspend fun reorder(workspaceId: String, orderedIds: List<String>)
}

data class ListDraft(
    val title: String,
    val description: String,
    val notes: String,
    val requiredDate: Long?,
    val branchIds: List<String>,
)

data class ItemDraft(
    val name: String,
    val description: String,
    val quantity: Double,
    val unit: String,
    val branchId: String,
    val notes: String,
    val priority: Priority,
)

interface ListRepository {
    fun activeLists(workspaceId: String): Flow<List<ShoppingList>>
    fun list(workspaceId: String, listId: String): Flow<ShoppingList?>
    /** Archived lists are fetched page by page from the server (cursor = last updatedAt). */
    suspend fun loadArchivedPage(workspaceId: String, pageSize: Int, after: Long?): List<ShoppingList>
    suspend fun create(workspaceId: String, draft: ListDraft): String
    suspend fun update(workspaceId: String, listId: String, draft: ListDraft)
    suspend fun setStatus(workspaceId: String, listId: String, status: ListStatus)
    suspend fun setArchived(workspaceId: String, listId: String, archived: Boolean)
    suspend fun delete(workspaceId: String, listId: String)
}

interface ItemRepository {
    fun items(workspaceId: String, listId: String): Flow<List<Item>>
    fun activeItems(workspaceId: String): Flow<List<Item>>
    /** Ensures items of a (possibly archived) list are present locally. */
    suspend fun refreshList(workspaceId: String, listId: String)
    suspend fun add(workspaceId: String, listId: String, draft: ItemDraft): String
    suspend fun update(workspaceId: String, listId: String, itemId: String, draft: ItemDraft)
    suspend fun setStatus(workspaceId: String, listId: String, itemId: String, status: ItemStatus, receivedQuantity: Double? = null)
    suspend fun move(workspaceId: String, listId: String, itemId: String, branchId: String)
    suspend fun delete(workspaceId: String, listId: String, itemId: String)
}

interface ActivityRepository {
    fun recent(workspaceId: String, limit: Int = 10): Flow<List<Activity>>
    suspend fun loadPage(workspaceId: String, pageSize: Int, after: Long?): List<Activity>
}

interface NotificationRepository {
    fun notifications(): Flow<List<AppNotification>>
    fun unreadCount(): Flow<Int>
    suspend fun markRead(id: String)
    suspend fun markAllRead()
    suspend fun delete(id: String)
    suspend fun registerToken(token: String)
    /** Asks the push server for a test notification after [delaySec] seconds; returns what happened (Arabic). */
    suspend fun testPush(delaySec: Int): String
}

interface SyncRepository {
    val state: StateFlow<SyncState>
    fun requestSync()
}

interface PlanRepository {
    /** Plan fields of the workspace (live). */
    fun plan(workspaceId: String): Flow<com.jeeb.app.domain.model.WorkspacePlan>
    /** Prices and launch places (config/billing), defaults when missing. */
    val config: Flow<com.jeeb.app.domain.model.BillingConfig>
    /** True while the signed-in user has never started a free trial. */
    val trialAvailable: Flow<Boolean>
    /** False when the app was built without a billing server. */
    val paymentsAvailable: Boolean
    suspend fun startTrial(workspaceId: String)
    /** This workspace's referral code, created on first use. */
    suspend fun referralCode(workspaceId: String): String
    suspend fun applyCode(workspaceId: String, code: String): com.jeeb.app.domain.model.CodeKind
    /** This user's manual transfer declarations for the workspace (newest first). */
    fun paymentRequests(workspaceId: String): Flow<List<com.jeeb.app.domain.model.PaymentRequest>>
    /** Declares a BaridiMob / CCP transfer; the owner confirms it from the admin panel. */
    suspend fun submitTransfer(
        workspaceId: String,
        tier: com.jeeb.app.domain.model.PlanTier,
        period: com.jeeb.app.domain.model.BillingPeriod,
        reference: String,
    )
    /** Returns the payment page URL (Chargily for DZD cards, Paddle for USD). */
    suspend fun checkout(
        workspaceId: String,
        tier: com.jeeb.app.domain.model.PlanTier,
        period: com.jeeb.app.domain.model.BillingPeriod,
        method: com.jeeb.app.domain.model.PayMethod,
    ): String
}
