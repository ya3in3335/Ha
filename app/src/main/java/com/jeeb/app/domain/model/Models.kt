package com.jeeb.app.domain.model

data class UserProfile(
    val uid: String,
    val email: String?,
    val displayName: String?,
    val photoUrl: String?,
    val username: String?,
    val notificationPrefs: NotificationPrefs = NotificationPrefs(),
)

data class NotificationPrefs(
    val enabled: Boolean = true,
    val listCreated: Boolean = true,
    val itemAdded: Boolean = true,
    val listUpdated: Boolean = true,
    val listCompleted: Boolean = true,
    val inviteAccepted: Boolean = true,
    val inviteRevoked: Boolean = true,
    val itemStatusChanged: Boolean = true,
) {
    fun toMap(): Map<String, Boolean> = mapOf(
        "enabled" to enabled, "listCreated" to listCreated, "itemAdded" to itemAdded,
        "listUpdated" to listUpdated, "listCompleted" to listCompleted, "inviteAccepted" to inviteAccepted,
        "inviteRevoked" to inviteRevoked, "itemStatusChanged" to itemStatusChanged,
    )

    companion object {
        fun fromMap(m: Map<String, Any?>?): NotificationPrefs {
            fun b(k: String) = (m?.get(k) as? Boolean) ?: true
            return NotificationPrefs(
                b("enabled"), b("listCreated"), b("itemAdded"), b("listUpdated"),
                b("listCompleted"), b("inviteAccepted"), b("inviteRevoked"), b("itemStatusChanged"),
            )
        }
    }
}

/** A workspace the current user belongs to (mirror at users/{uid}/memberships). */
data class Membership(
    val workspaceId: String,
    val workspaceName: String,
    val role: Role,
)

data class Member(
    val uid: String,
    val username: String,
    val displayName: String?,
    val photoUrl: String?,
    val role: Role,
    val permissions: Set<Permission>,
    val joinedAt: Long?,
) {
    fun has(p: Permission): Boolean = role == Role.ADMIN || p in permissions
}

data class Branch(
    val id: String,
    val workspaceId: String,
    val name: String,
    val description: String,
    val order: Int,
    val createdBy: String,
    val pendingSync: Boolean = false,
)

data class ShoppingList(
    val id: String,
    val workspaceId: String,
    val title: String,
    val description: String,
    val notes: String,
    val createdBy: String,
    val createdAt: Long,
    val requiredDate: Long?,
    val status: ListStatus,
    val archived: Boolean,
    val branchIds: List<String>,
    val updatedAt: Long,
    val pendingSync: Boolean = false,
)

data class Item(
    val id: String,
    val workspaceId: String,
    val listId: String,
    val name: String,
    val description: String,
    val quantity: Double,
    val unit: String,
    val branchId: String,
    val notes: String,
    val priority: Priority,
    val status: ItemStatus,
    val receivedQuantity: Double,
    val createdBy: String,
    val createdAt: Long,
    val updatedBy: String?,
    val updatedAt: Long,
    val statusUpdatedBy: String?,
    val statusUpdatedAt: Long?,
    val pendingSync: Boolean = false,
) {
    val remainingQuantity: Double get() = Quantities.remaining(quantity, receivedQuantity)
}

data class Invitation(
    val id: String,
    val role: Role,
    val permissions: Set<Permission>,
    val createdByUsername: String?,
    val createdAt: Long?,
    val expiresAt: Long?,
    val maxUses: Int?,
    val usedCount: Int,
    val status: String,
    val tokenHint: String?,
) {
    fun isUsable(now: Long = System.currentTimeMillis()): Boolean =
        status == "active" && (expiresAt == null || expiresAt > now) && (maxUses == null || usedCount < maxUses)
}

data class CreatedInvitation(val inviteId: String, val token: String, val link: String, val expiresAt: Long?, val maxUses: Int?)

data class InvitePreview(
    val workspaceId: String,
    val workspaceName: String,
    val invitedBy: String?,
    val role: Role,
    val permissions: Set<Permission>,
    val valid: Boolean,
    val problem: String?,
    val alreadyMember: Boolean,
)

data class Activity(
    val id: String,
    val actorUid: String?,
    val actorUsername: String?,
    val action: String,
    val entityType: String,
    val entityId: String,
    val entityName: String?,
    val listId: String?,
    val previousData: Map<String, Any?>?,
    val newData: Map<String, Any?>?,
    val createdAt: Long,
)

data class AppNotification(
    val id: String,
    val type: String,
    val title: String,
    val body: String,
    val workspaceId: String?,
    val listId: String?,
    val read: Boolean,
    val createdAt: Long,
)

data class SyncState(
    val online: Boolean,
    val pendingChanges: Int,
    val lastError: String?,
    val syncing: Boolean,
)

data class DashboardStats(
    val activeLists: Int,
    val totalItems: Int,
    val receivedItems: Int,
    val pendingItems: Int,
)

/** A delivery company's customer (workspaces/{ws}/customers/{id}). [lat]/[lng] are null until placed on the map. */
data class Customer(
    val id: String,
    val workspaceId: String,
    val name: String,
    val phone: String,
    val address: String,
    val notes: String,
    val lat: Double?,
    val lng: Double?,
    val createdBy: String,
    val createdByUsername: String?,
    val createdAt: Long?,
    val updatedAt: Long?,
) {
    val hasLocation: Boolean get() = lat != null && lng != null
}

data class CustomerDraft(
    val name: String,
    val phone: String,
    val address: String,
    val notes: String,
    val lat: Double?,
    val lng: Double?,
) {
    companion object {
        const val MAX_NAME = 80
        const val MAX_PHONE = 20
        const val MAX_ADDRESS = 200
        const val MAX_NOTES = 500

        /** Arabic error, or null when the draft can be saved (mirrors the security rules). */
        fun problem(d: CustomerDraft): String? = when {
            d.name.isBlank() -> "اكتب اسم الزبون"
            d.name.trim().length > MAX_NAME -> "الاسم طويل بزاف"
            d.phone.trim().length > MAX_PHONE -> "رقم الهاتف طويل بزاف"
            d.phone.isNotBlank() && !Regex("^[+0-9 ()-]{6,20}$").matches(d.phone.trim()) -> "رقم الهاتف غير صحيح"
            d.address.trim().length > MAX_ADDRESS -> "العنوان طويل بزاف"
            d.notes.trim().length > MAX_NOTES -> "الملاحظات طويلة بزاف"
            (d.lat == null) != (d.lng == null) -> "الموقع ناقص"
            d.lat != null && (d.lat !in -90.0..90.0 || d.lng!! !in -180.0..180.0) -> "الموقع غير صحيح"
            else -> null
        }
    }
}

/**
 * An invitation sent to a user by their username (users/{uid}/workspaceInvites/{ws}).
 * The invitee accepts (becomes a member) or declines (the invitation is deleted).
 */
data class WorkspaceInvite(
    val workspaceId: String,
    val workspaceName: String,
    val kind: WorkspaceKind,
    val role: Role,
    val invitedByUsername: String?,
    val createdAt: Long?,
    /** Who was invited (for the admin's list of pending invitations). */
    val inviteeUid: String = "",
    val inviteeUsername: String? = null,
)
