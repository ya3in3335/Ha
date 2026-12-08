package com.jeeb.app.data.repository

import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.jeeb.app.data.local.JeebDatabase
import com.jeeb.app.data.local.ListEntity
import com.jeeb.app.data.local.toDomain
import com.jeeb.app.data.remote.FirestorePaths
import com.jeeb.app.data.remote.RemoteError
import com.jeeb.app.data.remote.TimeValue
import com.jeeb.app.data.remote.toList
import com.jeeb.app.data.sync.LocalMutations
import com.jeeb.app.data.sync.LocalMutations.Op
import com.jeeb.app.domain.model.ListStatus
import com.jeeb.app.domain.model.ShoppingList
import com.jeeb.app.domain.repository.ListDraft
import com.jeeb.app.domain.repository.ListRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.Date
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ListRepositoryImpl @Inject constructor(
    private val db: JeebDatabase,
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val mutations: LocalMutations,
) : ListRepository {
    private val dao get() = db.listDao()

    override fun activeLists(workspaceId: String): Flow<List<ShoppingList>> =
        dao.observeActive(workspaceId).map { l -> l.map { it.toDomain() } }

    override fun list(workspaceId: String, listId: String): Flow<ShoppingList?> =
        dao.observe(listId).map { it?.toDomain() }

    override suspend fun loadArchivedPage(workspaceId: String, pageSize: Int, after: Long?): List<ShoppingList> {
        var q = firestore.collection(FirestorePaths.lists(workspaceId))
            .whereEqualTo("archived", true)
            .orderBy("updatedAt", Query.Direction.DESCENDING)
            .limit(pageSize.toLong())
        if (after != null) q = q.startAfter(Timestamp(Date(after)))
        val snap = try { q.get().await() } catch (e: Exception) {
            throw RemoteError("تعذر تحميل الأرشيف. يتطلب ذلك اتصالاً بالإنترنت", "UNAVAILABLE", e)
        }
        val entities = snap.documents.map { it.toList(workspaceId) }
        dao.upsertAll(entities) // keep for offline viewing
        return entities.map { it.toDomain() }
    }

    private fun fieldsOf(d: ListDraft) = mapOf(
        "title" to d.title.trim().take(100),
        "description" to d.description.trim().take(500),
        "notes" to d.notes.trim().take(1000),
        "requiredDate" to d.requiredDate?.let { TimeValue(it) },
        "branchIds" to d.branchIds.distinct().take(200),
    )

    override suspend fun create(workspaceId: String, draft: ListDraft): String {
        val id = firestore.collection(FirestorePaths.lists(workspaceId)).document().id
        val now = System.currentTimeMillis()
        val fields = fieldsOf(draft) + mapOf("status" to ListStatus.OPEN.wire, "archived" to false, "workspaceId" to workspaceId)
        mutations.record(workspaceId, "list", id, FirestorePaths.list(workspaceId, id), Op.CREATE, fields) {
            dao.upsert(
                ListEntity(
                    id = id, workspaceId = workspaceId, title = fields["title"] as String,
                    description = fields["description"] as String, notes = fields["notes"] as String,
                    createdBy = auth.currentUser?.uid.orEmpty(), createdAt = now, requiredDate = draft.requiredDate,
                    status = ListStatus.OPEN.wire, archived = false, branchIds = draft.branchIds.distinct(),
                    updatedAt = now, version = 1, pendingSync = true,
                ),
            )
        }
        return id
    }

    override suspend fun update(workspaceId: String, listId: String, draft: ListDraft) {
        val cur = dao.get(listId) ?: return
        val f = fieldsOf(draft)
        mutations.record(workspaceId, "list", listId, FirestorePaths.list(workspaceId, listId), Op.UPDATE, f) {
            dao.upsert(
                cur.copy(
                    title = f["title"] as String, description = f["description"] as String, notes = f["notes"] as String,
                    requiredDate = draft.requiredDate, branchIds = draft.branchIds.distinct(),
                    updatedAt = System.currentTimeMillis(), pendingSync = true,
                ),
            )
        }
    }

    override suspend fun setStatus(workspaceId: String, listId: String, status: ListStatus) {
        val cur = dao.get(listId) ?: return
        mutations.record(workspaceId, "list", listId, FirestorePaths.list(workspaceId, listId), Op.UPDATE, mapOf("status" to status.wire)) {
            dao.upsert(cur.copy(status = status.wire, updatedAt = System.currentTimeMillis(), pendingSync = true))
        }
    }

    override suspend fun setArchived(workspaceId: String, listId: String, archived: Boolean) {
        val cur = dao.get(listId) ?: return
        mutations.record(workspaceId, "list", listId, FirestorePaths.list(workspaceId, listId), Op.UPDATE, mapOf("archived" to archived)) {
            dao.upsert(cur.copy(archived = archived, updatedAt = System.currentTimeMillis(), pendingSync = true))
            db.itemDao().setListArchived(listId, archived)
        }
    }

    override suspend fun delete(workspaceId: String, listId: String) {
        mutations.record(workspaceId, "list", listId, FirestorePaths.list(workspaceId, listId), Op.DELETE) {
            dao.delete(listId)
            db.itemDao().deleteByList(listId)
        }
    }
}
