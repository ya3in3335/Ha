package com.jeeb.app.data.repository

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.jeeb.app.data.remote.FirestorePaths
import com.jeeb.app.data.remote.RemoteError
import com.jeeb.app.domain.model.ActivationRequest
import com.jeeb.app.domain.model.BillingPeriod
import com.jeeb.app.domain.model.PlanTier
import com.jeeb.app.domain.model.Support
import com.jeeb.app.domain.model.SupportMessage
import com.jeeb.app.domain.repository.SupportRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

/**
 * support/{uid} (thread summary, read by the admin app's inbox) + support/{uid}/messages.
 * The user writes only their own thread; replies come from the owner (admin app).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class SupportRepositoryImpl @Inject constructor(
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore,
    authUid: AuthUidProvider,
    private val push: com.jeeb.app.data.messaging.PushClient,
) : SupportRepository {

    override val messages: Flow<List<SupportMessage>> = authUid.uid.flatMapLatest { uid ->
        if (uid == null) flowOf(emptyList()) else callbackFlow {
            val reg = firestore.collection(messagesPath(uid)).orderBy("at", Query.Direction.ASCENDING).limitToLast(300)
                .addSnapshotListener { snap, err ->
                    if (err != null) { trySend(emptyList()); return@addSnapshotListener }
                    if (snap != null) trySend(snap.documents.mapNotNull { it.toMessage() })
                }
            awaitClose { reg.remove() }
        }
    }

    override val unread: Flow<Boolean> = authUid.uid.flatMapLatest { uid ->
        if (uid == null) flowOf(false) else callbackFlow {
            val reg = firestore.document(threadPath(uid)).addSnapshotListener { snap, _ ->
                trySend(snap?.getBoolean("unreadUser") == true)
            }
            awaitClose { reg.remove() }
        }
    }.distinctUntilChanged()

    override suspend fun send(text: String, request: ActivationRequest?) = guard {
        val uid = auth.currentUser?.uid ?: throw RemoteError("سجّل الدخول أولاً", "UNAUTHENTICATED")
        val body = text.trim().take(Support.MAX_TEXT)
        if (body.isEmpty()) throw RemoteError("اكتب رسالتك أولاً", "INVALID_ARGUMENT")
        val username = firestore.document(FirestorePaths.user(uid)).get().await().getString("username") ?: ""
        val msg = buildMap<String, Any> {
            put("from", "user"); put("text", body); put("at", FieldValue.serverTimestamp())
            if (request != null) put("request", mapOf(
                "ws" to request.workspaceId, "plan" to request.tier.wire, "period" to request.period.wire, "amount" to request.amount,
            ))
        }
        firestore.batch().apply {
            set(firestore.collection(messagesPath(uid)).document(), msg)
            set(firestore.document(threadPath(uid)), mapOf(
                "uid" to uid, "username" to username, "lastText" to body.take(300), "lastAt" to FieldValue.serverTimestamp(),
                "lastFrom" to "user", "unreadOwner" to true,
            ), SetOptions.merge())
        }.commit().await()
        push.notifyOwner()
        Unit
    }

    override suspend fun markRead() {
        val uid = auth.currentUser?.uid ?: return
        runCatching {
            val t = firestore.document(threadPath(uid)).get().await()
            if (t.getBoolean("unreadUser") == true) t.reference.update("unreadUser", false).await()
        }
    }

    private suspend fun <T> guard(block: suspend () -> T): T = try { block() } catch (e: FirebaseFirestoreException) {
        throw RemoteError("تعذّر الإرسال، تحقق من الاتصال وحاول مجدداً", e.code.name)
    }

    companion object {
        fun threadPath(uid: String) = "support/$uid"
        fun messagesPath(uid: String) = "support/$uid/messages"
    }
}

internal fun DocumentSnapshot.toMessage(): SupportMessage? {
    val text = getString("text") ?: return null
    val req = (get("request") as? Map<*, *>)?.let { r ->
        val ws = r["ws"] as? String ?: return@let null
        ActivationRequest(ws, PlanTier.from(r["plan"] as? String), if (r["period"] == "month") BillingPeriod.MONTH else BillingPeriod.YEAR,
            (r["amount"] as? Number)?.toInt() ?: 0)
    }
    return SupportMessage(id, getString("from") == "owner", text, getTimestamp("at")?.toDate()?.time ?: System.currentTimeMillis(), req)
}
