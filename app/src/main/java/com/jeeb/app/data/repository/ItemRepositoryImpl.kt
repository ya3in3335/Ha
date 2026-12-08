package com.jeeb.app.data.repository

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.jeeb.app.data.local.ItemEntity
import com.jeeb.app.data.local.JeebDatabase
import com.jeeb.app.data.local.toDomain
import com.jeeb.app.data.remote.FirestorePaths
import com.jeeb.app.data.remote.toItem
import com.jeeb.app.data.sync.LocalMutations
import com.jeeb.app.data.sync.LocalMutations.Op
import com.jeeb.app.domain.model.Item
import com.jeeb.app.domain.model.ItemStatus
import com.jeeb.app.domain.model.Quantities
import com.jeeb.app.domain.repository.ItemDraft
import com.jeeb.app.domain.repository.ItemRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.min

@Singleton
class ItemRepositoryImpl @Inject constructor(
    private val db: JeebDatabase,
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val mutations: LocalMutations,
) : ItemRepository {
    private val dao get() = db.itemDao()
    private val uid get() = auth.currentUser?.uid.orEmpty()

    override fun items(workspaceId: String, listId: String): Flow<List<Item>> =
        dao.observeByList(listId).map { l -> l.map { it.toDomain() } }

    override fun activeItems(workspaceId: String): Flow<List<Item>> =
        dao.observeActive(workspaceId).map { l -> l.map { it.toDomain() } }

    override suspend fun refreshList(workspaceId: String, listId: String) {
        val snap = runCatching { firestore.collection(FirestorePaths.items(workspaceId, listId)).get().await() }.getOrNull() ?: return
        val pending = db.pendingOpDao().pendingEntityIds().toSet()
        val remote = snap.documents.filter { it.id !in pending }.map { it.toItem() }
        dao.upsertAll(remote)
        val remoteIds = snap.documents.map { it.id }.toSet()
        dao.idsByList(listId).filter { it !in remoteIds && it !in pending }.forEach { dao.delete(it) }
    }

    private fun sanitize(d: ItemDraft) = d.copy(
        name = d.name.trim().take(120),
        description = d.description.trim().take(500),
        unit = d.unit.trim().take(30),
        notes = d.notes.trim().take(500),
        quantity = d.quantity.coerceIn(0.001, 1_000_000.0),
    )

    override suspend fun add(workspaceId: String, listId: String, draft: ItemDraft): String {
        val d = sanitize(draft)
        val id = firestore.collection(FirestorePaths.items(workspaceId, listId)).document().id
        val now = System.currentTimeMillis()
        val fields = mapOf(
            "name" to d.name, "description" to d.description, "quantity" to d.quantity, "unit" to d.unit,
            "branchId" to d.branchId, "notes" to d.notes, "priority" to d.priority.wire,
            "status" to ItemStatus.NOT_ORDERED.wire, "receivedQuantity" to 0.0, "remainingQuantity" to d.quantity,
            "workspaceId" to workspaceId, "listId" to listId, "listArchived" to false,
        )
        mutations.record(workspaceId, "item", id, FirestorePaths.item(workspaceId, listId, id), Op.CREATE, fields) {
            dao.upsert(
                ItemEntity(
                    id = id, workspaceId = workspaceId, listId = listId, name = d.name, description = d.description,
                    quantity = d.quantity, unit = d.unit, branchId = d.branchId, notes = d.notes,
                    priority = d.priority.wire, status = ItemStatus.NOT_ORDERED.wire, receivedQuantity = 0.0,
                    createdBy = uid, createdAt = now, updatedBy = uid, updatedAt = now, statusUpdatedBy = null,
                    statusUpdatedAt = null, listArchived = false, version = 1, pendingSync = true,
                ),
            )
        }
        return id
    }

    override suspend fun update(workspaceId: String, listId: String, itemId: String, draft: ItemDraft) {
        val cur = dao.get(itemId) ?: return
        val d = sanitize(draft)
        val received = min(cur.receivedQuantity, d.quantity)
        val fields = buildMap<String, Any?> {
            if (d.name != cur.name) put("name", d.name)
            if (d.description != cur.description) put("description", d.description)
            if (d.quantity != cur.quantity) { put("quantity", d.quantity); put("receivedQuantity", received); put("remainingQuantity", Quantities.remaining(d.quantity, received)) }
            if (d.unit != cur.unit) put("unit", d.unit)
            if (d.branchId != cur.branchId) put("branchId", d.branchId)
            if (d.notes != cur.notes) put("notes", d.notes)
            if (d.priority.wire != cur.priority) put("priority", d.priority.wire)
        }
        if (fields.isEmpty()) return
        mutations.record(workspaceId, "item", itemId, FirestorePaths.item(workspaceId, listId, itemId), Op.UPDATE, fields) {
            dao.upsert(
                cur.copy(
                    name = d.name, description = d.description, quantity = d.quantity, unit = d.unit, branchId = d.branchId,
                    notes = d.notes, priority = d.priority.wire, receivedQuantity = received,
                    updatedBy = uid, updatedAt = System.currentTimeMillis(), pendingSync = true,
                ),
            )
        }
    }

    override suspend fun setStatus(workspaceId: String, listId: String, itemId: String, status: ItemStatus, receivedQuantity: Double?) {
        val cur = dao.get(itemId) ?: return
        val received = when {
            receivedQuantity != null -> max(0.0, min(receivedQuantity, cur.quantity))
            status == ItemStatus.RECEIVED -> cur.quantity
            else -> cur.receivedQuantity
        }
        val finalStatus = if (receivedQuantity != null) Quantities.statusForReceived(cur.quantity, received, status) else status
        val fields = mapOf(
            "status" to finalStatus.wire,
            "receivedQuantity" to received,
            "remainingQuantity" to Quantities.remaining(cur.quantity, received),
        )
        val now = System.currentTimeMillis()
        mutations.record(workspaceId, "item", itemId, FirestorePaths.item(workspaceId, listId, itemId), Op.UPDATE, fields) {
            dao.upsert(
                cur.copy(
                    status = finalStatus.wire, receivedQuantity = received, statusUpdatedBy = uid, statusUpdatedAt = now,
                    updatedBy = uid, updatedAt = now, pendingSync = true,
                ),
            )
        }
    }

    override suspend fun move(workspaceId: String, listId: String, itemId: String, branchId: String) {
        val cur = dao.get(itemId) ?: return
        if (cur.branchId == branchId) return
        mutations.record(workspaceId, "item", itemId, FirestorePaths.item(workspaceId, listId, itemId), Op.UPDATE, mapOf("branchId" to branchId)) {
            dao.upsert(cur.copy(branchId = branchId, updatedAt = System.currentTimeMillis(), pendingSync = true))
        }
    }

    override suspend fun delete(workspaceId: String, listId: String, itemId: String) {
        mutations.record(workspaceId, "item", itemId, FirestorePaths.item(workspaceId, listId, itemId), Op.DELETE) {
            dao.delete(itemId)
        }
    }
}
