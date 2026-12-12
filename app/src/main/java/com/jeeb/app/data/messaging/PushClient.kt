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
        if (paths.isEmpty()) return
        post("/notify", buildJsonObject { put("paths", JsonArray(paths.take(50).map { JsonPrimitive(it) })) }.toString())
    }

    /** This user has just written to support: tell the owner's phone. */
    fun notifyOwner() = post("/notify-owner", "{}")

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

    private suspend fun serverUrl(): String? {
        cachedUrl?.let { return it }
        val url = BuildConfig.BILLING_URL.ifBlank {
            firestore.document("config/billing").get().await().getString("serverUrl").orEmpty()
        }.trimEnd('/').takeIf { it.startsWith("https://") }
        cachedUrl = url
        return url
    }
}
