package com.jeeb.admin

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max

const val DAY = 86_400_000L
/** 2100-01-01: a "lifetime" gift. The main app shows anything past ~2090 as lifetime. */
const val LIFETIME = 4_102_444_800_000L

enum class Tier(val wire: String, val ar: String) {
    FREE("free", "مجاني"), TRADER("trader", "تاجر"), BUSINESS("business", "أعمال"), DELIVERY("delivery", "شركة توصيل");
    companion object { fun from(s: String?) = entries.firstOrNull { it.wire == s } ?: FREE }
}

enum class Period(val wire: String, val ar: String, val days: Int) {
    MONTH("month", "شهري", 30), YEAR("year", "سنوي", 365);
    companion object { fun from(s: String?) = if (s == "month") MONTH else YEAR }
}

data class Shop(
    val id: String,
    val name: String,
    val ownerUid: String?,
    val plan: Tier = Tier.FREE,
    val until: Long? = null,
    val trial: Boolean = false,
    val paidOnce: Boolean = false,
    val gift: Boolean = false,
    val giftNote: String? = null,
    val launchLocked: Boolean = false,
    val referredBy: String? = null,
    val partnerCode: String? = null,
    val createdAt: Long? = null,
    /** "shop" or "delivery" (a delivery company: customers + map, plan "شركة توصيل"). */
    val kind: String = "shop",
) {
    val isDelivery: Boolean get() = kind == "delivery"
    /** Plans this workspace can be activated on. */
    val tiers: List<Tier> get() = if (isDelivery) listOf(Tier.DELIVERY) else listOf(Tier.TRADER, Tier.BUSINESS)

    fun effective(now: Long = System.currentTimeMillis()): Tier =
        if (plan != Tier.FREE && until != null && until > now) plan else Tier.FREE

    val lifetime: Boolean get() = (until ?: 0) > LIFETIME - 30 * DAY

    /** One-line status, e.g. "تاجر · مدفوع · حتى 12/12/2027". */
    fun status(now: Long = System.currentTimeMillis()): String {
        val e = effective(now)
        if (e == Tier.FREE) return if (isDelivery) "🚚 شركة توصيل · غير مفعّلة" else "مجاني"
        val kind = when { gift -> "🎁 هدية"; trial -> "تجربة"; paidOnce -> "مدفوع"; else -> "" }
        val end = if (lifetime) "مدى الحياة" else "حتى ${fmtDate(until!!)}"
        return listOf(e.ar, kind, end).filter { it.isNotBlank() }.joinToString(" · ")
    }
}

data class Config(
    val prices: Map<Tier, Map<Period, Int>> = DEFAULT_PRICES,
    val launchPrice: Int = 1900,
    val launchTotal: Int = 100,
    val launchUsed: Int = 0,
    val partnerPct: Int = 10,
    val salePct: Int = 0,
    val saleUntil: Long? = null,
    val saleLabel: String = "",
    val promo: String = "",
    val whatsapp: String = "",
    val enabled: Boolean = true,
) {
    val launchLeft: Int get() = max(0, launchTotal - launchUsed)
    fun activeSale(now: Long): Int = if (salePct > 0 && (saleUntil == null || saleUntil > now)) salePct.coerceAtMost(90) else 0

    companion object {
        val DEFAULT_PRICES = mapOf(
            Tier.TRADER to mapOf(Period.MONTH to 290, Period.YEAR to 2900),
            Tier.BUSINESS to mapOf(Period.MONTH to 790, Period.YEAR to 7900),
            Tier.DELIVERY to mapOf(Period.MONTH to 1490, Period.YEAR to 14900),
        )
    }
}

/** Same price as the shop sees (app Plans.price / billing worker), in dinars. */
object Pricing {
    fun launchApplies(cfg: Config, shop: Shop?, tier: Tier, period: Period): Boolean =
        tier == Tier.TRADER && period == Period.YEAR && (shop?.launchLocked == true || cfg.launchLeft > 0)

    fun price(cfg: Config, shop: Shop?, tier: Tier, period: Period, now: Long = System.currentTimeMillis()): Int {
        if (tier == Tier.FREE) return 0
        val base = cfg.prices[tier]?.get(period) ?: return 0
        val amount = if (launchApplies(cfg, shop, tier, period)) minOf(base, cfg.launchPrice) else base
        val partner = if (shop?.partnerCode != null) cfg.partnerPct.coerceIn(0, 50) else 0
        return ceil(amount * (100 - cfg.activeSale(now)) / 100.0 * (100 - partner) / 100.0 - 1e-9).toInt()
    }
}

/** What a paid activation grants: same rules as billing/src/worker.js computeGrant. */
object Grant {
    data class Result(val until: Long, val days: Int, val launch: Boolean, val firstPayment: Boolean)

    /**
     * Time is added to an active plan of the same tier, otherwise counted from now. A first payment by a shop
     * that entered a friend's referral code gets 30 more days. The launch price is locked in when the yearly
     * Trader plan is bought at (or below) the launch price while places remain.
     */
    fun compute(shop: Shop, tier: Tier, period: Period, amount: Int, cfg: Config, now: Long, referrerFound: Boolean): Result {
        val base = if (shop.plan == tier && shop.until != null && shop.until > now) shop.until else now
        val first = !shop.paidOnce
        val bonus = if (first && shop.referredBy != null && referrerFound) 30 else 0
        val days = period.days + bonus
        val launch = tier == Tier.TRADER && period == Period.YEAR && !shop.launchLocked && cfg.launchLeft > 0 && amount <= cfg.launchPrice
        return Result(base + days * DAY, days, launch, first)
    }

    /** The referrer gets 30 days: added to its active plan, or Trader for 30 days. */
    fun referrerUntil(referrer: Shop, now: Long): Pair<Tier, Long> =
        if (referrer.effective(now) != Tier.FREE) referrer.plan to referrer.until!! + 30 * DAY
        else Tier.TRADER to now + 30 * DAY
}

object Owner {
    fun sha256(s: String): String =
        java.security.MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    fun allowed(email: String?, expectedHash: String): Boolean =
        email != null && sha256(email.trim().lowercase()) == expectedHash.lowercase()

    /** Digits only; Algerian 0XXXXXXXXX → 213XXXXXXXXX. Empty when not a phone number. */
    fun phone(raw: String): String {
        val d = raw.filter { it.isDigit() }.let { if (it.startsWith("00")) it.drop(2) else it }
        val n = if (d.length == 10 && d.startsWith("0")) "213" + d.drop(1) else d
        return if (n.length in 8..15) n else ""
    }
}

fun fmtDate(ms: Long): String = SimpleDateFormat("d/M/yyyy", Locale.ROOT).format(Date(ms))
fun fmtTime(ms: Long): String = SimpleDateFormat("d/M HH:mm", Locale.ROOT).format(Date(ms))
fun dzd(n: Int): String = "%,d دج".format(Locale.ROOT, n).replace(',', ' ')
