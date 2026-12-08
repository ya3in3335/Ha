package com.jeeb.app.data.sync

import android.util.Log
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.FirebaseFirestoreException.Code
import com.google.firebase.firestore.Source
import com.jeeb.app.data.local.JeebDatabase
import com.jeeb.app.data.local.PendingOpEntity
import com.jeeb.app.data.local.SyncFailureEntity
import com.jeeb.app.data.remote.FieldCodec
import com.jeeb.app.data.remote.TimeValue
import com.jeeb.app.data.remote.toBranch
import com.jeeb.app.data.remote.toItem
import com.jeeb.app.data.remote.toList
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import java.util.Date
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.min

/**
 * Pushes outbox operations to Firestore in FIFO order.
 *
 * Conflict handling (no lost data):
 *  • Updates are FIELD-LEVEL merges inside a transaction: only the fields the user actually changed are
 *    written on top of the latest server document, so concurrent edits to different fields both survive.
 *  • The server document's `version` is re-read inside the transaction and bumped by one, so two devices
 *    can never silently overwrite each other's version.
 *  • Derived values (remainingQuantity) are recomputed from the merged server state.
 *  • If the document was deleted by someone else, the edit is dropped and the user is told.
 *
 * An op leaves the outbox ONLY after Firestore acknowledged the write (Task completion of a transaction
 * means the server committed it).
 */
@Singleton
class OutboxProcessor @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val db: JeebDatabase,
) {
    enum class Outcome { DONE, RETRY }

    private class DeletedRemotely : Exception()

    private val mutex = Mutex()
    private val opDao get() = db.pendingOpDao()

    suspend fun processAll(): Outcome = mutex.withLock {
        val uid = auth.currentUser?.uid ?: return Outcome.RETRY
        while (true) {
            val batch = opDao.next(25)
            if (batch.isEmpty()) return Outcome.DONE
            for (op in batch) {
                try {
                    apply(op, uid)
                    opDao.delete(op.id)
                    settle(op)
                } catch (e: DeletedRemotely) {
                    opDao.delete(op.id)
                    fail(op, "تم حذف هذا العنصر من قبل مستخدم آخر، لذلك لم يتم حفظ تعديلك")
                } catch (e: FirebaseFirestoreException) {
                    if (e.code.isTransient()) {
                        opDao.markFailedAttempt(op.id, e.code.name)
                        return Outcome.RETRY
                    }
                    Log.w(TAG, "Permanent failure for ${op.path}: ${e.code}", e)
                    opDao.delete(op.id)
                    fail(op, permanentMessage(e.code))
                } catch (e: Exception) {
                    Log.w(TAG, "Sync error for ${op.path}", e)
                    opDao.markFailedAttempt(op.id, e.message)
                    return Outcome.RETRY
                }
            }
        }
        @Suppress("UNREACHABLE_CODE")
        Outcome.DONE
    }

    private suspend fun apply(op: PendingOpEntity, uid: String) {
        val ref = firestore.document(op.path)
        val fields = FieldCodec.decode(op.fieldsJson).mapValues { toFirestore(it.value) }
        when (op.op) {
            "delete" -> ref.delete().await()
            "create" -> firestore.runTransaction { tx ->
                val snap = tx.get(ref)
                if (!snap.exists()) {
                    tx.set(ref, fields + mapOf(
                        "createdBy" to uid, "createdAt" to FieldValue.serverTimestamp(),
                        "updatedBy" to uid, "updatedAt" to FieldValue.serverTimestamp(), "version" to 1L,
                    ))
                } else {
                    // A previous attempt reached the server but the ack was lost → treat as update.
                    tx.update(ref, merged(op, snap, fields - setOf("createdBy", "createdAt"), uid))
                }
                null
            }.await()
            "update" -> firestore.runTransaction { tx ->
                val snap = tx.get(ref)
                if (!snap.exists()) throw DeletedRemotely()
                tx.update(ref, merged(op, snap, fields, uid))
                null
            }.await()
        }
    }

    /** Field-level merge on top of the current server document. */
    private fun merged(op: PendingOpEntity, snap: DocumentSnapshot, changed: Map<String, Any?>, uid: String): Map<String, Any?> {
        val out = changed.toMutableMap()
        if (op.entityType == "item" && (changed.containsKey("quantity") || changed.containsKey("receivedQuantity"))) {
            val q = (changed["quantity"] as? Number ?: snap.get("quantity") as? Number)?.toDouble() ?: 0.0
            val r = (changed["receivedQuantity"] as? Number ?: snap.get("receivedQuantity") as? Number)?.toDouble() ?: 0.0
            val received = max(0.0, min(r, q))
            out["receivedQuantity"] = received
            out["remainingQuantity"] = q - received
        }
        if (op.entityType == "item" && (changed.containsKey("status") || changed.containsKey("receivedQuantity"))) {
            out["statusUpdatedBy"] = uid
            out["statusUpdatedAt"] = FieldValue.serverTimestamp()
        }
        out["updatedBy"] = uid
        out["updatedAt"] = FieldValue.serverTimestamp()
        out["version"] = (snap.getLong("version") ?: 0L) + 1L
        return out
    }

    /** After a successful push: if no more local edits are queued for the entity, adopt server truth. */
    private suspend fun settle(op: PendingOpEntity) {
        if (op.op == "delete" || opDao.countFor(op.entityId) > 0) return
        refreshFromServer(op)
    }

    private suspend fun fail(op: PendingOpEntity, message: String) {
        opDao.deleteFor(op.entityId) // later edits of a rejected entity would fail the same way
        db.syncFailureDao().insert(SyncFailureEntity(entityType = op.entityType, entityId = op.entityId, message = message, createdAt = System.currentTimeMillis()))
        refreshFromServer(op) // roll the local copy back to what the server really has
    }

    private suspend fun refreshFromServer(op: PendingOpEntity) {
        val snap = runCatching { firestore.document(op.path).get(Source.SERVER).await() }.getOrNull()
        if (snap == null) {
            markSettled(op); return
        }
        if (!snap.exists()) {
            when (op.entityType) {
                "branch" -> db.branchDao().delete(op.entityId)
                "list" -> { db.listDao().delete(op.entityId); db.itemDao().deleteByList(op.entityId) }
                "item" -> db.itemDao().delete(op.entityId)
            }
            return
        }
        when (op.entityType) {
            "branch" -> db.branchDao().upsert(snap.toBranch(op.workspaceId))
            "list" -> db.listDao().upsert(snap.toList(op.workspaceId))
            "item" -> db.itemDao().upsert(snap.toItem())
        }
    }

    private suspend fun markSettled(op: PendingOpEntity) {
        when (op.entityType) {
            "branch" -> db.branchDao().setPending(op.entityId, false)
            "list" -> db.listDao().setPending(op.entityId, false)
            "item" -> db.itemDao().setPending(op.entityId, false)
        }
    }

    private fun toFirestore(v: Any?): Any? = when (v) {
        is TimeValue -> Timestamp(Date(v.millis))
        else -> v
    }

    private fun Code.isTransient() = this in setOf(
        Code.UNAVAILABLE, Code.DEADLINE_EXCEEDED, Code.ABORTED, Code.RESOURCE_EXHAUSTED,
        Code.INTERNAL, Code.UNKNOWN, Code.CANCELLED, Code.UNAUTHENTICATED,
    )

    private fun permanentMessage(code: Code) = when (code) {
        Code.PERMISSION_DENIED -> "رفض الخادم التعديل: ليست لديك الصلاحية الكافية"
        Code.INVALID_ARGUMENT, Code.FAILED_PRECONDITION -> "رفض الخادم التعديل: البيانات غير صالحة"
        Code.NOT_FOUND -> "العنصر لم يعد موجوداً"
        else -> "تعذر حفظ التعديل (${code.name})"
    }

    companion object { private const val TAG = "OutboxProcessor" }
}
