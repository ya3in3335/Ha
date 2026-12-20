package com.jeeb.app.data.remote

import android.util.Base64
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.FirebaseFirestoreException.Code
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.jeeb.app.BuildConfig
import com.jeeb.app.domain.model.CreatedInvitation
import com.jeeb.app.domain.model.InvitePreview
import com.jeeb.app.domain.model.Permission
import com.jeeb.app.domain.model.Role
import com.jeeb.app.domain.usecase.UsernameValidator
import kotlinx.coroutines.tasks.await
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Date
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Every multi-document operation of the app, done directly against Firestore (no Cloud Functions,
 * so the project runs on the free Spark plan). Each batch/transaction is shaped exactly the way
 * firestore.rules expects, and the rules re-check every part of it server-side.
 */
@Singleton
class ServerlessBackend @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val push: com.jeeb.app.data.messaging.PushClient,
) {
    private fun uid(): String = auth.currentUser?.uid ?: throw RemoteError("يجب تسجيل الدخول أولاً", "UNAUTHENTICATED")
    private fun doc(path: String) = firestore.document(path)

    private data class Me(val uid: String, val username: String, val displayName: String, val photoUrl: String?, val trialUsed: Boolean = true)

    private suspend fun me(): Me {
        val uid = uid()
        val snap = doc(FirestorePaths.user(uid)).get().await()
        val username = snap.getString("username") ?: throw RemoteError("يجب إنشاء اسم مستخدم أولاً", "FAILED_PRECONDITION")
        return Me(uid, username, snap.getString("displayName")?.takeIf { it.isNotBlank() } ?: username, snap.getString("photoURL"),
            trialUsed = snap.get("trialUsedAt") != null)
    }

    private suspend fun <T> guard(block: suspend () -> T): T = try {
        block()
    } catch (e: RemoteError) {
        throw e
    } catch (e: FirebaseFirestoreException) {
        // Errors thrown inside a transaction come back wrapped.
        generateSequence(e.cause) { it.cause }.filterIsInstance<RemoteError>().firstOrNull()?.let { throw it }
        throw RemoteError(messageFor(e.code), e.code.name, e)
    } catch (e: Exception) {
        generateSequence(e.cause) { it.cause }.filterIsInstance<RemoteError>().firstOrNull()?.let { throw it }
        throw RemoteError("تعذر الاتصال بالخادم. تحقق من الإنترنت وحاول مجدداً", "UNAVAILABLE", e)
    }

    // ── usernames ──────────────────────────────────────────────────────────
    suspend fun checkUsername(raw: String): Pair<Boolean, String> = guard {
        UsernameValidator.validate(raw)?.let { return@guard false to it.messageAr }
        val taken = doc(FirestorePaths.username(UsernameValidator.normalize(raw))).get().await().exists()
        if (taken) false to "اسم المستخدم محجوز" else true to "الاسم متاح"
    }

    suspend fun claimUsername(raw: String) = guard {
        UsernameValidator.validate(raw)?.let { throw RemoteError(it.messageAr, "INVALID_ARGUMENT") }
        val uid = uid()
        val display = raw.trim()
        val normalized = UsernameValidator.normalize(display)
        val nameRef = doc(FirestorePaths.username(normalized))
        val userRef = doc(FirestorePaths.user(uid))
        firestore.runTransaction { tx ->
            val name = tx.get(nameRef)
            val user = tx.get(userRef)
            val existing = user.getString("username")
            if (existing != null) {
                if (UsernameValidator.normalize(existing) == normalized) return@runTransaction null
                throw RemoteError("لديك اسم مستخدم بالفعل ولا يمكن تغييره", "FAILED_PRECONDITION")
            }
            if (name.exists()) throw RemoteError("اسم المستخدم محجوز، اختر اسماً آخر", "ALREADY_EXISTS")
            tx.set(nameRef, mapOf("uid" to uid, "username" to display, "createdAt" to FieldValue.serverTimestamp()))
            tx.set(userRef, mapOf("uid" to uid, "username" to display, "usernameNormalized" to normalized), SetOptions.merge())
            null
        }.await()
        Unit
    }

    // ── workspaces ─────────────────────────────────────────────────────────
    suspend fun createWorkspace(rawName: String, kind: com.jeeb.app.domain.model.WorkspaceKind = com.jeeb.app.domain.model.WorkspaceKind.SHOP): String = guard {
        val name = workspaceName(rawName)
        val me = me()
        val wsRef = firestore.collection("workspaces").document()
        val ws = wsRef.id
        firestore.batch().apply {
            // A user's first workspace starts with the 30-day Trader trial (once per user, checked by the rules).
            // A delivery company has no trial: its customers open once the owner activates its plan.
            val delivery = kind == com.jeeb.app.domain.model.WorkspaceKind.DELIVERY
            val trial = if (me.trialUsed || delivery) emptyMap() else com.jeeb.app.data.repository.PlanRepositoryImpl.trialFields()
            set(wsRef, mapOf("name" to name, "ownerUid" to me.uid, "createdAt" to FieldValue.serverTimestamp(), "updatedAt" to FieldValue.serverTimestamp(),
                "kind" to kind.wire) + trial)
            if (trial.isNotEmpty()) update(doc(FirestorePaths.user(me.uid)), "trialUsedAt", FieldValue.serverTimestamp())
            set(doc("${FirestorePaths.members(ws)}/${me.uid}"), mapOf(
                "uid" to me.uid, "username" to me.username, "displayName" to me.displayName, "photoURL" to me.photoUrl,
                "role" to "admin", "permissions" to ADMIN_PERMS, "joinedAt" to FieldValue.serverTimestamp(),
                "invitedBy" to null, "status" to "active",
            ))
            set(doc("${FirestorePaths.memberships(me.uid)}/$ws"), membership(ws, name, "admin"))
            set(activityRef(ws), activity(me, "workspace_created", "workspace", ws, name))
        }.commit().await()
        ws
    }

    suspend fun renameWorkspace(ws: String, rawName: String) = guard {
        val name = workspaceName(rawName)
        val me = me()
        val prev = doc(FirestorePaths.workspace(ws)).get().await().getString("name")
        firestore.batch().apply {
            update(doc(FirestorePaths.workspace(ws)), mapOf("name" to name, "updatedAt" to FieldValue.serverTimestamp()))
            set(activityRef(ws), activity(me, "workspace_renamed", "workspace", ws, name, previous = mapOf("name" to prev), next = mapOf("name" to name)))
        }.commit().await()
        // Keep every member's switcher in step (best effort: the name itself is already saved).
        runCatching {
            val members = firestore.collection(FirestorePaths.members(ws)).get().await().documents.map { it.id }
            members.chunked(100).forEach { chunk ->
                firestore.batch().apply {
                    chunk.forEach { update(doc("${FirestorePaths.memberships(it)}/$ws"), "workspaceName", name) }
                }.commit().await()
            }
        }
        Unit
    }

    // ── members ────────────────────────────────────────────────────────────
    suspend fun updateMember(ws: String, target: String, role: Role, permissions: Set<Permission>) = guard {
        val me = me()
        val owner = doc(FirestorePaths.workspace(ws)).get().await().getString("ownerUid")
        if (target == owner && role != Role.ADMIN) throw RemoteError("لا يمكن تغيير دور مالك مساحة العمل", "FAILED_PRECONDITION")
        val ref = doc("${FirestorePaths.members(ws)}/$target")
        val snap = ref.get().await()
        if (!snap.exists()) throw RemoteError("العضو غير موجود", "NOT_FOUND")
        val perms = if (role == Role.ADMIN) ADMIN_PERMS else Permission.toMap(permissions)
        firestore.batch().apply {
            update(ref, mapOf("role" to role.wire, "permissions" to perms))
            set(activityRef(ws), activity(
                me, "member_role_changed", "member", target, snap.getString("username"),
                previous = mapOf("role" to snap.getString("role"), "permissions" to snap.get("permissions")),
                next = mapOf("role" to role.wire, "permissions" to perms),
            ))
        }.commit().await()
        runCatching { doc("${FirestorePaths.memberships(target)}/$ws").update("role", role.wire).await() }
        Unit
    }

    suspend fun removeMember(ws: String, target: String) = guard {
        val me = me()
        if (target == me.uid) throw RemoteError("استخدم خيار مغادرة مساحة العمل", "INVALID_ARGUMENT")
        val owner = doc(FirestorePaths.workspace(ws)).get().await().getString("ownerUid")
        if (target == owner) throw RemoteError("لا يمكن إزالة مالك مساحة العمل", "FAILED_PRECONDITION")
        val snap = doc("${FirestorePaths.members(ws)}/$target").get().await()
        firestore.batch().apply {
            delete(doc("${FirestorePaths.members(ws)}/$target"))
            delete(doc("${FirestorePaths.memberships(target)}/$ws"))
            set(activityRef(ws), activity(me, "member_removed", "member", target, snap.getString("username"), previous = mapOf("role" to snap.getString("role"))))
        }.commit().await()
        Unit
    }

    suspend fun leaveWorkspace(ws: String) = guard {
        val me = me()
        val owner = doc(FirestorePaths.workspace(ws)).get().await().getString("ownerUid")
        if (owner == me.uid) throw RemoteError("مالك مساحة العمل لا يمكنه مغادرتها", "FAILED_PRECONDITION")
        firestore.batch().apply {
            set(activityRef(ws), activity(me, "member_left", "member", me.uid, me.username))
            delete(doc("${FirestorePaths.members(ws)}/${me.uid}"))
            delete(doc("${FirestorePaths.memberships(me.uid)}/$ws"))
        }.commit().await()
        Unit
    }

    // ── invitations ────────────────────────────────────────────────────────
    fun invitationsQuery(ws: String): Query = firestore.collection(FirestorePaths.INVITES)
        .whereEqualTo("workspaceId", ws).orderBy("createdAt", Query.Direction.DESCENDING).limit(50)

    suspend fun createInvitation(ws: String, role: Role, permissions: Set<Permission>, expiresInHours: Int?, maxUses: Int?): CreatedInvitation = guard {
        val me = me()
        val wsName = doc(FirestorePaths.workspace(ws)).get().await().getString("name").orEmpty()
        val token = newToken()
        val hash = sha256(token)
        val hours = expiresInHours?.takeIf { it > 0 }?.coerceAtMost(24 * 90)
        val uses = maxUses?.takeIf { it > 0 }?.coerceAtMost(1000)
        val expiresAt = hours?.let { Timestamp(Date(System.currentTimeMillis() + it * 3_600_000L)) }
        firestore.batch().apply {
            set(doc("${FirestorePaths.INVITES}/$hash"), mapOf(
                "workspaceId" to ws, "workspaceName" to wsName, "tokenHint" to token.takeLast(4), "role" to role.wire,
                "permissions" to if (role == Role.ADMIN) ADMIN_PERMS else Permission.toMap(permissions),
                "createdBy" to me.uid, "createdByUsername" to me.username, "createdAt" to FieldValue.serverTimestamp(),
                "expiresAt" to expiresAt, "maxUses" to uses?.toLong(), "usedCount" to 0L, "status" to "active",
            ))
            set(activityRef(ws), activity(me, "invite_created", "invitation", hash.take(20), "…${token.takeLast(4)}",
                next = mapOf("role" to role.wire, "maxUses" to uses, "expiresAt" to expiresAt)))
        }.commit().await()
        CreatedInvitation(hash, token, inviteLink(token), expiresAt?.toDate()?.time, uses)
    }

    suspend fun revokeInvitation(ws: String, inviteId: String) = guard {
        val me = me()
        val ref = doc("${FirestorePaths.INVITES}/$inviteId")
        val snap = ref.get().await()
        if (!snap.exists()) throw RemoteError("الدعوة غير موجودة", "NOT_FOUND")
        if (snap.getString("status") == "revoked") return@guard
        firestore.batch().apply {
            update(ref, mapOf("status" to "revoked", "revokedBy" to me.uid, "revokedAt" to FieldValue.serverTimestamp()))
            set(activityRef(ws), activity(me, "invite_revoked", "invitation", inviteId.take(20), "…${snap.getString("tokenHint").orEmpty()}"))
        }.commit().await()
        notify(ws, "inviteRevoked", "تم إلغاء دعوة", "ألغى @${me.username} دعوة انضمام", onlyAdmins = true)
    }

    @Suppress("UNCHECKED_CAST")
    suspend fun previewInvitation(token: String): InvitePreview = guard {
        val uid = uid()
        val inv = doc("${FirestorePaths.INVITES}/${sha256(token)}").get().await()
        if (!inv.exists()) throw RemoteError("الدعوة غير موجودة", "NOT_FOUND")
        val ws = inv.getString("workspaceId").orEmpty()
        val problem = inviteProblem(inv.getString("status"), inv.getTimestamp("expiresAt"), inv.getLong("maxUses"), inv.getLong("usedCount") ?: 0)
        InvitePreview(
            workspaceId = ws,
            workspaceName = inv.getString("workspaceName").orEmpty(),
            invitedBy = inv.getString("createdByUsername"),
            role = Role.from(inv.getString("role")),
            permissions = Permission.fromMap(inv.get("permissions") as? Map<String, Boolean>),
            valid = problem == null,
            problem = problem,
            alreadyMember = isActiveMember(ws, uid),
        )
    }

    suspend fun acceptInvitation(token: String): String = guard {
        val me = me()
        val hash = sha256(token)
        val invRef = doc("${FirestorePaths.INVITES}/$hash")
        val pre = invRef.get().await()
        if (!pre.exists()) throw RemoteError("الدعوة غير موجودة", "NOT_FOUND")
        val ws = pre.getString("workspaceId").orEmpty()
        if (isActiveMember(ws, me.uid)) throw RemoteError("أنت عضو في مساحة العمل هذه بالفعل", "ALREADY_EXISTS")
        firestore.runTransaction { tx ->
            val inv = tx.get(invRef)
            val used = inv.getLong("usedCount") ?: 0L
            val max = inv.getLong("maxUses")
            inviteProblem(inv.getString("status"), inv.getTimestamp("expiresAt"), max, used)?.let { throw RemoteError(it, "FAILED_PRECONDITION") }
            val role = inv.getString("role") ?: "member"
            val wsName = inv.getString("workspaceName").orEmpty()
            tx.set(doc("${FirestorePaths.members(ws)}/${me.uid}"), mapOf(
                "uid" to me.uid, "username" to me.username, "displayName" to me.displayName, "photoURL" to me.photoUrl,
                "role" to role, "permissions" to inv.get("permissions"), "joinedAt" to FieldValue.serverTimestamp(),
                "invitedBy" to inv.getString("createdBy"), "status" to "active", "inviteId" to hash,
            ))
            tx.update(invRef, mapOf(
                "usedCount" to used + 1,
                "status" to if (max != null && used + 1 >= max) "exhausted" else "active",
                "lastUsedAt" to FieldValue.serverTimestamp(),
            ))
            tx.set(doc("${FirestorePaths.memberships(me.uid)}/$ws"), membership(ws, wsName, role))
            tx.set(activityRef(ws), activity(me, "invite_accepted", "member", me.uid, me.username, next = mapOf("role" to role)))
            null
        }.await()
        val wsName = pre.getString("workspaceName").orEmpty()
        notify(ws, "inviteAccepted", "عضو جديد", "انضم @${me.username} إلى $wsName", onlyAdmins = true)
        ws
    }

    // ── invitations by username (accept / decline inside the app) ──────────
    /** Invites @username into [ws]; returns their display name. */
    suspend fun inviteByUsername(ws: String, rawUsername: String, role: Role): String = guard {
        val me = me()
        val normalized = UsernameValidator.normalize(rawUsername.trim().removePrefix("@"))
        if (normalized.isBlank()) throw RemoteError("اكتب اسم المستخدم", "INVALID_ARGUMENT")
        val target = doc(FirestorePaths.username(normalized)).get().await()
        val targetUid = target.getString("uid") ?: throw RemoteError("لا يوجد مستخدم بهذا الاسم: @$normalized", "NOT_FOUND")
        val targetName = target.getString("username") ?: normalized
        if (targetUid == me.uid) throw RemoteError("لا يمكنك دعوة نفسك", "INVALID_ARGUMENT")
        if (isActiveMember(ws, targetUid)) throw RemoteError("@$targetName عضو في الفريق بالفعل", "ALREADY_EXISTS")
        val wsSnap = doc(FirestorePaths.workspace(ws)).get().await()
        val wsName = wsSnap.getString("name").orEmpty()
        val kind = wsSnap.getString("kind") ?: "shop"
        val perms = if (role == Role.ADMIN) ADMIN_PERMS else Permission.memberDefaults.let { d -> Permission.entries.associate { it.key to (it in d) } }
        val data = mapOf(
            "workspaceId" to ws, "workspaceName" to wsName, "kind" to kind, "role" to role.wire, "permissions" to perms,
            "invitedBy" to me.uid, "invitedByUsername" to me.username, "inviteeUid" to targetUid, "inviteeUsername" to targetName,
            "createdAt" to FieldValue.serverTimestamp(),
        )
        firestore.batch().apply {
            set(doc("${FirestorePaths.workspaceInvites(targetUid)}/$ws"), data)
            set(doc("${FirestorePaths.pendingInvites(ws)}/$targetUid"), data)
        }.commit().await()
        runCatching { activityRef(ws).set(activity(me, "invite_sent", "invitation", targetUid, targetName)).await() }
        notifyUser(targetUid, ws, "workspaceInvite", "دعوة للانضمام", "@${me.username} يدعوك للانضمام إلى «$wsName»")
        targetName
    }

    fun pendingInvitesQuery(ws: String): Query = firestore.collection(FirestorePaths.pendingInvites(ws))
    fun myInvitesQuery(): Query = firestore.collection(FirestorePaths.workspaceInvites(uid()))

    suspend fun cancelInvite(ws: String, inviteeUid: String) = guard {
        firestore.batch().apply {
            delete(doc("${FirestorePaths.workspaceInvites(inviteeUid)}/$ws"))
            delete(doc("${FirestorePaths.pendingInvites(ws)}/$inviteeUid"))
        }.commit().await()
        Unit
    }

    suspend fun declineInvite(ws: String) = guard {
        val uid = uid()
        firestore.batch().apply {
            delete(doc("${FirestorePaths.workspaceInvites(uid)}/$ws"))
            delete(doc("${FirestorePaths.pendingInvites(ws)}/$uid"))
        }.commit().await()
        Unit
    }

    suspend fun acceptUsernameInvite(ws: String): String = guard {
        val me = me()
        val invRef = doc("${FirestorePaths.workspaceInvites(me.uid)}/$ws")
        val inv = invRef.get().await()
        if (!inv.exists()) throw RemoteError("الدعوة لم تعد موجودة", "NOT_FOUND")
        val role = inv.getString("role") ?: "member"
        val wsName = inv.getString("workspaceName").orEmpty()
        firestore.batch().apply {
            set(doc("${FirestorePaths.members(ws)}/${me.uid}"), mapOf(
                "uid" to me.uid, "username" to me.username, "displayName" to me.displayName, "photoURL" to me.photoUrl,
                "role" to role, "permissions" to inv.get("permissions"), "joinedAt" to FieldValue.serverTimestamp(),
                "invitedBy" to inv.getString("invitedBy"), "status" to "active",
            ))
            delete(invRef)
            delete(doc("${FirestorePaths.pendingInvites(ws)}/${me.uid}"))
            set(doc("${FirestorePaths.memberships(me.uid)}/$ws"), membership(ws, wsName, role))
            set(activityRef(ws), activity(me, "invite_accepted", "member", me.uid, me.username, next = mapOf("role" to role)))
        }.commit().await()
        notify(ws, "inviteAccepted", "عضو جديد", "انضم @${me.username} إلى $wsName", onlyAdmins = true)
        ws
    }

    /** One in-app notification (+ push) for a single user. Best effort. */
    private suspend fun notifyUser(target: String, ws: String, type: String, title: String, body: String) {
        runCatching {
            val ref = firestore.collection(FirestorePaths.notifications(target)).document()
            ref.set(mapOf(
                "type" to type, "title" to title.take(160), "body" to body.take(300), "workspaceId" to ws,
                "listId" to null, "read" to false, "createdAt" to FieldValue.serverTimestamp(), "senderUid" to uid(),
            )).await()
            push.notify(listOf(ref.path))
        }
    }

    /** Username of the signed-in user (stamped on customers they add). */
    suspend fun myUsername(): String = guard { me().username }

    private suspend fun isActiveMember(ws: String, uid: String): Boolean = try {
        val s = doc("${FirestorePaths.members(ws)}/$uid").get().await()
        s.exists() && s.getString("status") == "active"
    } catch (e: FirebaseFirestoreException) {
        if (e.code == Code.PERMISSION_DENIED) false else throw e // non-members may not read members
    }

    // ── activity log & in-app notifications (written by the acting member) ──
    suspend fun logActivity(
        ws: String, action: String, entityType: String, entityId: String, entityName: String?,
        listId: String? = null, previous: Map<String, Any?>? = null, next: Map<String, Any?>? = null,
    ) {
        val me = me()
        activityRef(ws).set(activity(me, action, entityType, entityId, entityName, listId, previous, next)).await()
    }

    /** Writes an in-app notification for every other active member. Best effort. */
    suspend fun notify(ws: String, type: String, title: String, body: String, listId: String? = null, onlyAdmins: Boolean = false) {
        runCatching {
            val uid = uid()
            // Members are kept live in the local cache by the sync listener: no network round-trip here.
            val members = firestore.collection(FirestorePaths.members(ws))
            val docs = runCatching { members.get(com.google.firebase.firestore.Source.CACHE).await().documents }.getOrNull()
                ?.takeIf { d -> d.any { it.id == uid } } ?: members.get().await().documents
            val recipients = docs
                .filter { it.getString("status") == "active" && it.id != uid && (!onlyAdmins || it.getString("role") == "admin") }
                .map { it.id }
            val written = mutableListOf<String>()
            recipients.chunked(400).forEach { chunk ->
                firestore.batch().apply {
                    chunk.forEach { r ->
                        val ref = firestore.collection(FirestorePaths.notifications(r)).document()
                        written += ref.path
                        set(ref, mapOf(
                            "type" to type, "title" to title.take(160), "body" to body.take(300), "workspaceId" to ws,
                            "listId" to listId, "read" to false, "createdAt" to FieldValue.serverTimestamp(), "senderUid" to uid,
                        ))
                    }
                }.commit().await()
            }
            push.notify(written) // drop down on their phones even when the app is closed
        }
    }

    private fun activityRef(ws: String) = firestore.collection(FirestorePaths.activity(ws)).document()

    private fun activity(
        me: Me, action: String, entityType: String, entityId: String, entityName: String?,
        listId: String? = null, previous: Map<String, Any?>? = null, next: Map<String, Any?>? = null,
    ) = mapOf(
        "actorUid" to me.uid, "actorUsername" to me.username, "action" to action, "entityType" to entityType,
        "entityId" to entityId, "entityName" to entityName?.take(160), "listId" to listId,
        "previousData" to previous, "newData" to next, "createdAt" to FieldValue.serverTimestamp(),
    )

    private fun membership(ws: String, name: String, role: String) = mapOf(
        "workspaceId" to ws, "workspaceName" to name, "role" to role, "joinedAt" to FieldValue.serverTimestamp(),
    )

    companion object {
        val ADMIN_PERMS: Map<String, Boolean> = Permission.entries.associate { it.key to true }

        fun inviteLink(token: String) = "https://${BuildConfig.INVITE_HOST}/invite/$token"

        fun workspaceName(raw: String): String {
            val name = raw.trim().replace(Regex("\\s+"), " ")
            if (name.length !in 2..60) throw RemoteError("اسم مساحة العمل يجب أن يكون بين 2 و60 حرفاً", "INVALID_ARGUMENT")
            return name
        }

        /** 192-bit URL-safe token; only its SHA-256 is stored (as the invite document id). */
        fun newToken(): String {
            val bytes = ByteArray(24).also { SecureRandom().nextBytes(it) }
            return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        }

        fun sha256(token: String): String =
            MessageDigest.getInstance("SHA-256").digest(token.toByteArray()).joinToString("") { "%02x".format(it) }

        fun inviteProblem(status: String?, expiresAt: Timestamp?, maxUses: Long?, usedCount: Long, now: Long = System.currentTimeMillis()): String? = when {
            status == "revoked" -> "تم إلغاء هذه الدعوة"
            expiresAt != null && expiresAt.toDate().time <= now -> "انتهت صلاحية هذه الدعوة"
            status == "exhausted" || (maxUses != null && usedCount >= maxUses) -> "تم استخدام هذه الدعوة بالحد الأقصى المسموح"
            else -> null
        }

        fun messageFor(code: Code) = when (code) {
            Code.UNAVAILABLE, Code.DEADLINE_EXCEEDED -> "تعذر الاتصال بالخادم. تحقق من الإنترنت وحاول مجدداً"
            Code.PERMISSION_DENIED -> "ليست لديك صلاحية لتنفيذ هذه العملية"
            Code.UNAUTHENTICATED -> "يجب تسجيل الدخول أولاً"
            Code.ALREADY_EXISTS -> "هذا العنصر موجود بالفعل"
            else -> "حدث خطأ غير متوقع"
        }
    }
}
