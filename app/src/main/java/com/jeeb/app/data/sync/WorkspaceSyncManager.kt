package com.jeeb.app.data.sync

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.Source
import com.jeeb.app.data.local.JeebDatabase
import com.jeeb.app.data.prefs.SessionPreferences
import com.jeeb.app.data.remote.FirestorePaths
import com.jeeb.app.data.remote.toActivity
import com.jeeb.app.data.remote.toBranch
import com.jeeb.app.data.remote.toItem
import com.jeeb.app.data.remote.toList
import com.jeeb.app.data.remote.toMember
import com.jeeb.app.data.remote.toMembership
import com.jeeb.app.data.remote.toNotification
import com.jeeb.app.di.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.collectLatest

/**
 * Keeps Room in sync with Firestore through real-time listeners while the app is running.
 * Room is the single source of truth for the UI, so previously loaded data stays available offline.
 * Documents with queued local edits are never overwritten by remote snapshots.
 */
@Singleton
class WorkspaceSyncManager @Inject constructor(
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore,
    private val db: JeebDatabase,
    private val prefs: SessionPreferences,
    private val scheduler: SyncScheduler,
    private val notifier: com.jeeb.app.data.messaging.LocalNotifier,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private var started = false
    private val seenNotifications = mutableSetOf<String>()
    private var seededNotifications = false

    val authUid: Flow<String?> = callbackFlow {
        val l = FirebaseAuth.AuthStateListener { trySend(it.currentUser?.uid) }
        auth.addAuthStateListener(l)
        awaitClose { auth.removeAuthStateListener(l) }
    }.distinctUntilChanged()

    @OptIn(ExperimentalCoroutinesApi::class)
    fun start() {
        if (started) return
        started = true
        scope.launch {
            combine(authUid, prefs.activeWorkspaceId) { uid, ws -> uid to ws }
                .distinctUntilChanged()
                .collectLatest { (uid, ws) ->
                    if (uid == null) return@collectLatest
                    scheduler.schedule() // flush anything queued while the app was closed
                    coroutineScope {
                        launch { syncMemberships(uid, ws) }
                        launch { syncNotifications(uid) }
                        if (ws != null) {
                            launch { syncMembers(ws) }
                            launch { syncBranches(ws) }
                            launch { syncLists(ws) }
                            launch { syncItems(ws) }
                            launch { syncActivity(ws) }
                        }
                    }
                }
        }
    }

    // ── listeners ───────────────────────────────────────────────────────────
    private suspend fun syncMemberships(uid: String, activeWs: String?) {
        firestore.collection(FirestorePaths.memberships(uid)).snapshots("memberships").collect { snap ->
            db.membershipDao().replaceAll(uid, snap.documents.map { it.toMembership(uid) })
            val ids = snap.documents.map { it.id }
            if (!snap.metadata.isFromCache) {
                WorkspaceAutoSelect.decide(activeWs, ids)?.let { prefs.setActiveWorkspace(it.workspaceId) }
            }
        }
    }

    private suspend fun syncNotifications(uid: String) {
        seenNotifications.clear(); seededNotifications = false
        firestore.collection(FirestorePaths.notifications(uid))
            .orderBy("createdAt", Query.Direction.DESCENDING).limit(100)
            .snapshots("notifications").collect { snap ->
                db.notificationDao().replaceAll(uid, snap.documents.map { it.toNotification(uid) })
                // Without a push server, new notifications are surfaced while the app is running.
                if (!snap.metadata.isFromCache) {
                    val fresh = snap.documents.filter { it.id !in seenNotifications && it.getBoolean("read") != true }
                    if (seededNotifications && fresh.isNotEmpty()) {
                        @Suppress("UNCHECKED_CAST")
                        val prefs = runCatching {
                            firestore.document(FirestorePaths.user(uid)).get().await().get("notificationPrefs") as? Map<String, Any?>
                        }.getOrNull().orEmpty()
                        if (prefs["enabled"] != false) fresh.filter { prefs[it.getString("type")] != false }.forEach {
                            notifier.show(it.id, it.getString("title").orEmpty(), it.getString("body").orEmpty(), it.getString("workspaceId"), it.getString("listId"), it.getString("type"))
                        }
                    }
                    seenNotifications += snap.documents.map { it.id }
                    seededNotifications = true
                }
            }
    }

    private suspend fun syncMembers(ws: String) {
        firestore.collection(FirestorePaths.members(ws)).snapshots("members").collect { snap ->
            db.memberDao().replaceAll(ws, snap.documents.map { it.toMember(ws) })
        }
    }

    private suspend fun syncBranches(ws: String) {
        var first = true
        firestore.collection(FirestorePaths.branches(ws)).snapshots("branches").collect { snap ->
            val pending = pendingIds()
            snap.documentChanges.forEach { ch ->
                if (ch.document.id in pending) return@forEach
                when (ch.type) {
                    DocumentChange.Type.REMOVED -> db.branchDao().delete(ch.document.id)
                    else -> db.branchDao().upsert(ch.document.toBranch(ws))
                }
            }
            if (first) {
                first = false
                val remote = snap.documents.map { it.id }.toSet()
                db.branchDao().getAll(ws).filter { it.id !in remote && it.id !in pending }.forEach { db.branchDao().delete(it.id) }
            }
        }
    }

    private suspend fun syncLists(ws: String) {
        var first = true
        firestore.collection(FirestorePaths.lists(ws)).whereEqualTo("archived", false)
            .snapshots("lists").collect { snap ->
                val pending = pendingIds()
                snap.documentChanges.forEach { ch ->
                    val id = ch.document.id
                    if (id in pending) return@forEach
                    when (ch.type) {
                        // Left the query: archived or deleted → ask the server which one.
                        DocumentChange.Type.REMOVED -> verifyList(ws, ch.document.reference)
                        else -> db.listDao().upsert(ch.document.toList(ws))
                    }
                }
                if (first) {
                    first = false
                    val remote = snap.documents.map { it.id }.toSet()
                    db.listDao().activeIds(ws).filter { it !in remote && it !in pending }
                        .forEach { verifyList(ws, firestore.document(FirestorePaths.list(ws, it))) }
                }
            }
    }

    private suspend fun syncItems(ws: String) {
        var first = true
        firestore.collectionGroup("items")
            .whereEqualTo("workspaceId", ws)
            .whereEqualTo("listArchived", false)
            .snapshots("items").collect { snap ->
                val pending = pendingIds()
                val upserts = snap.documentChanges
                    .filter { it.type != DocumentChange.Type.REMOVED && it.document.id !in pending }
                    .map { it.document.toItem() }
                if (upserts.isNotEmpty()) db.itemDao().upsertAll(upserts)
                snap.documentChanges.filter { it.type == DocumentChange.Type.REMOVED && it.document.id !in pending }
                    .forEach { verifyItem(it.document.reference) }
                if (first) {
                    first = false
                    val remote = snap.documents.map { it.id }.toSet()
                    val stale = db.itemDao().activeIds(ws).filter { it !in remote && it !in pending }
                    stale.forEach { id ->
                        val local = db.itemDao().get(id) ?: return@forEach
                        verifyItem(firestore.document(FirestorePaths.item(ws, local.listId, id)))
                    }
                }
            }
    }

    private suspend fun syncActivity(ws: String) {
        firestore.collection(FirestorePaths.activity(ws))
            .orderBy("createdAt", Query.Direction.DESCENDING).limit(30)
            .snapshots("activity").collect { snap ->
                db.activityDao().upsertAll(snap.documents.map { it.toActivity(ws) })
            }
    }

    // ── helpers ─────────────────────────────────────────────────────────────
    private suspend fun pendingIds(): Set<String> = db.pendingOpDao().pendingEntityIds().toSet()

    private suspend fun verifyList(ws: String, ref: DocumentReference) {
        val snap = serverGet(ref) ?: return
        if (snap.exists()) {
            val entity = snap.toList(ws)
            db.listDao().upsert(entity)
            db.itemDao().setListArchived(entity.id, entity.archived)
        } else {
            db.listDao().delete(ref.id)
            db.itemDao().deleteByList(ref.id)
        }
    }

    private suspend fun verifyItem(ref: DocumentReference) {
        val snap = serverGet(ref) ?: return
        if (snap.exists()) db.itemDao().upsert(snap.toItem()) else db.itemDao().delete(ref.id)
    }

    /** Server read used to tell "archived" from "deleted". Null = unknown (offline) → keep local copy. */
    private suspend fun serverGet(ref: DocumentReference): DocumentSnapshot? =
        runCatching { ref.get(Source.SERVER).await() }.getOrNull()

    private fun Query.snapshots(tag: String): Flow<QuerySnapshot> = callbackFlow {
        val reg = addSnapshotListener { value, error ->
            if (error != null) {
                Log.w(TAG, "listener[$tag] failed: ${error.code}")
                close() // e.g. PERMISSION_DENIED when lacking viewActivity — stop quietly
                return@addSnapshotListener
            }
            if (value != null) trySend(value)
        }
        awaitClose { reg.remove() }
    }.catch { Log.w(TAG, "listener[$tag] error", it) }

    companion object { private const val TAG = "WorkspaceSync" }
}

/**
 * Which workspace to open once the server list of memberships is known:
 * exactly one → open it directly; several → leave none selected so the picker shows;
 * the active one is still valid → keep it. Null means "change nothing".
 */
object WorkspaceAutoSelect {
    data class Choice(val workspaceId: String?)

    fun decide(active: String?, ids: List<String>): Choice? = when {
        active != null && active in ids -> null
        ids.size == 1 -> Choice(ids.single())
        active != null -> Choice(null) // removed from the active one: show the picker / onboarding
        else -> null
    }
}
