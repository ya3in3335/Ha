package com.jeeb.app.data.messaging

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.jeeb.app.BuildConfig
import com.jeeb.app.di.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Asks the Jeeb server (Cloudflare Worker) to deliver notifications as push messages, so they drop down
 * even when the recipient's app is closed. The server re-checks everything (who wrote it, when, prefs).
 * Best effort: without a server, notifications still appear while the app is running.
 */
@Singleton
class PushClient @Inject constructor(
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore,
    @ApplicationScope private val scope: CoroutineScope,
) {
    @Volatile private var cachedUrl: String? = null

    /** Paths like users/<uid>/notifications/<id> that this user has just written. */
    fun notify(paths: List<String>) {
        paths.chunked(50).forEach { chunk ->
            post("/notify", buildJsonObject { put("paths", JsonArray(chunk.map { JsonPrimitive(it) })) }.toString())
        }
    }

    /** This user has just written to support: tell the owner's phone. */
    fun notifyOwner() = post("/notify-owner", "{}")

    /** Diagnostics: a test push to this user's phones; returns a readable result. */
    suspend fun test(delaySec: Int): String {
        val base = runCatching { serverUrl() }.getOrNull() ?: return "لا يوجد خادم إشعارات (config/billing.serverUrl فارغ)"
        val token = auth.currentUser?.getIdToken(false)?.await()?.token ?: return "سجّل الدخول أولاً"
        return withContext(Dispatchers.IO) {
            runCatching {
                val conn = (URL("$base/push-test").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"; connectTimeout = 15_000; readTimeout = 40_000; doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("Authorization", "Bearer $token")
                }
                try {
                    conn.outputStream.use { it.write("{\"delaySec\":$delaySec}".toByteArray()) }
                    val code = conn.responseCode
                    val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
                    describe(code, text)
                } finally {
                    conn.disconnect()
                }
            }.getOrElse { "تعذّر الاتصال بالخادم: ${it.message ?: it.javaClass.simpleName}" }
        }
    }

    private fun post(path: String, body: String) {
        scope.launch {
            runCatching {
                val base = serverUrl() ?: return@runCatching
                val token = auth.currentUser?.getIdToken(false)?.await()?.token ?: return@runCatching
                withContext(Dispatchers.IO) {
                    val conn = (URL(base + path).openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"; connectTimeout = 10_000; readTimeout = 20_000; doOutput = true
                        setRequestProperty("Content-Type", "application/json")
                        setRequestProperty("Authorization", "Bearer $token")
                    }
                    try {
                        conn.outputStream.use { it.write(body.toByteArray()) }
                        conn.responseCode
                    } finally {
                        conn.disconnect()
                    }
                }
            }
        }
    }

    companion object {
        /** Turns the server's answer into one Arabic line (pure, unit-tested). */
        fun describe(code: Int, text: String): String {
            val j = runCatching { kotlinx.serialization.json.Json.parseToJsonElement(text) as kotlinx.serialization.json.JsonObject }.getOrNull()
            if (code == 404) return "الخادم قديم: أعد تشغيل scripts/cloudshell-server.sh"
            if (code !in 200..299 || j == null) return "خطأ من الخادم ($code)" + (j?.get("error")?.toString()?.let { ": $it" } ?: "")
            fun num(k: String) = (j[k] as? JsonPrimitive)?.content?.toIntOrNull() ?: 0
            val errors = (j["errors"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content }.orEmpty()
            return when {
                num("sent") > 0 -> "✔ أُرسل إلى ${num("sent")} من ${num("devices")} جهاز. إن لم يظهر: افتح «إعدادات الإشعارات في الهاتف» وفعّل النوافذ المنبثقة، وألغِ توفير البطارية لجيب."
                num("devices") == 0 -> "✘ هذا الهاتف غير مسجّل لاستقبال الإشعارات"
                else -> "✘ Google رفض الإرسال: ${errors.firstOrNull().orEmpty()}"
            }
        }
    }

    private suspend fun serverUrl(): String? {
        cachedUrl?.let { return it }
        val url = BuildConfig.BILLING_URL.ifBlank {
            firestore.document("config/billing").get().await().getString("serverUrl").orEmpty()
        }.trimEnd('/').takeIf { it.startsWith("https://") }
        cachedUrl = url
        return url
    }
}
