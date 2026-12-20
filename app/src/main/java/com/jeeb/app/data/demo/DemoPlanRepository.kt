package com.jeeb.app.data.demo

import com.jeeb.app.domain.model.BillingConfig
import com.jeeb.app.domain.model.BillingPeriod
import com.jeeb.app.domain.model.CodeKind
import com.jeeb.app.domain.model.PayMethod
import com.jeeb.app.domain.model.PlanTier
import com.jeeb.app.domain.model.Plans
import com.jeeb.app.domain.model.ReferralCodes
import com.jeeb.app.domain.model.WorkspacePlan
import com.jeeb.app.domain.repository.PlanRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/** Demo plans: the sample workspace starts on the free plan; nothing is charged. */
@Singleton
class DemoPlanRepository @Inject constructor(private val store: DemoStore) : PlanRepository {
    private val plans = MutableStateFlow<Map<String, WorkspacePlan>>(emptyMap())
    private val trialUsed = MutableStateFlow(false)
    private val _config = MutableStateFlow(BillingConfig(launchUsed = 37, baridi = com.jeeb.app.domain.model.BaridiInfo("صاحب التطبيق", "00799999000000000000", "اكتب اسم محلك في خانة الملاحظة")))
    private val requests = MutableStateFlow<List<com.jeeb.app.domain.model.PaymentRequest>>(emptyList())

    override fun paymentRequests(workspaceId: String): Flow<List<com.jeeb.app.domain.model.PaymentRequest>> = requests

    override suspend fun submitTransfer(workspaceId: String, tier: PlanTier, period: BillingPeriod, reference: String) {
        if (reference.trim().length < 4) throw DemoError("أدخل رقم العملية كما يظهر في بريدي موب")
        val amount = Plans.price(_config.value, tier, period, get(workspaceId))
        requests.value = listOf(com.jeeb.app.domain.model.PaymentRequest(
            java.util.UUID.randomUUID().toString(), tier, period, amount, reference.trim(), "pending", System.currentTimeMillis())) + requests.value
    }

    override fun plan(workspaceId: String): Flow<WorkspacePlan> =
        kotlinx.coroutines.flow.combine(plans, store.workspaceKinds) { _, _ -> current(workspaceId) }

    /** The sample delivery company runs on an active plan so its customers and map can be tried. */
    fun current(ws: String): WorkspacePlan {
        val kind = store.workspaceKinds.value[ws] ?: com.jeeb.app.domain.model.WorkspaceKind.SHOP
        val base = plans.value[ws] ?: if (ws == DemoStore.WS_DELIVERY)
            WorkspacePlan(tier = PlanTier.DELIVERY, until = System.currentTimeMillis() + 25 * Plans.DAY_MS, gift = true) else WorkspacePlan()
        return base.copy(kind = kind)
    }
    override val config: Flow<BillingConfig> = _config
    override val trialAvailable: Flow<Boolean> = trialUsed.map { !it }
    override val paymentsAvailable: Boolean = true

    private fun get(ws: String) = current(ws)
    private fun set(ws: String, p: WorkspacePlan) = plans.update { it + (ws to p) }

    override suspend fun startTrial(workspaceId: String) {
        if (trialUsed.value) throw DemoError("استعملت التجربة المجانية من قبل")
        if (get(workspaceId).kind == com.jeeb.app.domain.model.WorkspaceKind.DELIVERY) throw DemoError("التجربة المجانية للمحلات فقط")
        trialUsed.value = true
        set(workspaceId, get(workspaceId).copy(tier = PlanTier.TRADER, trial = true,
            until = System.currentTimeMillis() + Plans.TRIAL_DAYS * Plans.DAY_MS))
    }

    override suspend fun referralCode(workspaceId: String): String =
        get(workspaceId).referralCode ?: ReferralCodes.generate().also { set(workspaceId, get(workspaceId).copy(referralCode = it)) }

    override suspend fun applyCode(workspaceId: String, code: String): CodeKind {
        val c = ReferralCodes.normalize(code)
        val p = get(workspaceId)
        if (!p.canEnterCode) throw DemoError("لا يمكن إضافة رمز بعد أول دفع أو بعد إضافة رمز")
        if (c == p.referralCode) throw DemoError("هذا رمز محلك أنت، شاركه مع محل آخر")
        return when {
            c.startsWith("GROS") -> CodeKind.PARTNER.also { set(workspaceId, p.copy(partnerCode = c)) }
            ReferralCodes.PATTERN.matches(c) && c.length == 6 -> CodeKind.REFERRAL.also { set(workspaceId, p.copy(referredBy = c)) }
            else -> throw DemoError("الرمز غير موجود")
        }
    }

    /** Demo: "pays" instantly and returns a page that explains it. */
    override suspend fun checkout(workspaceId: String, tier: PlanTier, period: BillingPeriod, method: PayMethod): String {
        val p = get(workspaceId)
        val now = System.currentTimeMillis()
        val base = if (p.tier == tier && (p.until ?: 0) > now) p.until!! else now
        val days = if (period == BillingPeriod.YEAR) 365 else 30
        val bonus = if (!p.paidOnce && p.referredBy != null) Plans.REFERRAL_BONUS_DAYS else 0
        val launch = Plans.launchApplies(_config.value, tier, period, p)
        if (launch && !p.launchLocked) _config.update { it.copy(launchUsed = it.launchUsed + 1) }
        set(workspaceId, p.copy(tier = tier, trial = false, paidOnce = true, launchLocked = p.launchLocked || launch,
            until = base + (days + bonus) * Plans.DAY_MS))
        return DEMO_URL
    }

    companion object { const val DEMO_URL = "https://jeeb-app.web.app/paid.html?demo=1" }
}
