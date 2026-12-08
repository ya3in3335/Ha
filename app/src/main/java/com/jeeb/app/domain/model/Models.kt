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
