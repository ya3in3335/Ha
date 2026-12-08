package com.jeeb.app.data.repository

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.jeeb.app.data.local.BranchEntity
import com.jeeb.app.data.local.JeebDatabase
import com.jeeb.app.data.local.toDomain
import com.jeeb.app.data.remote.FirestorePaths
import com.jeeb.app.data.sync.LocalMutations
import com.jeeb.app.data.sync.LocalMutations.Op
import com.jeeb.app.domain.model.Branch
import com.jeeb.app.domain.repository.BranchRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BranchRepositoryImpl @Inject constructor(
    private val db: JeebDatabase,
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val mutations: LocalMutations,
) : BranchRepository {
    private val dao get() = db.branchDao()

    override fun branches(workspaceId: String): Flow<List<Branch>> =
        dao.observe(workspaceId).map { l -> l.map { it.toDomain() } }

    override suspend fun create(workspaceId: String, name: String, description: String): String {
        val id = firestore.collection(FirestorePaths.branches(workspaceId)).document().id
        val order = (dao.getAll(workspaceId).maxOfOrNull { it.sortOrder } ?: -1) + 1
        val clean = name.trim().take(60)
        val desc = description.trim().take(300)
        mutations.record(
            workspaceId, "branch", id, FirestorePaths.branch(workspaceId, id), Op.CREATE,
            mapOf("name" to clean, "description" to desc, "order" to order.toLong(), "workspaceId" to workspaceId),
        ) {
            dao.upsert(BranchEntity(id, workspaceId, clean, desc, order, auth.currentUser?.uid.orEmpty(), 1, pendingSync = true))
        }
        return id
    }

    override suspend fun update(workspaceId: String, branchId: String, name: String, description: String) {
        val current = dao.get(branchId) ?: return
        val clean = name.trim().take(60)
        val desc = description.trim().take(300)
        mutations.record(
            workspaceId, "branch", branchId, FirestorePaths.branch(workspaceId, branchId), Op.UPDATE,
            mapOf("name" to clean, "description" to desc),
        ) { dao.upsert(current.copy(name = clean, description = desc, pendingSync = true)) }
    }

    override suspend fun delete(workspaceId: String, branchId: String) {
        mutations.record(workspaceId, "branch", branchId, FirestorePaths.branch(workspaceId, branchId), Op.DELETE) {
            dao.delete(branchId)
        }
    }

    override suspend fun reorder(workspaceId: String, orderedIds: List<String>) {
        val current = dao.getAll(workspaceId).associateBy { it.id }
        orderedIds.forEachIndexed { index, id ->
            val b = current[id] ?: return@forEachIndexed
            if (b.sortOrder == index) return@forEachIndexed
            mutations.record(
                workspaceId, "branch", id, FirestorePaths.branch(workspaceId, id), Op.UPDATE,
                mapOf("order" to index.toLong()),
            ) { dao.upsert(b.copy(sortOrder = index, pendingSync = true)) }
        }
    }
}
