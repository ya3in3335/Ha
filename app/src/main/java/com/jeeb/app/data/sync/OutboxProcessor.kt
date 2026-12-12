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
import com.jeeb.app.data.remote.ServerlessBackend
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
    private val backend: ServerlessBackend,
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
                    val change = apply(op, uid)
                    opDao.delete(op.id)
                    settle(op)
                    afterWrite(op, change)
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

    /** What a pushed op changed, for the activity log and notifications (done client-side, no Cloud Functions). */
    private data class Change(val before: Map<String, Any?>?, val after: Map<String, Any?>?)

    private suspend fun apply(op: PendingOpEntity, uid: String): Change {
        val ref = firestore.document(op.path)
        val fields = FieldCodec.decode(op.fieldsJson).mapValues { toFirestore(it.value) }
        return when (op.op) {
            "delete" -> {
                val before = runCatching { ref.get().await().data }.getOrNull()
                if (op.entityType == "list") deleteItemsOf(ref.path)
                ref.delete().await()
                Change(before, null)
            }
            "create" -> firestore.runTransaction { tx ->
                val snap = tx.get(ref)
                if (!snap.exists()) {
                    tx.set(ref, fields + mapOf(
                        "createdBy" to uid, "createdAt" to FieldValue.serverTimestamp(),
                        "updatedBy" to uid, "updatedAt" to FieldValue.serverTimestamp(), "version" to 1L,
                    ))
                    Change(null, fields)
                } else {
                    // A previous attempt reached the server but the ack was lost → treat as update.
                    tx.update(ref, merged(op, snap, fields - setOf("createdBy", "createdAt"), uid))
                    Change(snap.data, null) // already logged by the first attempt
                }
            }.await()
            else -> firestore.runTransaction { tx ->
                val snap = tx.get(ref)
                if (!snap.exists()) throw DeletedRemotely()
                val m = merged(op, snap, fields, uid)
                tx.update(ref, m)
                Change(snap.data, (snap.data.orEmpty()) + m)
            }.await()
        }
    }

    /** A list is deleted together with its items (formerly a server trigger). */
    private suspend fun deleteItemsOf(listPath: String) {
        val items = firestore.collection("$listPath/items").get(Source.SERVER).await().documents
        items.chunked(200).forEach { chunk ->
            firestore.batch().apply { chunk.forEach { delete(it.reference) } }.commit().await()
        }
    }

    /** Archive flag mirrored onto items so the active-items query stays small (formerly a server trigger). */
    private suspend fun propagateArchive(listPath: String, archived: Boolean) {
        val items = firestore.collection("$listPath/items").get(Source.SERVER).await().documents
            .filter { it.getBoolean("listArchived") != archived }
        items.chunked(200).forEach { chunk ->
            firestore.batch().apply { chunk.forEach { update(it.reference, "listArchived", archived) } }.commit().await()
        }
    }

    private suspend fun afterWrite(op: PendingOpEntity, change: Change) {
        if (op.op == "create" && change.after == null) return
        runCatching {
            val diff = diff(change.before, change.after)
            if (change.before != null && change.after != null && diff.first.isEmpty() && diff.second.isEmpty()) return@runCatching
            if (op.entityType == "list" && "archived" in diff.second.keys) {
                propagateArchive(op.path, change.after?.get("archived") == true)
            }
            record(op, change, diff.first, diff.second)
        }.onFailure { Log.w(TAG, "activity/notify failed for ${op.path}", it) }
    }

    private suspend fun record(op: PendingOpEntity, change: Change, prev: Map<String, Any?>, next: Map<String, Any?>) {
        val ws = op.workspaceId
        val created = change.before == null
        val deleted = change.after == null
        val data = change.after ?: change.before.orEmpty()
        when (op.entityType) {
            "branch" -> {
                val action = if (created) "branch_created" else if (deleted) "branch_deleted" else "branch_updated"
                backend.logActivity(ws, action, "branch", op.entityId, data["name"] as? String,
                    previous = prev.takeUnless { created }, next = next.takeUnless { deleted })
            }
            "list" -> {
                val title = data["title"] as? String ?: ""
                val action = when {
                    deleted -> "list_deleted"
                    created -> "list_created"
                    "archived" in next -> if (next["archived"] == true) "list_archived" else "list_unarchived"
                    "status" in next && next["status"] == "completed" -> "list_completed"
                    else -> "list_updated"
                }
                // Notify first: the push to the other members leaves before the activity log is written.
                when (action) {
                    "list_created" -> backend.notify(ws, "listCreated", "قائمة جديدة", "تم إنشاء قائمة «$title»", op.entityId)
                    "list_completed" -> backend.notify(ws, "listCompleted", "تم إتمام الطلب", "اكتملت قائمة «$title»", op.entityId)
                    "list_updated" -> backend.notify(ws, "listUpdated", "تعديل قائمة", "تم تعديل قائمة «$title»", op.entityId)
                }
                backend.logActivity(ws, action, "list", op.entityId, title, listId = op.entityId.takeUnless { deleted },
                    previous = prev.takeUnless { created || deleted }, next = next.takeUnless { created || deleted })
            }
            "item" -> {
                val listId = op.path.substringAfter("/lists/").substringBefore('/')
                val name = data["name"] as? String ?: ""
                val action = when {
                    created -> "item_added"
                    deleted -> "item_deleted"
                    "status" in next || "receivedQuantity" in next -> "item_status_changed"
                    "quantity" in next -> "item_quantity_changed"
                    else -> "item_updated"
                }
                val listTitle = db.listDao().get(listId)?.title.orEmpty()
                if (action == "item_added") {
                    backend.notify(ws, "itemAdded", "سلعة جديدة", "أضيفت «$name» إلى «$listTitle»", listId)
                } else if (action == "item_status_changed") {
                    val status = ITEM_STATUS_AR[data["status"] as? String] ?: (data["status"] as? String).orEmpty()
                    backend.notify(ws, "itemStatusChanged", "«$name»: $status", "في قائمة «$listTitle»", listId)
                }
                backend.logActivity(ws, action, "item", op.entityId, name, listId = listId,
                    previous = prev.takeUnless { created }, next = next.takeUnless { deleted })
            }
        }
    }

    /** Business fields that differ between two versions of a document (bookkeeping fields ignored). */
    private fun diff(before: Map<String, Any?>?, after: Map<String, Any?>?): Pair<Map<String, Any?>, Map<String, Any?>> {
        val prev = mutableMapOf<String, Any?>()
        val next = mutableMapOf<String, Any?>()
        val keys = (before.orEmpty().keys + after.orEmpty().keys) - BOOKKEEPING
        for (k in keys) {
            val a = before?.get(k).normalized()
            val b = after?.get(k).normalized()
            if (a != b) { prev[k] = a; next[k] = b }
        }
        return prev to next
    }

    private fun Any?.normalized(): Any? = when (this) {
        is Timestamp -> toDate().time
        is FieldValue -> null
        is Int -> toLong()
        is Float -> toDouble()
        is Number -> if (toDouble() == toLong().toDouble()) toLong() else toDouble()
        else -> this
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

    companion object {
        private const val TAG = "OutboxProcessor"
        private val BOOKKEEPING = setOf("updatedAt", "updatedBy", "version", "createdAt", "createdBy",
            "statusUpdatedAt", "statusUpdatedBy", "workspaceId", "listId", "listArchived", "remainingQuantity")
        private val ITEM_STATUS_AR = mapOf(
            "not_ordered" to "لم يتم طلبها", "ordered" to "تم إرسال الطلب", "preparing" to "قيد التجهيز",
            "partial" to "تم إحضار جزء", "received" to "تم الإحضار", "unavailable" to "غير متوفرة", "cancelled" to "ملغاة",
        )
    }
}
