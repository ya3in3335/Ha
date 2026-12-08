package com.jeeb.app.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "memberships", primaryKeys = ["ownerUid", "workspaceId"])
data class MembershipEntity(
    val ownerUid: String,
    val workspaceId: String,
    val workspaceName: String,
    val role: String,
)

@Entity(tableName = "members", primaryKeys = ["workspaceId", "uid"])
data class MemberEntity(
    val workspaceId: String,
    val uid: String,
    val username: String,
    val displayName: String?,
    val photoUrl: String?,
    val role: String,
    /** comma separated permission keys that are granted */
    val permissions: String,
    val joinedAt: Long?,
)

@Entity(tableName = "branches", indices = [Index("workspaceId")])
data class BranchEntity(
    @PrimaryKey val id: String,
    val workspaceId: String,
    val name: String,
    val description: String,
    val sortOrder: Int,
    val createdBy: String,
    val version: Long,
    val pendingSync: Boolean,
)

@Entity(tableName = "lists", indices = [Index("workspaceId"), Index(value = ["workspaceId", "archived"])])
data class ListEntity(
    @PrimaryKey val id: String,
    val workspaceId: String,
    val title: String,
    val description: String,
    val notes: String,
    val createdBy: String,
    val createdAt: Long,
    val requiredDate: Long?,
    val status: String,
    val archived: Boolean,
    val branchIds: List<String>,
    val updatedAt: Long,
    val version: Long,
    val pendingSync: Boolean,
)

@Entity(tableName = "items", indices = [Index("listId"), Index(value = ["workspaceId", "listArchived"])])
data class ItemEntity(
    @PrimaryKey val id: String,
    val workspaceId: String,
    val listId: String,
    val name: String,
    val description: String,
    val quantity: Double,
    val unit: String,
    val branchId: String,
    val notes: String,
    val priority: String,
    val status: String,
    val receivedQuantity: Double,
    val createdBy: String,
    val createdAt: Long,
    val updatedBy: String?,
    val updatedAt: Long,
    val statusUpdatedBy: String?,
    val statusUpdatedAt: Long?,
    val listArchived: Boolean,
    val version: Long,
    val pendingSync: Boolean,
)

@Entity(tableName = "activity", indices = [Index(value = ["workspaceId", "createdAt"])])
data class ActivityEntity(
    @PrimaryKey val id: String,
    val workspaceId: String,
    val actorUid: String?,
    val actorUsername: String?,
    val action: String,
    val entityType: String,
    val entityId: String,
    val entityName: String?,
    val listId: String?,
    val previousJson: String?,
    val newJson: String?,
    val createdAt: Long,
)

@Entity(tableName = "notifications", indices = [Index(value = ["ownerUid", "createdAt"])])
data class NotificationEntity(
    @PrimaryKey val id: String,
    val ownerUid: String,
    val type: String,
    val title: String,
    val body: String,
    val workspaceId: String?,
    val listId: String?,
    val read: Boolean,
    val createdAt: Long,
)

/**
 * Outbox: every local mutation is recorded here and pushed by [com.jeeb.app.data.sync.SyncWorker].
 * An op is removed ONLY after the server has acknowledged the write.
 */
@Entity(tableName = "pending_ops", indices = [Index("entityId")])
data class PendingOpEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val workspaceId: String,
    val entityType: String, // branch | list | item
    val entityId: String,
    val path: String,
    val op: String, // create | update | delete
    /** JSON object of the changed business fields (see FieldCodec). */
    val fieldsJson: String,
    val createdAt: Long,
    val attempts: Int = 0,
    val lastError: String? = null,
)

@Entity(tableName = "sync_failures")
data class SyncFailureEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val entityType: String,
    val entityId: String,
    val message: String,
    val createdAt: Long,
)
