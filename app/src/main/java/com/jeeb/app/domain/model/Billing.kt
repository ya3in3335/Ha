package com.jeeb.app.domain.model

import kotlin.math.ceil
import kotlin.math.max

/** Subscription tiers. Wire values are stored on workspaces/{ws}.plan by the billing server. */
enum class PlanTier(val wire: String, val labelAr: String) {
    FREE("free", "مجاني"),
    TRADER("trader", "تاجر"),
    BUSINESS("business", "أعمال"),
    /** Delivery companies: customers with their exact location, the map, drivers invited by username. */
    DELIVERY("delivery", "شركة توصيل");

    companion object {
        fun from(wire: String?) = entries.firstOrNull { it.wire == wire } ?: FREE
    }
}

/** A shop (lists of goods) or a delivery company (also customers and the map). Set once, at creation. */
enum class WorkspaceKind(val wire: String, val labelAr: String) {
    SHOP("shop", "محل"),
    DELIVERY("delivery", "شركة توصيل");

    companion object {
        fun from(wire: String?) = entries.firstOrNull { it.wire == wire } ?: SHOP
    }
}

enum class BillingPeriod(val wire: String, val labelAr: String) {
    MONTH("month", "شهري"),
    YEAR("year", "سنوي");
}

/** DZD for shops in Algeria; USD (international cards) for shops abroad. USD amounts are in cents. */
enum class Currency(val wire: String) {
    DZD("dzd"),
    USD("usd");

    fun format(amount: Int): String = when (this) {
        DZD -> "$amount دج"
        USD -> if (amount % 100 == 0) "\$${amount / 100}" else "\$" + String.format(java.util.Locale.ROOT, "%.2f", amount / 100.0)
    }
}

enum class PayMethod(val wire: String, val labelAr: String, val currency: Currency, val online: Boolean) {
    EDAHABIA("edahabia", "البطاقة الذهبية", Currency.DZD, true),
    CIB("cib", "بطاقة CIB", Currency.DZD, true),
    /** Manual transfer, confirmed by the owner from the admin panel. */
    BARIDIMOB("baridimob", "تحويل بريدي موب / CCP", Currency.DZD, false),
    CARD_USD("paddle", "Visa / Mastercard (بالدولار)", Currency.USD, true);
}

enum class LimitKind(val labelAr: String, val unitAr: String) {
    MEMBERS("الأعضاء", "عضو"),
    BRANCHES("الفروع", "فرع"),
    OPEN_LISTS("القوائم المفتوحة", "قائمة مفتوحة");
}

/** Null = unlimited. */
data class PlanLimits(val members: Int?, val branches: Int?, val openLists: Int?) {
    fun of(kind: LimitKind): Int? = when (kind) {
        LimitKind.MEMBERS -> members
        LimitKind.BRANCHES -> branches
        LimitKind.OPEN_LISTS -> openLists
    }
}

object Plans {
    const val DAY_MS = 86_400_000L
    const val TRIAL_DAYS = 30
    const val REFERRAL_BONUS_DAYS = 30

    fun limits(tier: PlanTier): PlanLimits = when (tier) {
        PlanTier.FREE -> PlanLimits(members = 3, branches = 2, openLists = 5)
        PlanTier.TRADER -> PlanLimits(members = 10, branches = null, openLists = null)
        PlanTier.BUSINESS -> PlanLimits(members = null, branches = null, openLists = null)
        PlanTier.DELIVERY -> PlanLimits(members = null, branches = null, openLists = null)
    }

    /** The plans offered to a workspace: shops never see the delivery plan, companies only see it. */
    fun tiersFor(kind: WorkspaceKind): List<PlanTier> = when (kind) {
        WorkspaceKind.SHOP -> listOf(PlanTier.FREE, PlanTier.TRADER, PlanTier.BUSINESS)
        WorkspaceKind.DELIVERY -> listOf(PlanTier.FREE, PlanTier.DELIVERY)
    }

    /** What each tier gives, for the plan cards (only features that exist in the app). */
    fun featuresAr(tier: PlanTier): List<String> = when (tier) {
        PlanTier.FREE -> listOf("حتى 3 أعضاء", "فرعين", "5 قوائم مفتوحة في نفس الوقت", "المزامنة والعمل بدون إنترنت")
        PlanTier.TRADER -> listOf("حتى 10 أعضاء", "فروع بلا حدود", "قوائم بلا حدود", "سجل النشاط كامل", "كل ميزات المجاني")
        PlanTier.BUSINESS -> listOf("أعضاء بلا حدود", "فروع وقوائم بلا حدود", "أولوية في الدعم", "كل ميزات تاجر")
        PlanTier.DELIVERY -> listOf(
            "زبائن الشركة: الهاتف والعنوان والموقع بالضبط", "خريطة فيها كل الزبائن + الطريق والاتصال بضغطة",
            "سائقين بلا حدود (دعوة باسم المستخدم)", "القوائم والإشعارات الفورية",
        )
    }

    /**
     * Price in DZD for one payment. Mirrors billing/worker.js (the server is what actually charges).
     * The launch price applies to the yearly Trader plan while launch places remain, or forever
     * for a workspace that already locked it in. A partner (wholesaler) code takes a percentage off.
     */
    fun price(
        config: BillingConfig, tier: PlanTier, period: BillingPeriod, plan: WorkspacePlan?,
        now: Long = System.currentTimeMillis(), currency: Currency = Currency.DZD,
    ): Int {
        if (tier == PlanTier.FREE) return 0
        val base = (if (currency == Currency.USD) config.pricesUsd else config.prices)[tier]?.get(period) ?: return 0
        // The launch campaign is in dinars only.
        val launch = currency == Currency.DZD && launchApplies(config, tier, period, plan)
        val amount = if (launch) minOf(base, config.launchPrice) else base
        val sale = config.salePct(now)
        val partner = if (plan?.partnerCode != null) config.partnerDiscountPct.coerceIn(0, 50) else 0
        return ceil(amount * (100 - sale) / 100.0 * (100 - partner) / 100.0 - 1e-9).toInt()
    }

    fun launchApplies(config: BillingConfig, tier: PlanTier, period: BillingPeriod, plan: WorkspacePlan?): Boolean =
        tier == PlanTier.TRADER && period == BillingPeriod.YEAR && (plan?.launchLocked == true || config.launchLeft > 0)

    /** Months of a yearly plan that are free compared with paying monthly. */
    fun yearlySavingMonths(config: BillingConfig, tier: PlanTier): Int {
        val m = config.prices[tier]?.get(BillingPeriod.MONTH) ?: return 0
        val y = config.prices[tier]?.get(BillingPeriod.YEAR) ?: return 0
        if (m <= 0) return 0
        return max(0, ((m * 12 - y) / m))
    }
}

/** Plan state of one workspace (fields of workspaces/{ws}, written by the billing server). */
data class WorkspacePlan(
    val tier: PlanTier = PlanTier.FREE,
    val until: Long? = null,
    val trial: Boolean = false,
    val paidOnce: Boolean = false,
    val launchLocked: Boolean = false,
    val referralCode: String? = null,
    val referredBy: String? = null,
    val partnerCode: String? = null,
    /** Given for free by the app owner (admin panel). */
    val gift: Boolean = false,
    val giftNote: String? = null,
    /** Shop or delivery company (fixed when the workspace is created). */
    val kind: WorkspaceKind = WorkspaceKind.SHOP,
) {
    /** A gift that runs past 2090 is shown as "for life". */
    val isLifetime: Boolean get() = (until ?: 0) > LIFETIME_AFTER

    fun effective(now: Long = System.currentTimeMillis()): PlanTier =
        if (tier != PlanTier.FREE && until != null && until > now) tier else PlanTier.FREE

    /** Customers and the map are open while a delivery company's plan runs (the rules check the same). */
    fun deliveryActive(now: Long = System.currentTimeMillis()): Boolean =
        kind == WorkspaceKind.DELIVERY && effective(now) == PlanTier.DELIVERY

    fun daysLeft(now: Long = System.currentTimeMillis()): Int =
        if (until == null || until <= now) 0 else ceil((until - now) / Plans.DAY_MS.toDouble()).toInt()

    fun isTrialActive(now: Long = System.currentTimeMillis()) = trial && effective(now) != PlanTier.FREE

    /** A code (referral or partner) can only be entered before the first payment, once. */
    val canEnterCode: Boolean get() = !paidOnce && referredBy == null && partnerCode == null

    companion object { const val LIFETIME_AFTER = 3_786_000_000_000L } // ≈ 2090
}

/**
 * The admin has accepted this workspace as paying: a running plan that is not the free trial
 * (an activation after payment, or a gift from the admin). Expired or never paid → false.
 */
fun WorkspacePlan.isPaidActive(now: Long = System.currentTimeMillis()): Boolean =
    effective(now) != PlanTier.FREE && !isTrialActive(now)

/** config/billing — editable by the owner from the Firebase console; defaults used when missing. */
data class BillingConfig(
    val prices: Map<PlanTier, Map<BillingPeriod, Int>> = DEFAULT_PRICES,
    val launchPrice: Int = 1900,
    val launchTotal: Int = 100,
    val launchUsed: Int = 0,
    val partnerDiscountPct: Int = 10,
    val enabled: Boolean = true,
    /** Limited-time sale set by the owner: percent off every paid plan until [saleUntil] (null = no end). */
    val salePctRaw: Int = 0,
    val saleUntil: Long? = null,
    val saleLabel: String? = null,
    /** Free text offer shown on the plans screen. */
    val promo: String? = null,
    /** USD prices in cents, for shops outside Algeria. */
    val pricesUsd: Map<PlanTier, Map<BillingPeriod, Int>> = DEFAULT_PRICES_USD,
    /** Turned on by the owner once the international gateway is set up. */
    val usdEnabled: Boolean = false,
    /** Manual BaridiMob / CCP transfer details; null hides the method. */
    val baridi: BaridiInfo? = null,
    /** Support WhatsApp number (international digits, e.g. 213555000000); null hides the WhatsApp option. */
    val whatsapp: String? = null,
) {
    val launchLeft: Int get() = max(0, launchTotal - launchUsed)

    fun salePct(now: Long = System.currentTimeMillis()): Int =
        if (salePctRaw > 0 && (saleUntil == null || saleUntil > now)) salePctRaw.coerceAtMost(90) else 0

    companion object {
        val DEFAULT_PRICES = mapOf(
            PlanTier.TRADER to mapOf(BillingPeriod.MONTH to 290, BillingPeriod.YEAR to 2900),
            PlanTier.BUSINESS to mapOf(BillingPeriod.MONTH to 790, BillingPeriod.YEAR to 7900),
            PlanTier.DELIVERY to mapOf(BillingPeriod.MONTH to 1490, BillingPeriod.YEAR to 14900),
        )
        val DEFAULT_PRICES_USD = mapOf(
            PlanTier.TRADER to mapOf(BillingPeriod.MONTH to 400, BillingPeriod.YEAR to 3900),
            PlanTier.BUSINESS to mapOf(BillingPeriod.MONTH to 900, BillingPeriod.YEAR to 8900),
            PlanTier.DELIVERY to mapOf(BillingPeriod.MONTH to 1500, BillingPeriod.YEAR to 14900),
        )
    }
}

data class BaridiInfo(val name: String, val rip: String, val note: String? = null)

/** A manual payment the shop declared (paymentRequests/{id}); the owner confirms it. */
data class PaymentRequest(
    val id: String,
    val tier: PlanTier,
    val period: BillingPeriod,
    val amount: Int,
    val reference: String,
    val status: String, // pending | confirmed | rejected
    val createdAt: Long,
    val note: String? = null,
)

data class PlanUsage(val members: Int, val branches: Int, val openLists: Int) {
    fun of(kind: LimitKind): Int = when (kind) {
        LimitKind.MEMBERS -> members
        LimitKind.BRANCHES -> branches
        LimitKind.OPEN_LISTS -> openLists
    }
}

/** Raised before creating something the current plan does not allow; the app shows an upgrade prompt. */
class LimitReachedException(val kind: LimitKind, val tier: PlanTier, val max: Int) :
    Exception("خطة «${tier.labelAr}» تسمح بـ $max فقط (${kind.labelAr})")

/** Near-limit / at-limit nudge for the home screen (admins only). */
data class PlanNudge(val kind: LimitKind, val used: Int, val max: Int) {
    val atLimit: Boolean get() = used >= max
}

object PlanNudges {
    /** The most pressing limit that is reached or one step away, or null. */
    fun pick(tier: PlanTier, usage: PlanUsage): PlanNudge? {
        val limits = Plans.limits(tier)
        return LimitKind.entries.mapNotNull { k ->
            val max = limits.of(k) ?: return@mapNotNull null
            val used = usage.of(k)
            if (used >= max - 1) PlanNudge(k, used, max) else null
        }.maxByOrNull { it.used - it.max }
    }

    /** Throws if creating one more [kind] would go over the limit. */
    fun check(tier: PlanTier, usage: PlanUsage, kind: LimitKind) {
        val max = Plans.limits(tier).of(kind) ?: return
        if (usage.of(kind) >= max) throw LimitReachedException(kind, tier, max)
    }
}

/** Kind of code a shop typed on the plans screen. */
enum class CodeKind { REFERRAL, PARTNER }

object ReferralCodes {
    private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    val PATTERN = Regex("^[A-Z0-9]{4,12}$")

    fun generate(random: java.util.Random = java.security.SecureRandom()): String =
        (1..6).map { ALPHABET[random.nextInt(ALPHABET.length)] }.joinToString("")

    /** Accepts Arabic-Indic digits and stray spaces/dashes. */
    fun normalize(raw: String): String = raw.trim().uppercase()
        .map { c -> if (c in '٠'..'٩') ('0' + (c - '٠')) else if (c in '۰'..'۹') ('0' + (c - '۰')) else c }
        .filter { it.isLetterOrDigit() }.joinToString("")
}

/** A plan the shop asks to activate, attached to a support message; the owner activates it from the admin app. */
data class ActivationRequest(val workspaceId: String, val tier: PlanTier, val period: BillingPeriod, val amount: Int)

/** One message of the shop user's conversation with support (support/{uid}/messages). */
data class SupportMessage(
    val id: String,
    val fromSupport: Boolean,
    val text: String,
    val at: Long,
    val request: ActivationRequest? = null,
)

object Support {
    const val MAX_TEXT = 1000

    /** Digits only, Algerian local numbers (0XXXXXXXXX) turned into 213XXXXXXXXX. */
    fun normalizePhone(raw: String?): String? {
        val d = raw.orEmpty().filter { it.isDigit() }.let { if (it.startsWith("00")) it.drop(2) else it }
        val n = if (d.length == 10 && d.startsWith("0")) "213" + d.drop(1) else d
        return n.takeIf { it.length in 8..15 }
    }

    fun activationText(shop: String, tier: PlanTier, period: BillingPeriod, amount: Int, workspaceId: String): String =
        "السلام عليكم، حاب نفعّل خطة «${tier.labelAr}» ${period.labelAr} (${Currency.DZD.format(amount)}) لمحل «$shop».\n" +
            "رقم المحل: $workspaceId"

    fun whatsappUrl(phone: String, text: String): String =
        "https://wa.me/$phone?text=" + java.net.URLEncoder.encode(text, "UTF-8").replace("+", "%20")
}
