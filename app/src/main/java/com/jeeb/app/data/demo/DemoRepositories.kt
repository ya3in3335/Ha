package com.jeeb.app.data.demo

import android.content.Context
import com.jeeb.app.BuildConfig
import com.jeeb.app.data.prefs.SessionPreferences
import com.jeeb.app.data.repository.InvitationRepositoryImpl
import com.jeeb.app.domain.model.Activity
import com.jeeb.app.domain.model.AppNotification
import com.jeeb.app.domain.model.Branch
import com.jeeb.app.domain.model.CreatedInvitation
import com.jeeb.app.domain.model.Invitation
import com.jeeb.app.domain.model.InvitePreview
import com.jeeb.app.domain.model.Item
import com.jeeb.app.domain.model.ItemStatus
import com.jeeb.app.domain.model.ListStatus
import com.jeeb.app.domain.model.Member
import com.jeeb.app.domain.model.Membership
import com.jeeb.app.domain.model.NotificationPrefs
import com.jeeb.app.domain.model.Permission
import com.jeeb.app.domain.model.Priority
import com.jeeb.app.domain.model.Quantities
import com.jeeb.app.domain.model.Role
import com.jeeb.app.domain.model.ShoppingList
import com.jeeb.app.domain.model.SyncState
import com.jeeb.app.domain.model.UserProfile
import com.jeeb.app.domain.repository.ActivityRepository
import com.jeeb.app.domain.repository.AuthRepository
import com.jeeb.app.domain.repository.AuthState
import com.jeeb.app.domain.repository.BranchRepository
import com.jeeb.app.domain.repository.InvitationRepository
import com.jeeb.app.domain.repository.ItemDraft
import com.jeeb.app.domain.repository.ItemRepository
import com.jeeb.app.domain.repository.ListDraft
import com.jeeb.app.domain.repository.ListRepository
import com.jeeb.app.domain.repository.NotificationRepository
import com.jeeb.app.domain.repository.SyncRepository
import com.jeeb.app.domain.repository.WorkspaceRepository
import com.jeeb.app.domain.usecase.UsernameValidator
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import java.security.SecureRandom
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.min

/**
 * DEMO MODE — used only when the app is built without Firebase (no google-services.json).
 * Everything lives in memory on this device and is reset when the app process ends.
 * The sample content below is demo data and is labelled as such in the UI.
 */
object DemoMode {
    val enabled: Boolean get() = !BuildConfig.FIREBASE_CONFIGURED
}

class DemoError(message: String) : Exception(message)

@Singleton
class DemoStore @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.getSharedPreferences("jeeb_demo", Context.MODE_PRIVATE)

    val meUid = "demo_me"
    var username: String?
        get() = prefs.getString("username", null)
        set(v) { prefs.edit().putString("username", v).apply() }
    var signedIn: Boolean
        get() = prefs.getBoolean("signed_in", false)
        set(v) { prefs.edit().putBoolean("signed_in", v).apply() }

    private val day = 86_400_000L
    private val now get() = System.currentTimeMillis()

    val workspaceNames = MutableStateFlow(mapOf(WS to "محل المواد الغذائية", WS_DELIVERY to "توصيل الجزائر السريع"))
    val workspaceKinds = MutableStateFlow(mapOf(WS to com.jeeb.app.domain.model.WorkspaceKind.SHOP, WS_DELIVERY to com.jeeb.app.domain.model.WorkspaceKind.DELIVERY))
    val customers = MutableStateFlow<List<com.jeeb.app.domain.model.Customer>>(emptyList())
    val myInvites = MutableStateFlow<List<com.jeeb.app.domain.model.WorkspaceInvite>>(emptyList())
    val sentInvites = MutableStateFlow<Map<String, List<com.jeeb.app.domain.model.WorkspaceInvite>>>(emptyMap())
    val members = MutableStateFlow<Map<String, List<Member>>>(emptyMap())
    val branches = MutableStateFlow<List<Branch>>(emptyList())
    val lists = MutableStateFlow<List<ShoppingList>>(emptyList())
    val items = MutableStateFlow<List<Item>>(emptyList())
    val activity = MutableStateFlow<Map<String, List<Activity>>>(emptyMap())
    val invitations = MutableStateFlow<Map<String, List<Invitation>>>(emptyMap())
    val notifications = MutableStateFlow<List<AppNotification>>(emptyList())
    val notificationPrefs = MutableStateFlow(NotificationPrefs())
    val displayName = MutableStateFlow("أنا")

    init { seed() }

    fun newId(): String = UUID.randomUUID().toString().replace("-", "").take(20)
    fun myName(): String = username ?: "demo"

    fun log(ws: String, action: String, type: String, id: String, name: String?, listId: String? = null,
            prev: Map<String, Any?>? = null, new: Map<String, Any?>? = null) {
        val a = Activity(newId(), meUid, myName(), action, type, id, name, listId, prev, new, now)
        activity.update { it + (ws to (listOf(a) + it[ws].orEmpty())) }
    }

    fun me(ws: String): Member? = members.value[ws]?.firstOrNull { it.uid == meUid }
    fun require(ws: String, p: Permission) {
        val m = me(ws) ?: throw DemoError("لست عضواً في مساحة العمل هذه")
        if (!m.has(p)) throw DemoError("ليست لديك صلاحية: ${p.labelAr}")
    }

    /** Called once the demo user has a username: puts them in the sample workspace as its admin. */
    fun ensureMe() {
        val name = username ?: return
        members.update { all ->
            all.mapValues { (ws, list) ->
                if (ws == WS && list.none { it.uid == meUid })
                    listOf(Member(meUid, name, displayName.value, null, Role.ADMIN, Permission.entries.toSet(), now)) + list
                else list.map { if (it.uid == meUid) it.copy(username = name) else it }
            }
        }
    }

    private fun seed() {
        val t = now
        members.value = mapOf(
            WS to listOf(
                Member("demo_karim", "karim_01", "كريم", null, Role.MEMBER, Permission.memberDefaults, t - 20 * day),
                Member("demo_buyer", "purchases", "مسؤول المشتريات", null, Role.MEMBER, Permission.memberDefaults + Permission.EDIT_ITEMS, t - 9 * day),
            ),
            WS_DELIVERY to listOf(
                Member("demo_samir", "samir_truck", "سمير (شاحنة 1)", null, Role.MEMBER, Permission.memberDefaults, t - 14 * day),
                Member("demo_yahia", "yahia_dz", "يحيى (شاحنة 2)", null, Role.MEMBER, Permission.memberDefaults, t - 6 * day),
            ),
        )
        fun cust(id: String, name: String, phone: String, address: String, lat: Double?, lng: Double?, by: String, byName: String, notes: String = "") =
            com.jeeb.app.domain.model.Customer(id, WS_DELIVERY, name, phone, address, notes, lat, lng, by, byName, t - 3 * day, t - day)
        customers.value = listOf(
            cust("c1", "مطعم الياسمين", "0555 12 34 56", "حي النصر، باب الزوار", 36.7213, 3.1847, "demo_samir", "samir_truck", "يستلم قبل الساعة 10 صباحاً"),
            cust("c2", "سوبيرات البركة", "0661 78 90 12", "شارع ديدوش مراد، الجزائر الوسطى", 36.7650, 3.0510, "demo_yahia", "yahia_dz"),
            cust("c3", "مخبزة الأمل", "0770 45 67 89", "بئر مراد رايس", 36.7390, 3.0480, "demo_samir", "samir_truck", "الباب الخلفي"),
            cust("c4", "صيدلية الشفاء", "0550 11 22 33", "حسين داي", 36.7420, 3.1000, "demo_yahia", "yahia_dz"),
            cust("c5", "مقهى السلام", "0699 33 44 55", "الحراش", null, null, "demo_samir", "samir_truck"),
        )
        myInvites.value = listOf(
            // Accept it to try the delivery-company part (customers, map, drivers).
            com.jeeb.app.domain.model.WorkspaceInvite(WS_DELIVERY, "توصيل الجزائر السريع", com.jeeb.app.domain.model.WorkspaceKind.DELIVERY,
                Role.ADMIN, "yahia_dz", t - 40 * 60_000),
        )
        sentInvites.value = mapOf(
            WS_DELIVERY to listOf(com.jeeb.app.domain.model.WorkspaceInvite(WS_DELIVERY, "توصيل الجزائر السريع",
                com.jeeb.app.domain.model.WorkspaceKind.DELIVERY, Role.MEMBER, "me", t - 2 * 3_600_000, "demo_rachid", "rachid_van")),
        )
        branches.value = listOf(
            Branch("b1", WS, "فرع المشروبات", "مياه، عصائر، مشروبات غازية", 0, meUid),
            Branch("b2", WS, "فرع المواد الغذائية", "سكر، زيت، معلبات", 1, meUid),
            Branch("b3", WS, "فرع مواد التنظيف", "", 2, meUid),
        )
        fun list(id: String, title: String, by: String, due: Long?, st: ListStatus, br: List<String>, notes: String = "") =
            ShoppingList(id, WS, title, "", notes, by, t - day, due, st, false, br, t)
        lists.value = listOf(
            list("L1", "قائمة مشتريات الغد", meUid, t + day, ListStatus.OPEN, listOf("b1", "b2", "b3"), "يرجى إحضار جميع السلع المطلوبة."),
            list("L2", "طلبية عاجلة", "demo_karim", t, ListStatus.IN_PROGRESS, listOf("b3")),
            list("L3", "نواقص نهاية الأسبوع", "demo_buyer", t + 3 * day, ListStatus.OPEN, listOf("b2")),
        )
        var n = 0
        fun item(list: String, name: String, qty: Double, unit: String, br: String, st: ItemStatus = ItemStatus.NOT_ORDERED,
                 rec: Double = 0.0, pr: Priority = Priority.NORMAL, by: String = meUid) =
            Item("i${n++}", WS, list, name, "", qty, unit, br, "", pr, st, rec, by, t - day + n, null, t, null, null)
        items.value = listOf(
            item("L1", "ماء معدني", 20.0, "حبة", "b1", ItemStatus.PARTIAL, 12.0),
            item("L1", "عصير", 12.0, "حبة", "b1", ItemStatus.RECEIVED, 12.0),
            item("L1", "مشروبات غازية", 10.0, "حبة", "b1"),
            item("L1", "سكر", 10.0, "كيلوغرام", "b2", pr = Priority.URGENT),
            item("L1", "زيت", 5.0, "لتر", "b2", ItemStatus.ORDERED, pr = Priority.IMPORTANT),
            item("L1", "معكرونة", 15.0, "كيس", "b2", ItemStatus.UNAVAILABLE),
            item("L1", "جافيل", 6.0, "عبوة", "b3"),
            item("L1", "صابون", 10.0, "قطعة", "b3", ItemStatus.PREPARING),
            item("L2", "أكياس نفايات", 2.0, "حزمة", "b3", by = "demo_karim"),
            item("L3", "حليب", 24.0, "لتر", "b2", by = "demo_buyer"),
        )
        activity.value = mapOf(
            WS to listOf(
                Activity(newId(), "demo_karim", "karim_01", "item_status_changed", "item", "i0", "ماء معدني", "L1",
                    mapOf("status" to "ordered"), mapOf("status" to "partial", "receivedQuantity" to 12.0), t - 2 * 60_000),
                Activity(newId(), "demo_buyer", "purchases", "list_created", "list", "L3", "نواقص نهاية الأسبوع", "L3", null, null, t - 3_600_000),
                Activity(newId(), "demo_buyer", "purchases", "invite_accepted", "member", "demo_buyer", "purchases", null, null, null, t - 9 * day),
            ),
        )
        notifications.value = listOf(
            AppNotification("n1", "itemStatusChanged", "تحديث حالة", "@karim_01 أحضر 12 من «ماء معدني»", WS, "L1", false, t - 2 * 60_000),
            AppNotification("n2", "listCreated", "قائمة جديدة", "@purchases أنشأ «نواقص نهاية الأسبوع»", WS, "L3", false, t - 3_600_000),
        )
    }

    companion object {
        const val WS = "demo_ws"
        const val WS2 = "demo_ws2"
        const val WS_DELIVERY = "demo_delivery"
    }
}

// ── Auth ─────────────────────────────────────────────────────────────────────

@Singleton
class DemoAuthRepository @Inject constructor(private val s: DemoStore) : AuthRepository {
    private val _state = MutableStateFlow(compute())
    override val authState: StateFlow<AuthState> = _state
    override val currentUid: String? get() = if (s.signedIn) s.meUid else null

    private fun compute(): AuthState = when {
        !s.signedIn -> AuthState.SignedOut
        s.username == null -> AuthState.NeedsUsername(s.meUid)
        else -> AuthState.Ready(UserProfile(s.meUid, "demo@jeeb.local", s.displayName.value, null, s.username, s.notificationPrefs.value))
    }
    private fun refresh() { s.ensureMe(); _state.value = compute() }

    override suspend fun signInWithGoogleIdToken(idToken: String) { s.signedIn = true; refresh() }

    override suspend fun checkUsername(username: String): Pair<Boolean, String> {
        UsernameValidator.validate(username)?.let { return false to it.messageAr }
        val taken = s.members.value.values.flatten().any { it.uid != s.meUid && it.username.equals(username, ignoreCase = true) }
        return if (taken) false to "هذا الاسم مستخدم بالفعل" else true to "الاسم متاح"
    }

    override suspend fun claimUsername(username: String) {
        val (ok, msg) = checkUsername(username)
        if (!ok) throw DemoError(msg)
        s.username = username.trim().lowercase()
        refresh()
    }

    override suspend fun updateNotificationPrefs(prefs: NotificationPrefs) { s.notificationPrefs.value = prefs; refresh() }
    override suspend fun updateDisplayName(name: String) { s.displayName.value = name.trim().take(60); refresh() }
    override suspend fun signOut() { s.signedIn = false; refresh() }
}

// ── Workspaces & members ─────────────────────────────────────────────────────

@Singleton
class DemoWorkspaceRepository @Inject constructor(private val s: DemoStore, private val prefs: SessionPreferences) : WorkspaceRepository {
    override val memberships: Flow<List<Membership>> = combine(s.members, s.workspaceNames) { m, names ->
        m.mapNotNull { (ws, list) -> list.firstOrNull { it.uid == s.meUid }?.let { Membership(ws, names[ws] ?: ws, it.role) } }
    }
    override val activeWorkspaceId: Flow<String?> = combine(prefs.activeWorkspaceId, memberships) { active, mine ->
        active?.takeIf { id -> mine.any { it.workspaceId == id } } ?: mine.firstOrNull()?.workspaceId
    }
    override suspend fun setActiveWorkspace(workspaceId: String) { prefs.setActiveWorkspace(workspaceId) }

    override suspend fun createWorkspace(name: String, kind: com.jeeb.app.domain.model.WorkspaceKind): String {
        val id = "ws_" + s.newId()
        s.workspaceNames.update { it + (id to name.trim().take(60)) }
        s.workspaceKinds.update { it + (id to kind) }
        s.members.update { it + (id to listOf(Member(s.meUid, s.myName(), s.displayName.value, null, Role.ADMIN, Permission.entries.toSet(), System.currentTimeMillis()))) }
        s.log(id, "workspace_created", "workspace", id, name)
        prefs.setActiveWorkspace(id)
        return id
    }

    override suspend fun renameWorkspace(workspaceId: String, name: String) {
        if (s.me(workspaceId)?.role != Role.ADMIN) throw DemoError("هذا الإجراء للمسؤول فقط")
        s.workspaceNames.update { it + (workspaceId to name.trim().take(60)) }
        s.log(workspaceId, "workspace_renamed", "workspace", workspaceId, name)
    }

    override fun members(workspaceId: String): Flow<List<Member>> = s.members.map { it[workspaceId].orEmpty() }
    override fun me(workspaceId: String): Flow<Member?> = s.members.map { m -> m[workspaceId]?.firstOrNull { it.uid == s.meUid } }

    private fun adminCount(ws: String) = s.members.value[ws].orEmpty().count { it.role == Role.ADMIN }

    override suspend fun updateMember(workspaceId: String, uid: String, role: Role, permissions: Set<Permission>) {
        if (s.me(workspaceId)?.role != Role.ADMIN) throw DemoError("هذا الإجراء للمسؤول فقط")
        val target = s.members.value[workspaceId]?.firstOrNull { it.uid == uid } ?: return
        if (target.role == Role.ADMIN && role != Role.ADMIN && adminCount(workspaceId) <= 1) throw DemoError("لا يمكن إزالة آخر مسؤول")
        s.members.update { all -> all + (workspaceId to all[workspaceId].orEmpty().map { if (it.uid == uid) it.copy(role = role, permissions = permissions) else it }) }
        s.log(workspaceId, "member_role_changed", "member", uid, target.username, prev = mapOf("role" to target.role.wire), new = mapOf("role" to role.wire))
    }

    override suspend fun removeMember(workspaceId: String, uid: String) {
        if (s.me(workspaceId)?.role != Role.ADMIN) throw DemoError("هذا الإجراء للمسؤول فقط")
        val target = s.members.value[workspaceId]?.firstOrNull { it.uid == uid } ?: return
        if (target.role == Role.ADMIN && adminCount(workspaceId) <= 1) throw DemoError("لا يمكن إزالة آخر مسؤول")
        s.members.update { all -> all + (workspaceId to all[workspaceId].orEmpty().filter { it.uid != uid }) }
        s.log(workspaceId, "member_removed", "member", uid, target.username)
    }

    override suspend fun leaveWorkspace(workspaceId: String) {
        val me = s.me(workspaceId) ?: return
        if (me.role == Role.ADMIN && adminCount(workspaceId) <= 1) throw DemoError("أنت آخر مسؤول؛ عيّن مسؤولاً آخر قبل المغادرة")
        s.members.update { all -> all + (workspaceId to all[workspaceId].orEmpty().filter { it.uid != s.meUid }) }
        s.log(workspaceId, "member_left", "member", s.meUid, s.myName())
    }

    private val knownUsers = mapOf("samir_truck" to "demo_samir", "yahia_dz" to "demo_yahia", "rachid_van" to "demo_rachid",
        "karim_01" to "demo_karim", "purchases" to "demo_buyer", "omar_driver" to "demo_omar", "amine_dz" to "demo_amine")

    override suspend fun inviteByUsername(workspaceId: String, username: String, role: Role): String {
        if (s.me(workspaceId)?.role != Role.ADMIN) throw DemoError("هذا الإجراء للمسؤول فقط")
        val name = username.trim().removePrefix("@").lowercase()
        if (name.isBlank()) throw DemoError("اكتب اسم المستخدم")
        if (name == s.username?.lowercase()) throw DemoError("لا يمكنك دعوة نفسك")
        val uid = knownUsers[name] ?: throw DemoError("لا يوجد مستخدم بهذا الاسم: @$name (جرّب omar_driver)")
        if (s.members.value[workspaceId].orEmpty().any { it.uid == uid }) throw DemoError("@$name عضو في الفريق بالفعل")
        val inv = com.jeeb.app.domain.model.WorkspaceInvite(workspaceId, s.workspaceNames.value[workspaceId].orEmpty(),
            s.workspaceKinds.value[workspaceId] ?: com.jeeb.app.domain.model.WorkspaceKind.SHOP, role, s.myName(), System.currentTimeMillis(), uid, name)
        s.sentInvites.update { m -> m + (workspaceId to (listOf(inv) + m[workspaceId].orEmpty().filter { it.inviteeUid != uid })) }
        s.log(workspaceId, "invite_sent", "invitation", uid, name)
        return name
    }

    override fun sentInvites(workspaceId: String): Flow<List<com.jeeb.app.domain.model.WorkspaceInvite>> = s.sentInvites.map { it[workspaceId].orEmpty() }

    override suspend fun cancelInvite(workspaceId: String, inviteeUid: String) {
        s.sentInvites.update { m -> m + (workspaceId to m[workspaceId].orEmpty().filter { it.inviteeUid != inviteeUid }) }
    }

    override val myInvites: Flow<List<com.jeeb.app.domain.model.WorkspaceInvite>> = s.myInvites

    override suspend fun acceptInvite(workspaceId: String) {
        val inv = s.myInvites.value.firstOrNull { it.workspaceId == workspaceId } ?: throw DemoError("الدعوة لم تعد موجودة")
        s.myInvites.update { l -> l.filter { it.workspaceId != workspaceId } }
        s.workspaceNames.update { it + (workspaceId to inv.workspaceName) }
        s.workspaceKinds.update { it + (workspaceId to inv.kind) }
        s.members.update { it + (workspaceId to (listOf(Member(s.meUid, s.myName(), s.displayName.value, null, inv.role,
            if (inv.role == Role.ADMIN) Permission.entries.toSet() else Permission.memberDefaults, System.currentTimeMillis())) +
            it[workspaceId].orEmpty().filter { m -> m.uid != s.meUid })) }
        s.log(workspaceId, "invite_accepted", "member", s.meUid, s.myName())
        prefs.setActiveWorkspace(workspaceId)
    }

    override suspend fun declineInvite(workspaceId: String) {
        s.myInvites.update { l -> l.filter { it.workspaceId != workspaceId } }
    }
}

// ── Delivery customers ───────────────────────────────────────────────────────

@Singleton
class DemoCustomerRepository @Inject constructor(private val s: DemoStore, private val plans: DemoPlanRepository) : com.jeeb.app.domain.repository.CustomerRepository {
    override fun customers(workspaceId: String): Flow<List<com.jeeb.app.domain.model.Customer>> =
        s.customers.map { l -> l.filter { it.workspaceId == workspaceId }.sortedBy { it.name } }
    override fun customer(workspaceId: String, id: String): Flow<com.jeeb.app.domain.model.Customer?> =
        s.customers.map { l -> l.firstOrNull { it.id == id } }

    private fun check(ws: String, d: com.jeeb.app.domain.model.CustomerDraft) {
        s.me(ws) ?: throw DemoError("لست عضواً في هذه الشركة")
        if (!plans.current(ws).deliveryActive()) throw DemoError("فعّل حساب الشركة أولاً لإضافة الزبائن")
        com.jeeb.app.domain.model.CustomerDraft.problem(d)?.let { throw DemoError(it) }
    }

    override suspend fun create(workspaceId: String, draft: com.jeeb.app.domain.model.CustomerDraft): String {
        check(workspaceId, draft)
        val id = s.newId(); val t = System.currentTimeMillis()
        s.customers.update { it + com.jeeb.app.domain.model.Customer(id, workspaceId, draft.name.trim(), draft.phone.trim(), draft.address.trim(),
            draft.notes.trim(), draft.lat, draft.lng, s.meUid, s.myName(), t, t) }
        s.log(workspaceId, "customer_created", "customer", id, draft.name)
        return id
    }

    override suspend fun update(workspaceId: String, id: String, draft: com.jeeb.app.domain.model.CustomerDraft) {
        check(workspaceId, draft)
        s.customers.update { l -> l.map { if (it.id == id) it.copy(name = draft.name.trim(), phone = draft.phone.trim(), address = draft.address.trim(),
            notes = draft.notes.trim(), lat = draft.lat, lng = draft.lng, updatedAt = System.currentTimeMillis()) else it } }
    }

    override suspend fun delete(workspaceId: String, id: String) {
        val c = s.customers.value.firstOrNull { it.id == id } ?: return
        if (c.createdBy != s.meUid && s.me(workspaceId)?.role != Role.ADMIN) throw DemoError("يحذف الزبون من أضافه أو المسؤول فقط")
        s.customers.update { l -> l.filter { it.id != id } }
    }
}

// ── Invitations ──────────────────────────────────────────────────────────────

@Singleton
class DemoInvitationRepository @Inject constructor(private val s: DemoStore, private val prefs: SessionPreferences) : InvitationRepository {
    private val rnd = SecureRandom()
    private val tokens = mutableMapOf<String, Pair<String, String>>() // token -> (ws, inviteId)

    override fun invitations(workspaceId: String): Flow<List<Invitation>> = s.invitations.map { it[workspaceId].orEmpty() }

    override suspend fun create(workspaceId: String, role: Role, permissions: Set<Permission>, expiresInHours: Int?, maxUses: Int?): CreatedInvitation {
        if (s.me(workspaceId)?.role != Role.ADMIN) throw DemoError("هذا الإجراء للمسؤول فقط")
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789_-"
        val token = (1..32).map { alphabet[rnd.nextInt(alphabet.length)] }.joinToString("")
        val id = s.newId()
        val now = System.currentTimeMillis()
        val expires = expiresInHours?.let { now + it * 3_600_000L }
        val inv = Invitation(id, role, permissions, s.myName(), now, expires, maxUses, 0, "active", token.takeLast(4))
        s.invitations.update { it + (workspaceId to (listOf(inv) + it[workspaceId].orEmpty())) }
        tokens[token] = workspaceId to id
        s.log(workspaceId, "invite_created", "invitation", id, null)
        return CreatedInvitation(id, token, InvitationRepositoryImpl.inviteLink(token), expires, maxUses)
    }

    override suspend fun revoke(workspaceId: String, inviteId: String) {
        s.invitations.update { all -> all + (workspaceId to all[workspaceId].orEmpty().map { if (it.id == inviteId) it.copy(status = "revoked") else it }) }
        s.log(workspaceId, "invite_revoked", "invitation", inviteId, null)
    }

    /** In demo mode any well-formed token opens a sample team, so the join flow can be tried. */
    override suspend fun preview(token: String): InvitePreview {
        val (ws, _) = tokens[token] ?: (DemoStore.WS2 to "")
        val name = s.workspaceNames.value[ws] ?: "فرع الحي الجديد (تجريبي)"
        val already = s.me(ws) != null
        return InvitePreview(ws, name, "ahmed_store", Role.MEMBER, Permission.memberDefaults, valid = !already, problem = if (already) "أنت عضو بالفعل" else null, alreadyMember = already)
    }

    override suspend fun accept(token: String): String {
        val p = preview(token)
        if (p.alreadyMember) throw DemoError("أنت عضو بالفعل في هذه المساحة")
        if (p.workspaceId == DemoStore.WS2 && DemoStore.WS2 !in s.workspaceNames.value) {
            s.workspaceNames.update { it + (DemoStore.WS2 to p.workspaceName) }
            s.branches.update { it + Branch(s.newId(), DemoStore.WS2, "الفرع الرئيسي", "", 0, "demo_owner") }
            s.members.update { it + (DemoStore.WS2 to listOf(Member("demo_owner", "ahmed_store", "أحمد", null, Role.ADMIN, Permission.entries.toSet(), System.currentTimeMillis()))) }
        }
        s.members.update { all ->
            all + (p.workspaceId to (all[p.workspaceId].orEmpty() + Member(s.meUid, s.myName(), s.displayName.value, null, p.role, p.permissions, System.currentTimeMillis())))
        }
        s.log(p.workspaceId, "invite_accepted", "member", s.meUid, s.myName())
        prefs.setActiveWorkspace(p.workspaceId)
        return p.workspaceId
    }

    override val pendingToken: Flow<String?> = prefs.pendingInviteToken
    override suspend fun setPendingToken(token: String?) { prefs.setPendingInviteToken(token) }
}

// ── Branches ─────────────────────────────────────────────────────────────────

@Singleton
class DemoBranchRepository @Inject constructor(private val s: DemoStore) : BranchRepository {
    override fun branches(workspaceId: String): Flow<List<Branch>> = s.branches.map { l -> l.filter { it.workspaceId == workspaceId }.sortedBy { it.order } }

    override suspend fun create(workspaceId: String, name: String, description: String): String {
        s.require(workspaceId, Permission.MANAGE_BRANCHES)
        val id = s.newId()
        val order = (s.branches.value.filter { it.workspaceId == workspaceId }.maxOfOrNull { it.order } ?: -1) + 1
        s.branches.update { it + Branch(id, workspaceId, name.trim().take(60), description.trim().take(300), order, s.meUid) }
        s.log(workspaceId, "branch_created", "branch", id, name.trim())
        return id
    }

    override suspend fun update(workspaceId: String, branchId: String, name: String, description: String) {
        s.require(workspaceId, Permission.MANAGE_BRANCHES)
        s.branches.update { l -> l.map { if (it.id == branchId) it.copy(name = name.trim().take(60), description = description.trim().take(300)) else it } }
        s.log(workspaceId, "branch_updated", "branch", branchId, name.trim())
    }

    override suspend fun delete(workspaceId: String, branchId: String) {
        s.require(workspaceId, Permission.MANAGE_BRANCHES)
        val b = s.branches.value.firstOrNull { it.id == branchId } ?: return
        s.branches.update { l -> l.filter { it.id != branchId } }
        s.lists.update { l -> l.map { it.copy(branchIds = it.branchIds - branchId) } }
        s.log(workspaceId, "branch_deleted", "branch", branchId, b.name)
    }

    override suspend fun reorder(workspaceId: String, orderedIds: List<String>) {
        s.require(workspaceId, Permission.MANAGE_BRANCHES)
        s.branches.update { l -> l.map { b -> orderedIds.indexOf(b.id).takeIf { it >= 0 }?.let { b.copy(order = it) } ?: b } }
    }
}

// ── Lists ────────────────────────────────────────────────────────────────────

@Singleton
class DemoListRepository @Inject constructor(private val s: DemoStore) : ListRepository {
    override fun activeLists(workspaceId: String): Flow<List<ShoppingList>> =
        s.lists.map { l -> l.filter { it.workspaceId == workspaceId && !it.archived }.sortedByDescending { it.updatedAt } }

    override fun list(workspaceId: String, listId: String): Flow<ShoppingList?> = s.lists.map { l -> l.firstOrNull { it.id == listId } }

    override suspend fun loadArchivedPage(workspaceId: String, pageSize: Int, after: Long?): List<ShoppingList> =
        s.lists.value.filter { it.workspaceId == workspaceId && it.archived && (after == null || it.updatedAt < after) }
            .sortedByDescending { it.updatedAt }.take(pageSize)

    private fun canEdit(ws: String, l: ShoppingList) {
        if (l.createdBy != s.meUid) s.require(ws, Permission.EDIT_LISTS)
    }

    override suspend fun create(workspaceId: String, draft: ListDraft): String {
        s.require(workspaceId, Permission.CREATE_LISTS)
        val id = s.newId(); val now = System.currentTimeMillis()
        s.lists.update {
            it + ShoppingList(id, workspaceId, draft.title.trim(), draft.description.trim(), draft.notes.trim(), s.meUid, now,
                draft.requiredDate, ListStatus.OPEN, false, draft.branchIds, now)
        }
        s.log(workspaceId, "list_created", "list", id, draft.title.trim(), id)
        return id
    }

    private fun edit(listId: String, block: (ShoppingList) -> ShoppingList) =
        s.lists.update { l -> l.map { if (it.id == listId) block(it).copy(updatedAt = System.currentTimeMillis()) else it } }

    override suspend fun update(workspaceId: String, listId: String, draft: ListDraft) {
        val l = s.lists.value.firstOrNull { it.id == listId } ?: return
        canEdit(workspaceId, l)
        edit(listId) { it.copy(title = draft.title.trim(), description = draft.description.trim(), notes = draft.notes.trim(), requiredDate = draft.requiredDate, branchIds = draft.branchIds) }
        s.log(workspaceId, "list_updated", "list", listId, draft.title.trim(), listId)
    }

    override suspend fun setStatus(workspaceId: String, listId: String, status: ListStatus) {
        val l = s.lists.value.firstOrNull { it.id == listId } ?: return
        canEdit(workspaceId, l)
        edit(listId) { it.copy(status = status) }
        s.log(workspaceId, if (status == ListStatus.COMPLETED) "list_completed" else "list_updated", "list", listId, l.title, listId,
            mapOf("status" to l.status.wire), mapOf("status" to status.wire))
    }

    override suspend fun setArchived(workspaceId: String, listId: String, archived: Boolean) {
        val l = s.lists.value.firstOrNull { it.id == listId } ?: return
        canEdit(workspaceId, l)
        edit(listId) { it.copy(archived = archived) }
        s.log(workspaceId, if (archived) "list_archived" else "list_unarchived", "list", listId, l.title, listId)
    }

    override suspend fun delete(workspaceId: String, listId: String) {
        val l = s.lists.value.firstOrNull { it.id == listId } ?: return
        canEdit(workspaceId, l)
        s.lists.update { all -> all.filter { it.id != listId } }
        s.items.update { all -> all.filter { it.listId != listId } }
        s.log(workspaceId, "list_deleted", "list", listId, l.title)
    }
}

// ── Items ────────────────────────────────────────────────────────────────────

@Singleton
class DemoItemRepository @Inject constructor(private val s: DemoStore) : ItemRepository {
    override fun items(workspaceId: String, listId: String): Flow<List<Item>> =
        s.items.map { l -> l.filter { it.listId == listId }.sortedBy { it.createdAt } }

    override fun activeItems(workspaceId: String): Flow<List<Item>> = combine(s.items, s.lists) { items, lists ->
        val active = lists.filter { it.workspaceId == workspaceId && !it.archived }.map { it.id }.toSet()
        items.filter { it.listId in active }
    }

    override suspend fun refreshList(workspaceId: String, listId: String) = Unit

    private fun touchList(listId: String) =
        s.lists.update { l -> l.map { if (it.id == listId) it.copy(updatedAt = System.currentTimeMillis()) else it } }

    private fun edit(itemId: String, block: (Item) -> Item) {
        val now = System.currentTimeMillis()
        s.items.update { l -> l.map { if (it.id == itemId) block(it).copy(updatedBy = s.meUid, updatedAt = now) else it } }
    }

    override suspend fun add(workspaceId: String, listId: String, draft: ItemDraft): String {
        s.require(workspaceId, Permission.ADD_ITEMS)
        val id = s.newId(); val now = System.currentTimeMillis()
        s.items.update {
            it + Item(id, workspaceId, listId, draft.name.trim(), draft.description.trim(), draft.quantity, draft.unit.trim(), draft.branchId,
                draft.notes.trim(), draft.priority, ItemStatus.NOT_ORDERED, 0.0, s.meUid, now, s.meUid, now, null, null)
        }
        // A list automatically includes the branches of its items.
        s.lists.update { l -> l.map { if (it.id == listId && draft.branchId !in it.branchIds) it.copy(branchIds = it.branchIds + draft.branchId) else it } }
        touchList(listId)
        s.log(workspaceId, "item_added", "item", id, draft.name.trim(), listId)
        return id
    }

    override suspend fun update(workspaceId: String, listId: String, itemId: String, draft: ItemDraft) {
        val cur = s.items.value.firstOrNull { it.id == itemId } ?: return
        if (cur.createdBy != s.meUid) s.require(workspaceId, Permission.EDIT_ITEMS)
        edit(itemId) {
            val received = min(it.receivedQuantity, draft.quantity)
            it.copy(name = draft.name.trim(), description = draft.description.trim(), quantity = draft.quantity, unit = draft.unit.trim(),
                branchId = draft.branchId, notes = draft.notes.trim(), priority = draft.priority, receivedQuantity = received)
        }
        touchList(listId)
        val action = if (cur.quantity != draft.quantity) "item_quantity_changed" else "item_updated"
        s.log(workspaceId, action, "item", itemId, draft.name.trim(), listId, mapOf("quantity" to cur.quantity), mapOf("quantity" to draft.quantity))
    }

    override suspend fun setStatus(workspaceId: String, listId: String, itemId: String, status: ItemStatus, receivedQuantity: Double?) {
        s.require(workspaceId, Permission.UPDATE_STATUS)
        val cur = s.items.value.firstOrNull { it.id == itemId } ?: return
        val received = when {
            receivedQuantity != null -> max(0.0, min(receivedQuantity, cur.quantity))
            status == ItemStatus.RECEIVED -> cur.quantity
            else -> cur.receivedQuantity
        }
        val finalStatus = if (receivedQuantity != null) Quantities.statusForReceived(cur.quantity, received, status) else status
        val now = System.currentTimeMillis()
        edit(itemId) { it.copy(status = finalStatus, receivedQuantity = received, statusUpdatedBy = s.meUid, statusUpdatedAt = now) }
        touchList(listId)
        s.log(workspaceId, "item_status_changed", "item", itemId, cur.name, listId,
            mapOf("status" to cur.status.wire, "receivedQuantity" to cur.receivedQuantity),
            mapOf("status" to finalStatus.wire, "receivedQuantity" to received))
    }

    override suspend fun move(workspaceId: String, listId: String, itemId: String, branchId: String) {
        val cur = s.items.value.firstOrNull { it.id == itemId } ?: return
        if (cur.createdBy != s.meUid) s.require(workspaceId, Permission.EDIT_ITEMS)
        edit(itemId) { it.copy(branchId = branchId) }
        s.lists.update { l -> l.map { if (it.id == listId && branchId !in it.branchIds) it.copy(branchIds = it.branchIds + branchId) else it } }
        touchList(listId)
        s.log(workspaceId, "item_updated", "item", itemId, cur.name, listId)
    }

    override suspend fun delete(workspaceId: String, listId: String, itemId: String) {
        val cur = s.items.value.firstOrNull { it.id == itemId } ?: return
        if (cur.createdBy != s.meUid) s.require(workspaceId, Permission.DELETE_ITEMS)
        s.items.update { l -> l.filter { it.id != itemId } }
        touchList(listId)
        s.log(workspaceId, "item_deleted", "item", itemId, cur.name, listId)
    }
}

// ── Activity, notifications, sync ────────────────────────────────────────────

@Singleton
class DemoActivityRepository @Inject constructor(private val s: DemoStore) : ActivityRepository {
    override fun recent(workspaceId: String, limit: Int): Flow<List<Activity>> = s.activity.map { it[workspaceId].orEmpty().take(limit) }
    override suspend fun loadPage(workspaceId: String, pageSize: Int, after: Long?): List<Activity> {
        s.require(workspaceId, Permission.VIEW_ACTIVITY)
        return s.activity.value[workspaceId].orEmpty().filter { after == null || it.createdAt < after }.take(pageSize)
    }
}

@Singleton
class DemoNotificationRepository @Inject constructor(private val s: DemoStore) : NotificationRepository {
    override fun notifications(): Flow<List<AppNotification>> = s.notifications
    override fun unreadCount(): Flow<Int> = s.notifications.map { l -> l.count { !it.read } }
    override suspend fun markRead(id: String) { s.notifications.update { l -> l.map { if (it.id == id) it.copy(read = true) else it } } }
    override suspend fun markAllRead() { s.notifications.update { l -> l.map { it.copy(read = true) } } }
    override suspend fun delete(id: String) { s.notifications.update { l -> l.filter { it.id != id } } }
    override suspend fun registerToken(token: String) = Unit
    override suspend fun testPush(delaySec: Int) = "النسخة التجريبية بلا خادم إشعارات"
}

@Singleton
class DemoSyncRepository @Inject constructor() : SyncRepository {
    override val state: StateFlow<SyncState> = MutableStateFlow(SyncState(online = true, pendingChanges = 0, lastError = null, syncing = false))
    override fun requestSync() = Unit
}
