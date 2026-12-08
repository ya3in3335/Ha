package com.jeeb.app.data.sync

import androidx.room.withTransaction
import com.jeeb.app.data.local.JeebDatabase
import com.jeeb.app.data.local.PendingOpEntity
import com.jeeb.app.data.remote.FieldCodec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Single entry point for user edits: applies the change to Room immediately (UI updates instantly,
 * even offline) and records it in the outbox in the SAME database transaction, then schedules sync.
 */
@Singleton
class LocalMutations @Inject constructor(
    private val db: JeebDatabase,
    private val scheduler: SyncScheduler,
) {
    enum class Op(val wire: String) { CREATE("create"), UPDATE("update"), DELETE("delete") }

    suspend fun record(
        workspaceId: String,
        entityType: String,
        entityId: String,
        path: String,
        op: Op,
        fields: Map<String, Any?> = emptyMap(),
        applyLocally: suspend () -> Unit,
    ) {
        db.withTransaction {
            applyLocally()
            db.pendingOpDao().insert(
                PendingOpEntity(
                    workspaceId = workspaceId, entityType = entityType, entityId = entityId, path = path,
                    op = op.wire, fieldsJson = FieldCodec.encode(fields), createdAt = System.currentTimeMillis(),
                ),
            )
        }
        scheduler.schedule()
    }
}
