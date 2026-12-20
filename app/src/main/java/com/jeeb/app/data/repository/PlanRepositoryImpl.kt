package com.jeeb.app.data.repository

import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.jeeb.app.BuildConfig
import com.jeeb.app.data.remote.FirestorePaths
import com.jeeb.app.data.remote.RemoteError
import com.jeeb.app.domain.model.BillingConfig
import com.jeeb.app.domain.model.BillingPeriod
import com.jeeb.app.domain.model.CodeKind
import com.jeeb.app.domain.model.PayMethod
import com.jeeb.app.domain.model.PlanTier
import com.jeeb.app.domain.model.Plans
import com.jeeb.app.domain.model.ReferralCodes
import com.jeeb.app.domain.model.WorkspacePlan
import com.jeeb.app.domain.repository.PlanRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.net.HttpURLConnection
import java.net.URL
import java.util.Date
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Plans on the free Spark plan: the plan fields of a workspace are written only by the billing
 * server (a Cloudflare Worker, after Chargily confirms a payment). The client may only start the
 * one-time free trial and attach a referral or partner code; security rules check both.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class PlanRepositoryImpl @Inject constructor(
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore,
    private val authUid: AuthUidProvider,
) : PlanRepository {

    override fun plan(workspaceId: String): Flow<WorkspacePlan> =
        firestore.document(FirestorePaths.workspace(workspaceId)).live { it.toPlan() }.distinctUntilChanged()

    override val config: Flow<BillingConfig> =
        authUid.uid.flatMapLatest { uid ->
            if (uid == null) flowOf(BillingConfig()) else firestore.document(CONFIG).live { it.toConfig() }
        }.distinctUntilChanged()

    override val trialAvailable: Flow<Boolean> =
        authUid.uid.flatMapLatest { uid ->
            if (uid == null) flowOf(false)
            else firestore.document(FirestorePaths.user(uid)).live { it.exists() && it.get("trialUsedAt") == null }
        }.distinctUntilChanged()

    override val paymentsAvailable: Boolean get() = BuildConfig.BILLING_URL.isNotBlank()

    override suspend fun startTrial(workspaceId: String) = guard {
        val uid = uid()
        val user = firestore.document(FirestorePaths.user(uid)).get().await()
        if (user.get("trialUsedAt") != null) throw RemoteError("استعملت التجربة المجانية من قبل", "FAILED_PRECONDITION")
        val ws = firestore.document(FirestorePaths.workspace(workspaceId)).get().await().toPlan()
        if (ws.effective() != PlanTier.FREE) throw RemoteError("مساحة العمل هذه مفعّلة بالفعل", "FAILED_PRECONDITION")
        if (ws.kind == com.jeeb.app.domain.model.WorkspaceKind.DELIVERY) throw RemoteError("التجربة المجانية للمحلات فقط", "FAILED_PRECONDITION")
        if (ws.trial || ws.paidOnce) throw RemoteError("مساحة العمل هذه استفادت من التجربة من قبل", "FAILED_PRECONDITION")
        firestore.batch().apply {
            update(firestore.document(FirestorePaths.workspace(workspaceId)), trialFields() + ("updatedAt" to FieldValue.serverTimestamp()))
            update(firestore.document(FirestorePaths.user(uid)), "trialUsedAt", FieldValue.serverTimestamp())
        }.commit().await()
        Unit
    }

    override suspend fun referralCode(workspaceId: String): String = guard {
        val uid = uid()
        val wsRef = firestore.document(FirestorePaths.workspace(workspaceId))
        wsRef.get().await().getString("referralCode")?.let { return@guard it }
        repeat(4) {
            val code = ReferralCodes.generate()
            val codeRef = firestore.document("$REFERRALS/$code")
            if (codeRef.get().await().exists()) return@repeat
            firestore.batch().apply {
                set(codeRef, mapOf("ws" to workspaceId, "createdBy" to uid, "createdAt" to FieldValue.serverTimestamp()))
                update(wsRef, mapOf("referralCode" to code, "updatedAt" to FieldValue.serverTimestamp()))
            }.commit().await()
            return@guard code
        }
        throw RemoteError("تعذّر إنشاء الرمز، حاول مجدداً", "ABORTED")
    }

    override suspend fun applyCode(workspaceId: String, code: String): CodeKind = guard {
        uid()
        val c = ReferralCodes.normalize(code)
        if (!ReferralCodes.PATTERN.matches(c)) throw RemoteError("الرمز غير صحيح", "INVALID_ARGUMENT")
        val wsRef = firestore.document(FirestorePaths.workspace(workspaceId))
        val plan = wsRef.get().await().toPlan()
        if (!plan.canEnterCode) throw RemoteError("لا يمكن إضافة رمز بعد أول دفع أو بعد إضافة رمز", "FAILED_PRECONDITION")
        val referral = firestore.document("$REFERRALS/$c").get().await()
        if (referral.exists()) {
            if (referral.getString("ws") == workspaceId) throw RemoteError("هذا رمز محلك أنت، شاركه مع محل آخر", "INVALID_ARGUMENT")
            wsRef.update(mapOf("referredBy" to c, "updatedAt" to FieldValue.serverTimestamp())).await()
            return@guard CodeKind.REFERRAL
        }
        val partner = firestore.document("$PARTNERS/$c").get().await()
        if (partner.exists() && partner.getBoolean("active") == true) {
            wsRef.update(mapOf("partnerCode" to c, "updatedAt" to FieldValue.serverTimestamp())).await()
            return@guard CodeKind.PARTNER
        }
        throw RemoteError("الرمز غير موجود", "NOT_FOUND")
    }

    override fun paymentRequests(workspaceId: String): Flow<List<com.jeeb.app.domain.model.PaymentRequest>> =
        authUid.uid.flatMapLatest { uid ->
            if (uid == null) flowOf(emptyList()) else callbackFlow {
                val reg = firestore.collection(REQUESTS).whereEqualTo("uid", uid).whereEqualTo("ws", workspaceId)
                    .addSnapshotListener { snap, err ->
                        if (err != null) { trySend(emptyList()); return@addSnapshotListener }
                        if (snap != null) trySend(snap.documents.map { d ->
                            com.jeeb.app.domain.model.PaymentRequest(
                                id = d.id,
                                tier = PlanTier.from(d.getString("plan")),
                                period = if (d.getString("period") == "month") BillingPeriod.MONTH else BillingPeriod.YEAR,
                                amount = (d.get("amount") as? Number)?.toInt() ?: 0,
                                reference = d.getString("reference").orEmpty(),
                                status = d.getString("status") ?: "pending",
                                createdAt = d.getTimestamp("createdAt")?.toDate()?.time ?: System.currentTimeMillis(),
                                note = d.getString("note"),
                            )
                        }.sortedByDescending { it.createdAt })
                    }
                awaitClose { reg.remove() }
            }
        }

    override suspend fun submitTransfer(workspaceId: String, tier: PlanTier, period: BillingPeriod, reference: String) = guard {
        val uid = uid()
        val ref = reference.trim()
        if (ref.length < 4) throw RemoteError("أدخل رقم العملية كما يظهر في بريدي موب", "INVALID_ARGUMENT")
        val user = firestore.document(FirestorePaths.user(uid)).get().await()
        val ws = firestore.document(FirestorePaths.workspace(workspaceId)).get().await()
        val config = firestore.document(CONFIG).get().await().toConfig()
        val amount = Plans.price(config, tier, period, ws.toPlan())
        firestore.collection(REQUESTS).document().set(mapOf(
            "ws" to workspaceId, "uid" to uid, "username" to user.getString("username"),
            "plan" to tier.wire, "period" to period.wire, "amount" to amount, "currency" to "dzd",
            "reference" to ref.take(60), "status" to "pending", "createdAt" to FieldValue.serverTimestamp(),
        )).await()
        Unit
    }

    override suspend fun checkout(workspaceId: String, tier: PlanTier, period: BillingPeriod, method: PayMethod): String = guard {
        if (!paymentsAvailable) throw RemoteError("الدفع غير مفعّل في هذه النسخة", "UNAVAILABLE")
        val user = auth.currentUser ?: throw RemoteError("سجّل الدخول أولاً", "UNAUTHENTICATED")
        val token = user.getIdToken(false).await().token ?: throw RemoteError("سجّل الدخول أولاً", "UNAUTHENTICATED")
        val body = buildJsonObject {
            put("ws", workspaceId); put("plan", tier.wire); put("period", period.wire); put("method", method.wire)
        }.toString()
        withContext(Dispatchers.IO) {
            val conn = (URL("${BuildConfig.BILLING_URL}/checkout").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000; readTimeout = 30_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", "Bearer $token")
            }
            try {
                conn.outputStream.use { it.write(body.toByteArray()) }
                val ok = conn.responseCode in 200..299
                val text = (if (ok) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
                val json = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull()
                if (!ok) throw RemoteError(json?.get("error")?.jsonPrimitive?.content ?: "تعذّر فتح صفحة الدفع، حاول مجدداً", "UNAVAILABLE")
                json?.get("url")?.jsonPrimitive?.content?.takeIf { it.startsWith("https://") }
                    ?: throw RemoteError("تعذّر فتح صفحة الدفع، حاول مجدداً", "UNAVAILABLE")
            } catch (e: java.io.IOException) {
                throw RemoteError("تحقق من الاتصال بالإنترنت", "UNAVAILABLE")
            } finally {
                conn.disconnect()
            }
        }
    }

    // ── helpers ─────────────────────────────────────────────────────────────
    private fun uid(): String = auth.currentUser?.uid ?: throw RemoteError("سجّل الدخول أولاً", "UNAUTHENTICATED")

    private suspend fun <T> guard(block: suspend () -> T): T = try {
        block()
    } catch (e: com.google.firebase.firestore.FirebaseFirestoreException) {
        throw RemoteError(
            if (e.code == com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED) "ليست لديك صلاحية لهذا (المسؤول فقط)"
            else "تحقق من الاتصال بالإنترنت وحاول مجدداً",
            e.code.name,
        )
    }

    private fun <T> com.google.firebase.firestore.DocumentReference.live(map: (DocumentSnapshot) -> T): Flow<T> = callbackFlow {
        val reg = addSnapshotListener { snap, err ->
            if (err != null) { close(); return@addSnapshotListener }
            if (snap != null) trySend(map(snap))
        }
        awaitClose { reg.remove() }
    }

    companion object {
        const val CONFIG = "config/billing"
        const val REFERRALS = "referralCodes"
        const val PARTNERS = "partners"
        const val REQUESTS = "paymentRequests"

        /** Fields written with a new workspace (or later) to start the 30-day Trader trial. */
        fun trialFields(now: Long = System.currentTimeMillis()): Map<String, Any> = mapOf(
            "plan" to PlanTier.TRADER.wire,
            "planUntil" to Timestamp(Date(now + Plans.TRIAL_DAYS * Plans.DAY_MS)),
            "trial" to true,
        )
    }
}

internal fun DocumentSnapshot.toPlan(): WorkspacePlan = WorkspacePlan(
    tier = PlanTier.from(getString("plan")),
    until = getTimestamp("planUntil")?.toDate()?.time,
    trial = getBoolean("trial") == true,
    paidOnce = getBoolean("paidOnce") == true,
    launchLocked = getBoolean("launchLocked") == true,
    referralCode = getString("referralCode"),
    referredBy = getString("referredBy"),
    partnerCode = getString("partnerCode"),
    gift = getBoolean("gift") == true,
    giftNote = getString("giftNote"),
    kind = com.jeeb.app.domain.model.WorkspaceKind.from(getString("kind")),
)

internal fun DocumentSnapshot.toConfig(): BillingConfig {
    if (!exists()) return BillingConfig()
    val d = BillingConfig()
    fun n(path: String): Int? = (get(path) as? Number)?.toInt()
    val prices = PlanTier.entries.filter { it != PlanTier.FREE }.associateWith { t ->
        BillingPeriod.entries.associateWith { p -> n("prices.${t.wire}.${p.wire}") ?: d.prices[t]!![p]!! }
    }
    return BillingConfig(
        prices = prices,
        launchPrice = n("launch.price") ?: d.launchPrice,
        launchTotal = n("launch.total") ?: d.launchTotal,
        launchUsed = n("launch.used") ?: d.launchUsed,
        partnerDiscountPct = n("partnerDiscountPct") ?: d.partnerDiscountPct,
        enabled = getBoolean("enabled") ?: true,
        salePctRaw = n("sale.pct") ?: 0,
        saleUntil = getTimestamp("sale.until")?.toDate()?.time,
        saleLabel = getString("sale.label")?.takeIf { it.isNotBlank() },
        promo = getString("promo")?.takeIf { it.isNotBlank() },
        pricesUsd = PlanTier.entries.filter { it != PlanTier.FREE }.associateWith { t ->
            BillingPeriod.entries.associateWith { p -> n("pricesUsd.${t.wire}.${p.wire}") ?: d.pricesUsd[t]!![p]!! }
        },
        usdEnabled = getBoolean("usdEnabled") == true,
        baridi = getString("baridi.rip")?.takeIf { it.isNotBlank() }?.let {
            com.jeeb.app.domain.model.BaridiInfo(getString("baridi.name").orEmpty(), it, getString("baridi.note")?.takeIf { n -> n.isNotBlank() })
        },
        whatsapp = com.jeeb.app.domain.model.Support.normalizePhone(getString("whatsapp")),
    )
}
