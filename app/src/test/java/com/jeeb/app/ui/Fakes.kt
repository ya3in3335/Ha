package com.jeeb.app.ui

import com.jeeb.app.domain.TestData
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
import com.jeeb.app.domain.model.Role
import com.jeeb.app.domain.model.ShoppingList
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
import com.jeeb.app.domain.repository.WorkspaceRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/** In-memory fakes for rendering real screens in tests (TEST DATA ONLY). */
object Fake {
    val now = System.currentTimeMillis()
    val members = listOf(
        Member("u1", "ahmed_store", "أحمد", null, Role.ADMIN, Permission.entries.toSet(), now),
        Member("u2", "karim_01", "كريم", null, Role.MEMBER, Permission.memberDefaults, now),
        Member("u3", "purchases", "مسؤول المشتريات", null, Role.MEMBER, Permission.memberDefaults + Permission.EDIT_ITEMS, now),
    )
    val lists = MutableStateFlow(
        listOf(
            TestData.list().copy(requiredDate = now + 86_400_000, updatedAt = now, title = "قائمة مشتريات الغد"),
            ShoppingList("L2", "ws", "طلبية عاجلة", "", "", "u2", now, now, ListStatus.IN_PROGRESS, false, listOf("b3"), now - 1000),
            ShoppingList("L3", "ws", "نواقص نهاية الأسبوع", "", "", "u3", now, now + 3 * 86_400_000, ListStatus.OPEN, false, listOf("b2"), now - 2000),
        ),
    )
    val items = MutableStateFlow(
        TestData.specItems.mapIndexed { i, it ->
            when (i) {
                0 -> it.copy(status = ItemStatus.PARTIAL, receivedQuantity = 12.0, statusUpdatedBy = "u2", statusUpdatedAt = now)
                1 -> it.copy(status = ItemStatus.RECEIVED, receivedQuantity = 12.0)
                4 -> it.copy(priority = Priority.URGENT)
                5 -> it.copy(status = ItemStatus.UNAVAILABLE)
                7 -> it.copy(status = ItemStatus.ORDERED, priority = Priority.IMPORTANT)
                else -> it
            }
        } + listOf(
            TestData.item("x1", "أكياس نفايات", 2.0, "حزمة", "b3").copy(listId = "L2"),
            TestData.item("x2", "حليب", 24.0, "لتر", "b2").copy(listId = "L3"),
        ),
    )
    val branches = MutableStateFlow(TestData.branches)
}

class FakeWorkspaces(meUid: String = "u1") : WorkspaceRepository {
    override val memberships = flowOf(listOf(Membership("ws", "محل المواد الغذائية", Role.ADMIN), Membership("ws2", "فرع الحي الجديد", Role.MEMBER)))
    override val activeWorkspaceId: Flow<String?> = flowOf("ws")
    private val me = Fake.members.first { it.uid == meUid }
    override suspend fun setActiveWorkspace(workspaceId: String) {}
    override suspend fun createWorkspace(name: String, kind: com.jeeb.app.domain.model.WorkspaceKind) = "ws"
    val invites = MutableStateFlow<List<com.jeeb.app.domain.model.WorkspaceInvite>>(emptyList())
    val sent = MutableStateFlow<List<com.jeeb.app.domain.model.WorkspaceInvite>>(emptyList())
    override suspend fun inviteByUsername(workspaceId: String, username: String, role: Role) = username
    override fun sentInvites(workspaceId: String): Flow<List<com.jeeb.app.domain.model.WorkspaceInvite>> = sent
    override suspend fun cancelInvite(workspaceId: String, inviteeUid: String) {}
    override val myInvites: Flow<List<com.jeeb.app.domain.model.WorkspaceInvite>> = invites
    override suspend fun acceptInvite(workspaceId: String) {}
    override suspend fun declineInvite(workspaceId: String) {}
    override suspend fun renameWorkspace(workspaceId: String, name: String) {}
    override fun members(workspaceId: String) = flowOf(Fake.members)
    override fun me(workspaceId: String): Flow<Member?> = flowOf(me)
    override suspend fun updateMember(workspaceId: String, uid: String, role: Role, permissions: Set<Permission>) {}
    override suspend fun removeMember(workspaceId: String, uid: String) {}
    override suspend fun leaveWorkspace(workspaceId: String) {}
}

class FakeLists : ListRepository {
    override fun activeLists(workspaceId: String) = Fake.lists
    override fun list(workspaceId: String, listId: String) = Fake.lists.map { l -> l.firstOrNull { it.id == listId } }
    override suspend fun loadArchivedPage(workspaceId: String, pageSize: Int, after: Long?) = emptyList<ShoppingList>()
    override suspend fun create(workspaceId: String, draft: ListDraft) = "L9"
    override suspend fun update(workspaceId: String, listId: String, draft: ListDraft) {}
    override suspend fun setStatus(workspaceId: String, listId: String, status: ListStatus) {}
    override suspend fun setArchived(workspaceId: String, listId: String, archived: Boolean) {}
    override suspend fun delete(workspaceId: String, listId: String) {}
}

class FakeItems : ItemRepository {
    override fun items(workspaceId: String, listId: String) = Fake.items.map { l -> l.filter { it.listId == listId } }
    override fun activeItems(workspaceId: String): Flow<List<Item>> = Fake.items
    override suspend fun refreshList(workspaceId: String, listId: String) {}
    override suspend fun add(workspaceId: String, listId: String, draft: ItemDraft) = "i9"
    override suspend fun update(workspaceId: String, listId: String, itemId: String, draft: ItemDraft) {}
    override suspend fun setStatus(workspaceId: String, listId: String, itemId: String, status: ItemStatus, receivedQuantity: Double?) {}
    override suspend fun move(workspaceId: String, listId: String, itemId: String, branchId: String) {}
    override suspend fun delete(workspaceId: String, listId: String, itemId: String) {}
}

class FakeBranches : BranchRepository {
    override fun branches(workspaceId: String): Flow<List<Branch>> = Fake.branches.map { it.sortedBy { b -> b.order } }
    override suspend fun create(workspaceId: String, name: String, description: String) = "b9"
    override suspend fun update(workspaceId: String, branchId: String, name: String, description: String) {}
    override suspend fun delete(workspaceId: String, branchId: String) {}
    override suspend fun reorder(workspaceId: String, orderedIds: List<String>) {}
}

class FakeActivity : ActivityRepository {
    private val items = listOf(
        Activity("a1", "u2", "karim_01", "item_status_changed", "item", "i1", "ماء معدني", "L1", mapOf("status" to "ordered"), mapOf("status" to "partial", "receivedQuantity" to 12.0), Fake.now - 120_000),
        Activity("a2", "u1", "ahmed_store", "list_created", "list", "L1", "قائمة مشتريات الغد", "L1", null, null, Fake.now - 3_600_000),
        Activity("a3", "u3", "purchases", "invite_accepted", "member", "u3", "purchases", null, null, null, Fake.now - 7_200_000),
    )
    override fun recent(workspaceId: String, limit: Int) = flowOf(items)
    override suspend fun loadPage(workspaceId: String, pageSize: Int, after: Long?) = if (after == null) items else emptyList()
}

class FakeNotifications : NotificationRepository {
    override fun notifications() = flowOf(listOf(AppNotification("n1", "itemAdded", "سلعة جديدة", "أضيفت «حليب» إلى «نواقص نهاية الأسبوع»", "ws", "L3", false, Fake.now)))
    override fun unreadCount() = flowOf(3)
    override suspend fun markRead(id: String) {}
    override suspend fun markAllRead() {}
    override suspend fun delete(id: String) {}
    override suspend fun registerToken(token: String) {}
    override suspend fun testPush(delaySec: Int) = ""
}

class FakeInvitations : InvitationRepository {
    override fun invitations(workspaceId: String) = flowOf(
        listOf(
            Invitation("inv1", Role.MEMBER, Permission.memberDefaults, "ahmed_store", Fake.now - 3_600_000, Fake.now + 6 * 86_400_000, 1, 0, "active", "x7Qa"),
            Invitation("inv2", Role.MEMBER, Permission.memberDefaults, "ahmed_store", Fake.now - 86_400_000 * 3, null, 5, 5, "exhausted", "k2Lm"),
        ),
    )
    override suspend fun create(workspaceId: String, role: Role, permissions: Set<Permission>, expiresInHours: Int?, maxUses: Int?) =
        CreatedInvitation("inv3", "tok", "https://jeeb-app.web.app/invite/tok", null, null)
    override suspend fun revoke(workspaceId: String, inviteId: String) {}
    override suspend fun preview(token: String) = InvitePreview("ws", "محل المواد الغذائية", "ahmed_store", Role.MEMBER, Permission.memberDefaults, true, null, false)
    override suspend fun accept(token: String) = "ws"
    override val pendingToken: Flow<String?> = flowOf(null)
    override suspend fun setPendingToken(token: String?) {}
}

class FakeAuth : AuthRepository {
    override val authState: StateFlow<AuthState> = MutableStateFlow(AuthState.Ready(UserProfile("u1", "a@x.com", "أحمد", null, "ahmed_store", NotificationPrefs())))
    override val currentUid = "u1"
    override suspend fun signInWithGoogleIdToken(idToken: String) {}
    override suspend fun checkUsername(username: String) = true to "الاسم متاح"
    override suspend fun claimUsername(username: String) {}
    override suspend fun updateNotificationPrefs(prefs: NotificationPrefs) {}
    override suspend fun updateDisplayName(name: String) {}
    override suspend fun signOut() {}
}

class FakePlans(
    plan: com.jeeb.app.domain.model.WorkspacePlan = com.jeeb.app.domain.model.WorkspacePlan(),
    private val trial: Boolean = true,
) : com.jeeb.app.domain.repository.PlanRepository {
    val state = MutableStateFlow(plan)
    override fun plan(workspaceId: String): Flow<com.jeeb.app.domain.model.WorkspacePlan> = state
    override val config = flowOf(com.jeeb.app.domain.model.BillingConfig(launchUsed = 37,
        baridi = com.jeeb.app.domain.model.BaridiInfo("صاحب التطبيق", "00799999000000000000"), whatsapp = "213555000000"))
    override val trialAvailable = flowOf(trial)
    override val paymentsAvailable = true
    override suspend fun startTrial(workspaceId: String) {}
    val requests = MutableStateFlow<List<com.jeeb.app.domain.model.PaymentRequest>>(emptyList())
    override fun paymentRequests(workspaceId: String): Flow<List<com.jeeb.app.domain.model.PaymentRequest>> = requests
    override suspend fun submitTransfer(workspaceId: String, tier: com.jeeb.app.domain.model.PlanTier, period: com.jeeb.app.domain.model.BillingPeriod, reference: String) {}
    override suspend fun referralCode(workspaceId: String) = "K7Q2MX"
    override suspend fun applyCode(workspaceId: String, code: String) = com.jeeb.app.domain.model.CodeKind.REFERRAL
    override suspend fun checkout(
        workspaceId: String, tier: com.jeeb.app.domain.model.PlanTier,
        period: com.jeeb.app.domain.model.BillingPeriod, method: com.jeeb.app.domain.model.PayMethod,
    ) = "https://pay.example/checkout"
}

fun fakeGuard(plans: FakePlans = FakePlans()) =
    com.jeeb.app.domain.usecase.PlanGuard(plans, FakeWorkspaces(), FakeBranches(), FakeLists())

class FakeCustomers : com.jeeb.app.domain.repository.CustomerRepository {
    private val t = System.currentTimeMillis()
    private fun c(id: String, name: String, phone: String, address: String, lat: Double?, lng: Double?, by: String, notes: String = "") =
        com.jeeb.app.domain.model.Customer(id, "ws", name, phone, address, notes, lat, lng, "u2", by, t - 86_400_000, t - id.hashCode().toLong().mod(9_000_000L))
    val state = MutableStateFlow(listOf(
        c("c1", "مطعم الياسمين", "0555 12 34 56", "حي النصر، باب الزوار", 36.72, 3.18, "karim_01", "يستلم قبل الساعة 10 صباحاً"),
        c("c2", "سوبيرات البركة", "0661 78 90 12", "شارع ديدوش مراد، الجزائر الوسطى", 36.76, 3.05, "purchases"),
        c("c3", "مخبزة الأمل", "0770 45 67 89", "بئر مراد رايس", 36.73, 3.04, "karim_01", "الباب الخلفي"),
        c("c4", "مقهى السلام", "0699 33 44 55", "الحراش", null, null, "karim_01"),
    ))
    override fun customers(workspaceId: String) = state
    override fun customer(workspaceId: String, id: String) = state.map { l -> l.firstOrNull { it.id == id } }
    override suspend fun create(workspaceId: String, draft: com.jeeb.app.domain.model.CustomerDraft) = "new"
    override suspend fun update(workspaceId: String, id: String, draft: com.jeeb.app.domain.model.CustomerDraft) {}
    override suspend fun delete(workspaceId: String, id: String) {}
}
