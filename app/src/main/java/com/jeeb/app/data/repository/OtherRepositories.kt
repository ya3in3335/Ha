package com.jeeb.app.data.repository

import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.jeeb.app.data.local.ActivityEntity
import com.jeeb.app.data.local.JeebDatabase
import com.jeeb.app.data.local.NotificationEntity
import com.jeeb.app.data.remote.FirestorePaths
import com.jeeb.app.data.remote.RemoteError
import com.jeeb.app.data.remote.jsonToMap
import com.jeeb.app.data.remote.toActivity
import com.jeeb.app.data.sync.ConnectivityObserver
import com.jeeb.app.data.sync.SyncScheduler
import com.jeeb.app.di.ApplicationScope
import com.jeeb.app.domain.model.Activity
import com.jeeb.app.domain.model.AppNotification
import com.jeeb.app.domain.model.SyncState
import com.jeeb.app.domain.repository.ActivityRepository
import com.jeeb.app.domain.repository.NotificationRepository
import com.jeeb.app.domain.repository.SyncRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.tasks.await
import java.util.Date
import javax.inject.Inject
import javax.inject.Singleton

private fun ActivityEntity.toDomain() = Activity(
    id, actorUid, actorUsername, action, entityType, entityId, entityName, listId,
    jsonToMap(previousJson), jsonToMap(newJson), createdAt,
)

private fun NotificationEntity.toDomain() = AppNotification(id, type, title, body, workspaceId, listId, read, createdAt)

@Singleton
class ActivityRepositoryImpl @Inject constructor(
    private val db: JeebDatabase,
    private val firestore: FirebaseFirestore,
) : ActivityRepository {
    override fun recent(workspaceId: String, limit: Int): Flow<List<Activity>> =
        db.activityDao().observeRecent(workspaceId, limit).map { l -> l.map { it.toDomain() } }

    override suspend fun loadPage(workspaceId: String, pageSize: Int, after: Long?): List<Activity> {
        var q = firestore.collection(FirestorePaths.activity(workspaceId))
            .orderBy("createdAt", Query.Direction.DESCENDING).limit(pageSize.toLong())
        if (after != null) q = q.startAfter(Timestamp(Date(after)))
        val snap = try { q.get().await() } catch (e: Exception) {
            throw RemoteError("تعذر تحميل سجل النشاطات", "UNAVAILABLE", e)
        }
        val entities = snap.documents.map { it.toActivity(workspaceId) }
        db.activityDao().upsertAll(entities)
        return entities.map { it.toDomain() }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class NotificationRepositoryImpl @Inject constructor(
    private val db: JeebDatabase,
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val authUid: AuthUidProvider,
    private val push: com.jeeb.app.data.messaging.PushClient,
) : NotificationRepository {
    private val dao get() = db.notificationDao()

    override fun notifications(): Flow<List<AppNotification>> = authUid.uid.flatMapLatest { uid ->
        if (uid == null) flowOf(emptyList()) else dao.observe(uid).map { l -> l.map { it.toDomain() } }
    }

    override fun unreadCount(): Flow<Int> = authUid.uid.flatMapLatest { uid -> if (uid == null) flowOf(0) else dao.unread(uid) }

    override suspend fun markRead(id: String) {
        val uid = auth.currentUser?.uid ?: return
        dao.markRead(id)
        runCatching { firestore.document("${FirestorePaths.notifications(uid)}/$id").update("read", true) }
    }

    override suspend fun markAllRead() {
        val uid = auth.currentUser?.uid ?: return
        val unread = notificationsSnapshot(uid).filter { !it.read }
        if (unread.isEmpty()) return
        unread.forEach { dao.markRead(it.id) }
        val batch = firestore.batch()
        unread.take(450).forEach { batch.update(firestore.document("${FirestorePaths.notifications(uid)}/${it.id}"), "read", true) }
        runCatching { batch.commit() }
    }

    private suspend fun notificationsSnapshot(uid: String): List<NotificationEntity> =
        dao.observe(uid).first()

    override suspend fun delete(id: String) {
        val uid = auth.currentUser?.uid ?: return
        dao.delete(id)
        runCatching { firestore.document("${FirestorePaths.notifications(uid)}/$id").delete() }
    }

    override suspend fun registerToken(token: String) {
        val uid = auth.currentUser?.uid ?: return
        firestore.document(FirestorePaths.fcmToken(uid, token)).set(
            mapOf("token" to token, "platform" to "android", "updatedAt" to FieldValue.serverTimestamp()),
        ).await()
    }

    override suspend fun testPush(delaySec: Int): String {
        // Make sure this phone is registered first (the most common reason nothing arrives).
        val token = runCatching { com.google.firebase.messaging.FirebaseMessaging.getInstance().token.await() }.getOrNull()
            ?: return "تعذّر الحصول على رمز الإشعارات من خدمات Google في هذا الهاتف"
        runCatching { registerToken(token) }
        return push.test(delaySec)
    }
}

@Singleton
class SyncRepositoryImpl @Inject constructor(
    db: JeebDatabase,
    connectivity: ConnectivityObserver,
    private val scheduler: SyncScheduler,
    @ApplicationScope scope: CoroutineScope,
) : SyncRepository {
    override val state: StateFlow<SyncState> = combine(
        connectivity.online,
        db.pendingOpDao().observeCount(),
        db.syncFailureDao().observeLatest(),
        scheduler.running,
    ) { online, pending, failure, running ->
        val recentFailure = failure?.takeIf { System.currentTimeMillis() - it.createdAt < 60_000 }?.message
        SyncState(online = online, pendingChanges = pending, lastError = recentFailure, syncing = running && pending > 0)
    }.stateIn(scope, SharingStarted.Eagerly, SyncState(online = true, pendingChanges = 0, lastError = null, syncing = false))

    override fun requestSync() = scheduler.schedule()
}
