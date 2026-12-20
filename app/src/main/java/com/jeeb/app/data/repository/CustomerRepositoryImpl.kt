package com.jeeb.app.data.repository

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.jeeb.app.data.remote.FirestorePaths
import com.jeeb.app.data.remote.RemoteError
import com.jeeb.app.data.remote.ServerlessBackend
import com.jeeb.app.domain.model.Customer
import com.jeeb.app.domain.model.CustomerDraft
import com.jeeb.app.domain.model.WorkspaceInvite
import com.jeeb.app.domain.model.WorkspaceKind
import com.jeeb.app.domain.model.Role
import com.jeeb.app.domain.repository.CustomerRepository
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

/**
 * A delivery company's customers, read straight from Firestore with snapshot listeners: the SDK's
 * offline cache keeps them on the phone, and writes made offline are sent once back online.
 */
@Singleton
class CustomerRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val backend: ServerlessBackend,
    private val auth: com.google.firebase.auth.FirebaseAuth,
) : CustomerRepository {

    override fun customers(workspaceId: String): Flow<List<Customer>> =
        firestore.collection(FirestorePaths.customers(workspaceId)).orderBy("name").liveList { it.toCustomer(workspaceId) }

    override fun customer(workspaceId: String, id: String): Flow<Customer?> =
        customers(workspaceId).map { l -> l.firstOrNull { it.id == id } }

    override suspend fun create(workspaceId: String, draft: CustomerDraft): String {
        CustomerDraft.problem(draft)?.let { throw RemoteError(it, "INVALID_ARGUMENT") }
        val uid = auth.currentUser?.uid ?: throw RemoteError("يجب تسجيل الدخول أولاً", "UNAUTHENTICATED")
        val username = backend.myUsername()
        val ref = firestore.collection(FirestorePaths.customers(workspaceId)).document()
        ref.set(draft.fields(uid) + mapOf(
            "createdBy" to uid, "createdByUsername" to username, "createdAt" to FieldValue.serverTimestamp(),
        )).awaitOrQueue()
        backend.notify(workspaceId, "customerAdded", "زبون جديد", "@$username أضاف «${draft.name.trim()}»")
        return ref.id
    }

    override suspend fun update(workspaceId: String, id: String, draft: CustomerDraft) {
        CustomerDraft.problem(draft)?.let { throw RemoteError(it, "INVALID_ARGUMENT") }
        val uid = auth.currentUser?.uid ?: throw RemoteError("يجب تسجيل الدخول أولاً", "UNAUTHENTICATED")
        firestore.document("${FirestorePaths.customers(workspaceId)}/$id").update(draft.fields(uid)).awaitOrQueue()
    }

    override suspend fun delete(workspaceId: String, id: String) {
        firestore.document("${FirestorePaths.customers(workspaceId)}/$id").delete().awaitOrQueue()
    }

    private fun CustomerDraft.fields(uid: String): Map<String, Any?> = mapOf(
        "name" to name.trim(), "phone" to phone.trim(), "address" to address.trim(), "notes" to notes.trim(),
        "lat" to lat, "lng" to lng, "updatedBy" to uid, "updatedAt" to FieldValue.serverTimestamp(),
    )
}

/**
 * Writes resolve when the server confirms them. Offline, Firestore keeps the write in its local
 * queue (shown at once through the listeners), so we stop waiting after a short while.
 */
internal suspend fun com.google.android.gms.tasks.Task<Void>.awaitOrQueue() {
    try {
        kotlinx.coroutines.withTimeoutOrNull(4_000) { this@awaitOrQueue.await() }
    } catch (e: FirebaseFirestoreException) {
        throw RemoteError(
            if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) "غير مسموح. تأكد أن حساب الشركة مفعّل وأنك عضو فيها"
            else ServerlessBackend.messageFor(e.code), e.code.name, e,
        )
    }
}

internal fun <T> Query.liveList(map: (DocumentSnapshot) -> T?): Flow<List<T>> = callbackFlow {
    val reg = addSnapshotListener { snap, err ->
        if (err != null) { trySend(emptyList()); return@addSnapshotListener }
        trySend(snap?.documents?.mapNotNull(map).orEmpty())
    }
    awaitClose { reg.remove() }
}

internal fun DocumentSnapshot.toCustomer(ws: String): Customer = Customer(
    id = id, workspaceId = ws,
    name = getString("name").orEmpty(), phone = getString("phone").orEmpty(),
    address = getString("address").orEmpty(), notes = getString("notes").orEmpty(),
    lat = getDouble("lat"), lng = getDouble("lng"),
    createdBy = getString("createdBy").orEmpty(), createdByUsername = getString("createdByUsername"),
    createdAt = getTimestamp("createdAt")?.toDate()?.time,
    updatedAt = getTimestamp("updatedAt")?.toDate()?.time,
)

internal fun DocumentSnapshot.toWorkspaceInvite(): WorkspaceInvite = WorkspaceInvite(
    workspaceId = getString("workspaceId") ?: id,
    workspaceName = getString("workspaceName").orEmpty(),
    kind = WorkspaceKind.from(getString("kind")),
    role = Role.from(getString("role")),
    invitedByUsername = getString("invitedByUsername"),
    createdAt = getTimestamp("createdAt")?.toDate()?.time,
    inviteeUid = getString("inviteeUid").orEmpty(),
    inviteeUsername = getString("inviteeUsername"),
)
