package com.jeeb.admin

import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import com.google.firebase.messaging.FirebaseMessaging
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Date

data class UserInfo(val uid: String, val username: String, val email: String, val createdAt: Long?)
data class Thread(val uid: String, val username: String, val lastText: String, val lastAt: Long, val lastFrom: String, val unread: Boolean)
data class Request(val ws: String, val tier: Tier, val period: Period, val amount: Int)
data class Message(val id: String, val fromOwner: Boolean, val text: String, val at: Long, val request: Request?)
data class Partner(val code: String, val name: String, val phone: String, val rate: Double, val active: Boolean, val unpaid: Int, val unpaidIds: List<String>, val total: Int)
data class Stats(
    val users: Long?, val shops: Int, val paying: Int, val trials: Int, val gifts: Int,
    val monthIncome: Int, val totalIncome: Int, val launchLeft: Int, val unreadSupport: Int, val byTier: Map<Tier, Int>,
)

/** Everything the owner can do. Firestore rules allow these writes only for a verified email in owners/. */
class AdminRepo(private val db: FirebaseFirestore = FirebaseFirestore.getInstance(), private val auth: FirebaseAuth = FirebaseAuth.getInstance()) {

    private fun Timestamp?.ms(): Long? = this?.toDate()?.time
    private fun ts(ms: Long) = Timestamp(Date(ms))

    // ── owner check ─────────────────────────────────────────────────────────
    suspend fun isRegisteredOwner(email: String): Boolean = runCatching { db.document("owners/$email").get().await().exists() }.getOrDefault(false)

    // ── push (through the Jeeb server, config/billing.serverUrl) ────────────
    /** This phone receives "a customer wrote" notifications. */
    suspend fun registerDevice(token: String? = null) {
        val email = auth.currentUser?.email?.lowercase() ?: return
        val t = token ?: FirebaseMessaging.getInstance().token.await()
        db.document("ownerDevices/$t").set(mapOf("token" to t, "email" to email, "updatedAt" to FieldValue.serverTimestamp())).await()
    }

    /** Diagnostics: registers this phone, then asks the server for a test push in [delaySec] seconds. */
    suspend fun testPush(delaySec: Int): String {
        runCatching { registerDevice() }.onFailure { return "تعذّر تسجيل هذا الهاتف: ${it.message}" }
        val base = db.document("config/billing").get().await().getString("serverUrl").orEmpty().trimEnd('/')
        if (!base.startsWith("https://")) return "لا يوجد خادم: شغّل scripts/cloudshell-server.sh"
        val token = auth.currentUser?.getIdToken(false)?.await()?.token ?: return "سجّل الدخول"
        return withContext(Dispatchers.IO) {
            runCatching {
                val conn = (URL("$base/push-test").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"; connectTimeout = 15_000; readTimeout = 40_000; doOutput = true
                    setRequestProperty("Content-Type", "application/json"); setRequestProperty("Authorization", "Bearer $token")
                }
                try {
                    conn.outputStream.use { it.write(JSONObject().put("target", "owner").put("delaySec", delaySec).toString().toByteArray()) }
                    val code = conn.responseCode
                    val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
                    val j = runCatching { JSONObject(text) }.getOrNull()
                    when {
                        code == 404 -> "الخادم قديم: أعد تشغيل scripts/cloudshell-server.sh"
                        code !in 200..299 || j == null -> "خطأ من الخادم ($code) ${j?.optString("error").orEmpty()}"
                        j.optInt("sent") > 0 -> "✔ أُرسل إلى ${j.optInt("sent")} من ${j.optInt("devices")} جهاز"
                        j.optInt("devices") == 0 -> "✘ لا يوجد هاتف مسجّل"
                        else -> "✘ Google رفض الإرسال: ${j.optJSONArray("errors")?.optString(0).orEmpty()}"
                    }
                } finally { conn.disconnect() }
            }.getOrElse { "تعذّر الاتصال بالخادم: ${it.message}" }
        }
    }

    /** Best effort: returns false when no server is set up (notifications then show only in the app). */
    private suspend fun post(path: String, body: JSONObject): Boolean = runCatching {
        val base = db.document("config/billing").get().await().getString("serverUrl").orEmpty().trimEnd('/')
        if (!base.startsWith("https://")) return false
        val token = auth.currentUser?.getIdToken(false)?.await()?.token ?: return false
        withContext(Dispatchers.IO) {
            val conn = (URL(base + path).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"; connectTimeout = 10_000; readTimeout = 20_000; doOutput = true
                setRequestProperty("Content-Type", "application/json"); setRequestProperty("Authorization", "Bearer $token")
            }
            try { conn.outputStream.use { it.write(body.toString().toByteArray()) }; conn.responseCode in 200..299 } finally { conn.disconnect() }
        }
    }.getOrDefault(false)

    // ── shops & users ───────────────────────────────────────────────────────
    private fun DocumentSnapshot.toShop() = Shop(
        id = id, name = getString("name") ?: "—", ownerUid = getString("ownerUid"),
        plan = Tier.from(getString("plan")), until = getTimestamp("planUntil").ms(),
        trial = getBoolean("trial") == true, paidOnce = getBoolean("paidOnce") == true,
        gift = getBoolean("gift") == true, giftNote = getString("giftNote"),
        launchLocked = getBoolean("launchLocked") == true, referredBy = getString("referredBy"),
        partnerCode = getString("partnerCode"), createdAt = getTimestamp("createdAt").ms(),
        kind = getString("kind") ?: "shop",
    )

    suspend fun shops(): List<Shop> = db.collection("workspaces").limit(3000).get().await().documents
        .map { it.toShop() }.sortedByDescending { it.createdAt ?: 0 }

    suspend fun shop(id: String): Shop? = db.document("workspaces/$id").get().await().takeIf { it.exists() }?.toShop()

    private fun DocumentSnapshot.toUser() = UserInfo(id, getString("username") ?: "", getString("email") ?: "", getTimestamp("createdAt").ms())

    suspend fun user(uid: String): UserInfo? = runCatching { db.document("users/$uid").get().await().takeIf { it.exists() }?.toUser() }.getOrNull()

    /** By email (exact) or username. */
    suspend fun findUsers(q: String): List<UserInfo> {
        val t = q.trim()
        if (t.isEmpty()) return emptyList()
        val tries = listOf(
            db.collection("users").whereEqualTo("email", t.lowercase()),
            db.collection("users").whereEqualTo("email", t),
            db.collection("users").whereEqualTo("usernameNormalized", t.lowercase().removePrefix("@")),
        )
        return tries.flatMap { runCatching { it.limit(10).get().await().documents }.getOrDefault(emptyList()) }
            .distinctBy { it.id }.map { it.toUser() }
    }

    suspend fun recentUsers(): List<UserInfo> =
        db.collection("users").orderBy("createdAt", Query.Direction.DESCENDING).limit(30).get().await().documents.map { it.toUser() }

    suspend fun members(ws: String): List<String> = db.collection("workspaces/$ws/members").get().await().documents.map {
        "@" + (it.getString("username") ?: it.id) + " — " + (if (it.getString("role") == "admin") "مسؤول" else "عضو")
    }

    // ── plan changes ────────────────────────────────────────────────────────
    suspend fun gift(ws: String, tier: Tier, until: Long, note: String) {
        val shop = shop(ws) ?: error("المحل غير موجود")
        check(tier in shop.tiers) { "خطة «${tier.ar}» ما تصلحش ${if (shop.isDelivery) "لشركة توصيل" else "لمحل"}" }
        db.document("workspaces/$ws").update(mapOf(
            "plan" to tier.wire, "planUntil" to ts(until), "gift" to true,
            "giftNote" to note.ifBlank { "هدية من الإدارة" }.take(80), "updatedAt" to FieldValue.serverTimestamp(),
        )).await()
    }

    suspend fun resetToFree(ws: String) {
        db.document("workspaces/$ws").update(mapOf(
            "plan" to "free", "planUntil" to null, "gift" to false, "updatedAt" to FieldValue.serverTimestamp(),
        )).await()
    }

    /**
     * A paid activation (the shop paid after messaging support): plan time, referral reward, launch place,
     * partner commission and a payments/ record, all in one batch. Returns the new end date.
     */
    suspend fun activate(wsId: String, tier: Tier, period: Period, amount: Int, method: String = "message"): Long {
        val now = System.currentTimeMillis()
        val shop = shop(wsId) ?: error("المحل غير موجود")
        check(tier in shop.tiers) { "خطة «${tier.ar}» ما تصلحش ${if (shop.isDelivery) "لشركة توصيل" else "لمحل"}" }
        val cfg = config()
        val b = db.batch()
        var referrerFound = false
        if (!shop.paidOnce && shop.referredBy != null) {
            val refWs = runCatching { db.document("referralCodes/${shop.referredBy}").get().await().getString("ws") }.getOrNull()
            val ref = refWs?.takeIf { it != wsId }?.let { shop(it) }?.takeIf { !it.isDelivery }
            if (ref != null) {
                referrerFound = true
                val (t, until) = Grant.referrerUntil(ref, now)
                b.update(db.document("workspaces/${ref.id}"), mapOf("plan" to t.wire, "planUntil" to ts(until), "updatedAt" to FieldValue.serverTimestamp()))
            }
        }
        val g = Grant.compute(shop, tier, period, amount, cfg, now, referrerFound)
        b.update(db.document("workspaces/$wsId"), buildMap<String, Any> {
            put("plan", tier.wire); put("planUntil", ts(g.until)); put("trial", false); put("paidOnce", true); put("gift", false)
            if (g.launch) put("launchLocked", true)
            put("updatedAt", FieldValue.serverTimestamp())
        })
        val id = "msg_${now}_$wsId"
        b.set(db.document("payments/$id"), mapOf(
            "ws" to wsId, "uid" to shop.ownerUid, "plan" to tier.wire, "period" to period.wire, "amount" to amount, "currency" to "dzd",
            "method" to method, "launch" to g.launch, "referredBy" to shop.referredBy, "partnerCode" to shop.partnerCode,
            "createdAt" to FieldValue.serverTimestamp(),
        ))
        if (g.launch) b.update(db.document("config/billing"), mapOf("launch.used" to FieldValue.increment(1), "updatedAt" to FieldValue.serverTimestamp()))
        shop.partnerCode?.let { code ->
            val p = runCatching { db.document("partners/$code").get().await() }.getOrNull()
            if (p != null && p.exists() && p.getBoolean("active") != false) {
                val rate = p.getDouble("rate") ?: 0.2
                b.set(db.document("partners/$code/earnings/$id"), mapOf(
                    "ws" to wsId, "amount" to amount, "currency" to "dzd", "rate" to rate,
                    "commission" to Math.round(amount * rate).toInt(), "paid" to false, "createdAt" to FieldValue.serverTimestamp(),
                ))
            }
        }
        b.commit().await()
        return g.until
    }

    // ── config / offers ─────────────────────────────────────────────────────
    suspend fun config(): Config {
        val d = db.document("config/billing").get().await()
        if (!d.exists()) return Config()
        fun n(p: String) = (d.get(p) as? Number)?.toInt()
        val def = Config()
        return Config(
            prices = listOf(Tier.TRADER, Tier.BUSINESS, Tier.DELIVERY).associateWith { t ->
                Period.entries.associateWith { p -> n("prices.${t.wire}.${p.wire}") ?: def.prices[t]!![p]!! }
            },
            launchPrice = n("launch.price") ?: 1900, launchTotal = n("launch.total") ?: 100, launchUsed = n("launch.used") ?: 0,
            partnerPct = n("partnerDiscountPct") ?: 10, salePct = n("sale.pct") ?: 0, saleUntil = d.getTimestamp("sale.until").ms(),
            saleLabel = d.getString("sale.label").orEmpty(), promo = d.getString("promo").orEmpty(),
            whatsapp = d.getString("whatsapp").orEmpty(), enabled = d.getBoolean("enabled") ?: true,
        )
    }

    suspend fun saveConfig(c: Config) {
        db.document("config/billing").set(mapOf(
            "prices" to c.prices.entries.associate { (t, m) -> t.wire to m.entries.associate { (p, v) -> p.wire to v } },
            "launch" to mapOf("price" to c.launchPrice, "total" to c.launchTotal),
            "sale" to mapOf("pct" to c.salePct.coerceIn(0, 90), "until" to c.saleUntil?.let { ts(it) }, "label" to c.saleLabel.trim().take(40)),
            "promo" to c.promo.trim().take(200),
            "partnerDiscountPct" to c.partnerPct.coerceIn(0, 50),
            "whatsapp" to Owner.phone(c.whatsapp),
            "enabled" to c.enabled,
            "updatedAt" to FieldValue.serverTimestamp(),
        ), SetOptions.merge()).await()
    }

    // ── support inbox ───────────────────────────────────────────────────────
    fun threads(): Flow<List<Thread>> = callbackFlow {
        val reg = db.collection("support").orderBy("lastAt", Query.Direction.DESCENDING).limit(200).addSnapshotListener { s, e ->
            if (e != null) { trySend(emptyList()); return@addSnapshotListener }
            trySend(s?.documents.orEmpty().map {
                Thread(it.id, it.getString("username").orEmpty(), it.getString("lastText").orEmpty(), it.getTimestamp("lastAt").ms() ?: 0,
                    it.getString("lastFrom").orEmpty(), it.getBoolean("unreadOwner") == true)
            })
        }
        awaitClose { reg.remove() }
    }

    fun messages(uid: String): Flow<List<Message>> = callbackFlow {
        val reg = db.collection("support/$uid/messages").orderBy("at").limitToLast(300).addSnapshotListener { s, e ->
            if (e != null) { trySend(emptyList()); return@addSnapshotListener }
            trySend(s?.documents.orEmpty().map { d ->
                val r = (d.get("request") as? Map<*, *>)?.let { m ->
                    (m["ws"] as? String)?.let { Request(it, Tier.from(m["plan"] as? String), Period.from(m["period"] as? String), (m["amount"] as? Number)?.toInt() ?: 0) }
                }
                Message(d.id, d.getString("from") == "owner", d.getString("text").orEmpty(), d.getTimestamp("at").ms() ?: System.currentTimeMillis(), r)
            })
        }
        awaitClose { reg.remove() }
    }

    suspend fun markThreadRead(uid: String) {
        runCatching { db.document("support/$uid").update("unreadOwner", false).await() }
    }

    /** Reply in the chat, and notify the user (in-app notification). */
    suspend fun reply(uid: String, text: String) {
        val body = text.trim().take(1000)
        require(body.isNotEmpty())
        val b = db.batch()
        b.set(db.collection("support/$uid/messages").document(), mapOf("from" to "owner", "text" to body, "at" to FieldValue.serverTimestamp()))
        b.update(db.document("support/$uid"), mapOf(
            "lastText" to body.take(300), "lastAt" to FieldValue.serverTimestamp(), "lastFrom" to "owner",
            "unreadOwner" to false, "unreadUser" to true,
        ))
        val note = db.collection("users/$uid/notifications").document()
        b.set(note, mapOf(
            "type" to "support", "title" to "💬 رد من دعم جيب", "body" to body.take(600), "workspaceId" to null, "listId" to null,
            "read" to false, "createdAt" to FieldValue.serverTimestamp(), "senderUid" to auth.currentUser?.uid,
        ))
        b.commit().await()
        post("/notify", JSONObject().put("paths", JSONArray().put(note.path))) // drops down on their phone
    }

    // ── partners ────────────────────────────────────────────────────────────
    suspend fun partners(): List<Partner> = db.collection("partners").get().await().documents.map { d ->
        val e = d.reference.collection("earnings").get().await().documents
        val unpaid = e.filter { it.getBoolean("paid") != true }
        Partner(
            d.id, d.getString("name").orEmpty(), d.getString("phone").orEmpty(), d.getDouble("rate") ?: 0.0, d.getBoolean("active") != false,
            unpaid.sumOf { (it.get("commission") as? Number)?.toInt() ?: 0 }, unpaid.map { it.id },
            e.sumOf { (it.get("commission") as? Number)?.toInt() ?: 0 },
        )
    }.sortedBy { it.code }

    suspend fun savePartner(code: String, name: String, phone: String, ratePct: Int, active: Boolean) {
        val c = code.trim().uppercase()
        require(Regex("^[A-Z0-9]{4,12}$").matches(c)) { "الرمز: من 4 إلى 12 حرف لاتيني أو رقم" }
        db.document("partners/$c").set(mapOf(
            "name" to name.trim().take(60), "phone" to phone.trim().take(20), "rate" to ratePct.coerceIn(0, 50) / 100.0,
            "active" to active, "createdAt" to FieldValue.serverTimestamp(),
        )).await()
    }

    suspend fun markPaid(code: String, ids: List<String>) {
        ids.chunked(400).forEach { chunk ->
            val b = db.batch()
            chunk.forEach { b.update(db.document("partners/$code/earnings/$it"), mapOf("paid" to true, "paidAt" to FieldValue.serverTimestamp())) }
            b.commit().await()
        }
    }

    // ── announcements & stats ───────────────────────────────────────────────
    suspend fun announce(title: String, body: String, progress: (Int, Int) -> Unit): Int {
        val users = db.collection("users").get().await().documents.map { it.id }
        val me = auth.currentUser?.uid
        // One id for everyone: the push and the in-app copy of the announcement are the same notification.
        val id = "ann_${System.currentTimeMillis()}"
        users.chunked(200).forEachIndexed { i, chunk ->
            val b = db.batch()
            chunk.forEach { uid ->
                b.set(db.document("users/$uid/notifications/$id"), mapOf(
                    "type" to "announcement", "title" to title.trim().take(160), "body" to body.trim().take(600),
                    "workspaceId" to null, "listId" to null, "read" to false, "createdAt" to FieldValue.serverTimestamp(), "senderUid" to me,
                ))
            }
            b.commit().await()
            progress(minOf((i + 1) * 200, users.size), users.size)
        }
        post("/announce", JSONObject().put("id", id).put("title", title.trim().take(160)).put("body", body.trim().take(600)))
        return users.size
    }

    suspend fun stats(): Stats {
        val now = System.currentTimeMillis()
        val all = shops()
        val users = runCatching { db.collection("users").count().get(AggregateSource.SERVER).await().count }.getOrNull()
        val pays = runCatching {
            db.collection("payments").orderBy("createdAt", Query.Direction.DESCENDING).limit(2000).get().await().documents
        }.getOrDefault(emptyList()).filter { (it.getString("currency") ?: "dzd") == "dzd" }
        val monthStart = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.DAY_OF_MONTH, 1); set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0)
        }.timeInMillis
        val amount = { d: DocumentSnapshot -> (d.get("amount") as? Number)?.toInt() ?: 0 }
        val unread = runCatching { db.collection("support").whereEqualTo("unreadOwner", true).get().await().size() }.getOrDefault(0)
        val active = all.filter { it.effective(now) != Tier.FREE }
        return Stats(
            users = users, shops = all.size,
            paying = active.count { !it.gift && !it.trial }, trials = active.count { it.trial && !it.gift }, gifts = active.count { it.gift },
            monthIncome = pays.filter { (it.getTimestamp("createdAt").ms() ?: 0) >= monthStart }.sumOf(amount),
            totalIncome = pays.sumOf(amount), launchLeft = config().launchLeft, unreadSupport = unread,
            byTier = Tier.entries.associateWith { t -> all.count { it.effective(now) == t } },
        )
    }
}
