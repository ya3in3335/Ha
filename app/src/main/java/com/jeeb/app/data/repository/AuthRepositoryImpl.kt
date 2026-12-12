package com.jeeb.app.data.repository

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.messaging.FirebaseMessaging
import com.jeeb.app.data.local.JeebDatabase
import com.jeeb.app.data.prefs.SessionPreferences
import com.jeeb.app.data.remote.FirestorePaths
import com.jeeb.app.data.remote.ServerlessBackend
import com.jeeb.app.di.ApplicationScope
import com.jeeb.app.domain.model.NotificationPrefs
import com.jeeb.app.domain.model.UserProfile
import com.jeeb.app.domain.repository.AuthRepository
import com.jeeb.app.domain.repository.AuthState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthRepositoryImpl @Inject constructor(
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore,
    private val backend: ServerlessBackend,
    private val db: JeebDatabase,
    private val prefs: SessionPreferences,
    @ApplicationScope private val scope: CoroutineScope,
) : AuthRepository {

    private val _state = MutableStateFlow<AuthState>(AuthState.Loading)
    override val authState: StateFlow<AuthState> = _state
    override val currentUid: String? get() = auth.currentUser?.uid

    private var profileListener: com.google.firebase.firestore.ListenerRegistration? = null
    private var ensureJob: Job? = null

    init {
        auth.addAuthStateListener { fa ->
            profileListener?.remove(); profileListener = null
            val user = fa.currentUser
            if (user == null) {
                _state.value = AuthState.SignedOut
                return@addAuthStateListener
            }
            profileListener = firestore.document(FirestorePaths.user(user.uid)).addSnapshotListener { snap, err ->
                scope.launch { onProfileSnapshot(user.uid, snap, err != null) }
            }
            ensureJob?.cancel()
            ensureJob = scope.launch { runCatching { ensureUserDoc() } }
        }
    }

    @Suppress("UNCHECKED_CAST")
    private suspend fun onProfileSnapshot(uid: String, snap: DocumentSnapshot?, failed: Boolean) {
        val user = auth.currentUser ?: return
        if (user.uid != uid) return
        val fromCacheOnly = failed || snap == null || (!snap.exists() && snap.metadata.isFromCache)
        if (fromCacheOnly) {
            // Offline: fall back to the last known profile so the app stays usable.
            prefs.cachedProfile(uid)?.let { c ->
                _state.value = AuthState.Ready(UserProfile(uid, c.email, c.displayName, c.photoUrl, c.username))
            }
            return
        }
        val username = snap!!.getString("username")
        val profile = UserProfile(
            uid = uid,
            email = snap.getString("email") ?: user.email,
            displayName = snap.getString("displayName")?.takeIf { it.isNotBlank() } ?: user.displayName,
            photoUrl = snap.getString("photoURL") ?: user.photoUrl?.toString(),
            username = username,
            notificationPrefs = NotificationPrefs.fromMap(snap.get("notificationPrefs") as? Map<String, Any?>),
        )
        if (username.isNullOrBlank()) {
            _state.value = AuthState.NeedsUsername(uid)
        } else {
            _state.value = AuthState.Ready(profile)
            prefs.cacheProfile(SessionPreferences.CachedProfile(uid, username, profile.displayName, profile.photoUrl, profile.email))
        }
    }

    override suspend fun signInWithGoogleIdToken(idToken: String) {
        val credential = GoogleAuthProvider.getCredential(idToken, null)
        auth.signInWithCredential(credential).await()
        ensureUserDoc()
    }

    /** Creates users/{uid} on first login (without username) and stamps lastLoginAt; registers FCM token. */
    private suspend fun ensureUserDoc() {
        val user = auth.currentUser ?: return
        val ref = firestore.document(FirestorePaths.user(user.uid))
        val snap = runCatching { ref.get().await() }.getOrNull() ?: return
        if (!snap.exists()) {
            ref.set(
                mapOf(
                    "uid" to user.uid,
                    "email" to user.email,
                    "displayName" to (user.displayName ?: ""),
                    "photoURL" to user.photoUrl?.toString(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "lastLoginAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
        } else {
            ref.update("lastLoginAt", FieldValue.serverTimestamp()).await()
        }
        runCatching {
            val token = FirebaseMessaging.getInstance().token.await()
            firestore.document(FirestorePaths.fcmToken(user.uid, token)).set(
                mapOf("token" to token, "platform" to "android", "updatedAt" to FieldValue.serverTimestamp()),
            ).await()
        }
        // Announcements from the app owner reach every phone through this topic.
        runCatching { FirebaseMessaging.getInstance().subscribeToTopic(ANNOUNCEMENTS_TOPIC) }
    }

    companion object { const val ANNOUNCEMENTS_TOPIC = "all" }

    override suspend fun checkUsername(username: String): Pair<Boolean, String> {
        return backend.checkUsername(username)
    }

    override suspend fun claimUsername(username: String) {
        backend.claimUsername(username)
        // Force a fresh read so the onboarding gate opens immediately.
        val uid = currentUid ?: return
        firestore.document(FirestorePaths.user(uid)).get().await()
    }

    override suspend fun updateNotificationPrefs(prefs: NotificationPrefs) {
        val uid = currentUid ?: return
        firestore.document(FirestorePaths.user(uid))
            .set(mapOf("notificationPrefs" to prefs.toMap()), SetOptions.merge()).await()
    }

    override suspend fun updateDisplayName(name: String) {
        val uid = currentUid ?: return
        firestore.document(FirestorePaths.user(uid)).update("displayName", name.trim().take(100)).await()
    }

    override suspend fun signOut() {
        val uid = currentUid
        runCatching {
            if (uid != null) {
                val token = FirebaseMessaging.getInstance().token.await()
                firestore.document(FirestorePaths.fcmToken(uid, token)).delete().await()
            }
        }
        auth.signOut()
        prefs.clearSession()
        db.clearAllTables()
    }
}
