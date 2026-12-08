package com.jeeb.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface MembershipDao {
    @Query("SELECT * FROM memberships WHERE ownerUid = :uid ORDER BY workspaceName")
    fun observe(uid: String): Flow<List<MembershipEntity>>

    @Query("DELETE FROM memberships WHERE ownerUid = :uid")
    suspend fun clear(uid: String)

    @Upsert
    suspend fun upsertAll(items: List<MembershipEntity>)

    @Transaction
    suspend fun replaceAll(uid: String, items: List<MembershipEntity>) {
        clear(uid); upsertAll(items)
    }
}

@Dao
interface MemberDao {
    @Query("SELECT * FROM members WHERE workspaceId = :ws ORDER BY role, username")
    fun observe(ws: String): Flow<List<MemberEntity>>

    @Query("SELECT * FROM members WHERE workspaceId = :ws AND uid = :uid")
    fun observeOne(ws: String, uid: String): Flow<MemberEntity?>

    @Query("SELECT * FROM members WHERE workspaceId = :ws AND uid = :uid")
    suspend fun get(ws: String, uid: String): MemberEntity?

    @Query("DELETE FROM members WHERE workspaceId = :ws")
    suspend fun clear(ws: String)

    @Upsert
    suspend fun upsertAll(items: List<MemberEntity>)

    @Transaction
    suspend fun replaceAll(ws: String, items: List<MemberEntity>) {
        clear(ws); upsertAll(items)
    }
}

@Dao
interface BranchDao {
    @Query("SELECT * FROM branches WHERE workspaceId = :ws ORDER BY sortOrder, name")
    fun observe(ws: String): Flow<List<BranchEntity>>

    @Query("SELECT * FROM branches WHERE workspaceId = :ws ORDER BY sortOrder, name")
    suspend fun getAll(ws: String): List<BranchEntity>

    @Query("SELECT * FROM branches WHERE id = :id")
    suspend fun get(id: String): BranchEntity?

    @Upsert
    suspend fun upsert(item: BranchEntity)

    @Upsert
    suspend fun upsertAll(items: List<BranchEntity>)

    @Query("DELETE FROM branches WHERE id = :id")
    suspend fun delete(id: String)

    @Query("UPDATE branches SET pendingSync = :pending WHERE id = :id")
    suspend fun setPending(id: String, pending: Boolean)
}

@Dao
interface ListDao {
    @Query("SELECT * FROM lists WHERE workspaceId = :ws AND archived = 0 ORDER BY CASE WHEN requiredDate IS NULL THEN 1 ELSE 0 END, requiredDate, updatedAt DESC")
    fun observeActive(ws: String): Flow<List<ListEntity>>

    @Query("SELECT * FROM lists WHERE id = :id")
    fun observe(id: String): Flow<ListEntity?>

    @Query("SELECT * FROM lists WHERE id = :id")
    suspend fun get(id: String): ListEntity?

    @Query("SELECT id FROM lists WHERE workspaceId = :ws AND archived = 0")
    suspend fun activeIds(ws: String): List<String>

    @Upsert
    suspend fun upsert(item: ListEntity)

    @Upsert
    suspend fun upsertAll(items: List<ListEntity>)

    @Query("DELETE FROM lists WHERE id = :id")
    suspend fun delete(id: String)

    @Query("UPDATE lists SET pendingSync = :pending WHERE id = :id")
    suspend fun setPending(id: String, pending: Boolean)
}

@Dao
interface ItemDao {
    @Query("SELECT * FROM items WHERE listId = :listId ORDER BY createdAt")
    fun observeByList(listId: String): Flow<List<ItemEntity>>

    @Query("SELECT * FROM items WHERE workspaceId = :ws AND listArchived = 0")
    fun observeActive(ws: String): Flow<List<ItemEntity>>

    @Query("SELECT * FROM items WHERE id = :id")
    suspend fun get(id: String): ItemEntity?

    @Query("SELECT id FROM items WHERE workspaceId = :ws AND listArchived = 0")
    suspend fun activeIds(ws: String): List<String>

    @Query("SELECT id FROM items WHERE listId = :listId")
    suspend fun idsByList(listId: String): List<String>

    @Upsert
    suspend fun upsert(item: ItemEntity)

    @Upsert
    suspend fun upsertAll(items: List<ItemEntity>)

    @Query("DELETE FROM items WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM items WHERE listId = :listId")
    suspend fun deleteByList(listId: String)

    @Query("UPDATE items SET listArchived = :archived WHERE listId = :listId")
    suspend fun setListArchived(listId: String, archived: Boolean)

    @Query("UPDATE items SET pendingSync = :pending WHERE id = :id")
    suspend fun setPending(id: String, pending: Boolean)
}

@Dao
interface ActivityDao {
    @Query("SELECT * FROM activity WHERE workspaceId = :ws ORDER BY createdAt DESC LIMIT :limit")
    fun observeRecent(ws: String, limit: Int): Flow<List<ActivityEntity>>

    @Upsert
    suspend fun upsertAll(items: List<ActivityEntity>)
}

@Dao
interface NotificationDao {
    @Query("SELECT * FROM notifications WHERE ownerUid = :uid ORDER BY createdAt DESC")
    fun observe(uid: String): Flow<List<NotificationEntity>>

    @Query("SELECT COUNT(*) FROM notifications WHERE ownerUid = :uid AND read = 0")
    fun unread(uid: String): Flow<Int>

    @Query("DELETE FROM notifications WHERE ownerUid = :uid")
    suspend fun clear(uid: String)

    @Upsert
    suspend fun upsertAll(items: List<NotificationEntity>)

    @Transaction
    suspend fun replaceAll(uid: String, items: List<NotificationEntity>) {
        clear(uid); upsertAll(items)
    }

    @Query("UPDATE notifications SET read = 1 WHERE id = :id")
    suspend fun markRead(id: String)

    @Query("DELETE FROM notifications WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface PendingOpDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(op: PendingOpEntity): Long

    @Query("SELECT * FROM pending_ops ORDER BY id LIMIT :limit")
    suspend fun next(limit: Int): List<PendingOpEntity>

    @Query("SELECT COUNT(*) FROM pending_ops")
    fun observeCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM pending_ops WHERE entityId = :entityId")
    suspend fun countFor(entityId: String): Int

    @Query("SELECT DISTINCT entityId FROM pending_ops")
    suspend fun pendingEntityIds(): List<String>

    @Query("DELETE FROM pending_ops WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM pending_ops WHERE entityId = :entityId")
    suspend fun deleteFor(entityId: String)

    @Query("UPDATE pending_ops SET attempts = attempts + 1, lastError = :error WHERE id = :id")
    suspend fun markFailedAttempt(id: Long, error: String?)
}

@Dao
interface SyncFailureDao {
    @Insert
    suspend fun insert(f: SyncFailureEntity)

    @Query("SELECT * FROM sync_failures ORDER BY createdAt DESC LIMIT 1")
    fun observeLatest(): Flow<SyncFailureEntity?>

    @Query("DELETE FROM sync_failures")
    suspend fun clear()
}
