package com.jeeb.app.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.jeeb.app.BuildConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

/** The published update manifest (demo/update.json in the repository). */
@Serializable
data class UpdateInfo(
    val versionCode: Int,
    val versionName: String = "",
    val apkUrl: String,
    val notes: List<String> = emptyList(),
    /** Every newer version is mandatory unless the manifest explicitly says otherwise. */
    @SerialName("force") val force: Boolean = true,
)

sealed interface DownloadPhase {
    data object Idle : DownloadPhase
    data class Downloading(val progress: Float?) : DownloadPhase
    data class Ready(val file: File) : DownloadPhase
    data object Failed : DownloadPhase
}

data class UpdateState(val info: UpdateInfo? = null, val phase: DownloadPhase = DownloadPhase.Idle) {
    val required: Boolean get() = info != null
}

object UpdatePolicy {
    private val json = Json { ignoreUnknownKeys = true }

    fun parse(raw: String): UpdateInfo? = runCatching { json.decodeFromString(UpdateInfo.serializer(), raw) }
        .getOrNull()?.takeIf { it.versionCode > 0 && it.apkUrl.startsWith("https://") }

    /** An update card is shown for any published version newer than the installed one. */
    fun isRequired(info: UpdateInfo?, installedVersionCode: Int): Boolean =
        info != null && info.force && info.versionCode > installedVersionCode
}

/**
 * Checks the update manifest on every app start/resume. When a newer version exists the app shows a
 * blocking card until it is installed. The last manifest is cached so the card stays even when offline.
 */
@Singleton
class UpdateManager @Inject constructor(@ApplicationContext private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val prefs = context.getSharedPreferences("jeeb_update", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(UpdateState(requiredFrom(prefs.getString(KEY_CACHE, null))))
    val state: StateFlow<UpdateState> = _state.asStateFlow()
    private var downloadJob: Job? = null

    private val enabled: Boolean
        get() = BuildConfig.UPDATE_MANIFEST_URL.isNotBlank() && Build.FINGERPRINT != "robolectric"

    private fun requiredFrom(raw: String?): UpdateInfo? =
        raw?.let(UpdatePolicy::parse)?.takeIf { UpdatePolicy.isRequired(it, BuildConfig.VERSION_CODE) }

    fun check() {
        if (!enabled) return
        scope.launch {
            val raw = withContext(Dispatchers.IO) {
                runCatching {
                    val url = URL(BuildConfig.UPDATE_MANIFEST_URL + "?t=" + System.currentTimeMillis() / 60_000)
                    (url.openConnection() as HttpURLConnection).run {
                        connectTimeout = 10_000; readTimeout = 10_000
                        setRequestProperty("Cache-Control", "no-cache")
                        try { if (responseCode == 200) inputStream.bufferedReader().readText() else null } finally { disconnect() }
                    }
                }.getOrNull()
            } ?: return@launch // offline: keep whatever was cached
            if (UpdatePolicy.parse(raw) == null) return@launch
            prefs.edit().putString(KEY_CACHE, raw).apply()
            val info = requiredFrom(raw)
            _state.update { old ->
                when {
                    info == null -> UpdateState()
                    old.info?.versionCode == info.versionCode -> old.copy(info = info)
                    else -> UpdateState(info)
                }
            }
        }
    }

    fun startUpdate() {
        val info = _state.value.info ?: return
        when (val phase = _state.value.phase) {
            is DownloadPhase.Ready -> { install(phase.file); return }
            is DownloadPhase.Downloading -> return
            else -> Unit
        }
        downloadJob = scope.launch {
            _state.update { it.copy(phase = DownloadPhase.Downloading(null)) }
            val file = withContext(Dispatchers.IO) { download(info) }
            _state.update { it.copy(phase = if (file != null) DownloadPhase.Ready(file) else DownloadPhase.Failed) }
            file?.let(::install)
        }
    }

    private suspend fun download(info: UpdateInfo): File? = runCatching {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val target = File(dir, "jeeb-${info.versionCode}.apk")
        // GitHub raw links redirect (https → https) to another host; HttpURLConnection follows those.
        val conn = (URL(info.apkUrl).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 15_000; readTimeout = 30_000
        }
        if (conn.responseCode != 200) { conn.disconnect(); return null }
        val total = conn.contentLengthLong
        conn.inputStream.use { input ->
            target.outputStream().use { out ->
                val buf = ByteArray(64 * 1024); var done = 0L
                while (true) {
                    if (!scope.isActive) return null
                    val n = input.read(buf); if (n < 0) break
                    out.write(buf, 0, n); done += n
                    if (total > 0) _state.update { it.copy(phase = DownloadPhase.Downloading(done.toFloat() / total)) }
                }
            }
        }
        conn.disconnect()
        target.takeIf { it.length() > 0 }
    }.getOrNull()

    /** True if Android lets this app hand an APK to the package installer. */
    fun canInstall(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    fun openInstallPermissionSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    private fun install(file: File) {
        if (!canInstall()) { openInstallPermissionSettings(); return }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }.onFailure { openInBrowser() }
    }

    fun openInBrowser() {
        val url = _state.value.info?.apkUrl ?: return
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    private companion object { const val KEY_CACHE = "manifest" }
}
