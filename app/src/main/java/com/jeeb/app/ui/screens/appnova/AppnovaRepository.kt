package com.jeeb.app.ui.screens.appnova

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jeeb.app.domain.model.isPaidActive
import com.jeeb.app.domain.repository.PlanRepository
import com.jeeb.app.domain.repository.WorkspaceRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Appnova's page content: the copy bundled in assets right away, then the last copy fetched from
 * appnovadz.com, then a fresh fetch (kept for next time). Never fails: offline it keeps what it has.
 */
@Singleton
class AppnovaRepository @Inject constructor(@ApplicationContext private val context: Context) {
    private val _content = MutableStateFlow<AppnovaContent?>(null)
    val content: StateFlow<AppnovaContent?> = _content.asStateFlow()
    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()
    private val cacheDir get() = File(context.filesDir, "appnova").apply { mkdirs() }

    suspend fun load() = withContext(Dispatchers.IO) {
        if (_content.value == null) {
            val cached = read(File(cacheDir, "content.json")) to read(File(cacheDir, "apps.json"))
            _content.value = (cached.first?.let { runCatching { AppnovaContent.parse(it, cached.second ?: asset("apps.json")) }.getOrNull() })
                ?: AppnovaContent.parse(asset("content.json")!!, asset("apps.json"))
        }
    }

    suspend fun refresh() = withContext(Dispatchers.IO) {
        if (_refreshing.value) return@withContext
        _refreshing.value = true
        try {
            val c = fetch(AppnovaContent.CONTENT_URL) ?: return@withContext
            val a = fetch(AppnovaContent.APPS_URL)
            val parsed = runCatching { AppnovaContent.parse(c, a ?: asset("apps.json")) }.getOrNull() ?: return@withContext
            _content.value = parsed
            File(cacheDir, "content.json").writeText(c)
            a?.let { File(cacheDir, "apps.json").writeText(it) }
        } finally { _refreshing.value = false }
    }

    private fun asset(name: String) = runCatching { context.assets.open("appnova/$name").bufferedReader().use { it.readText() } }.getOrNull()
    private fun read(f: File) = f.takeIf { it.exists() }?.readText()
    private fun fetch(url: String): String? = runCatching {
        (URL("$url?v=${System.currentTimeMillis() / 600_000}").openConnection() as HttpURLConnection).run {
            connectTimeout = 8_000; readTimeout = 10_000; useCaches = false
            setRequestProperty("Accept", "application/json")
            try { if (responseCode == 200) inputStream.bufferedReader().use { it.readText() } else null } finally { disconnect() }
        }
    }.getOrNull()
}

@HiltViewModel
class AppnovaViewModel @Inject constructor(private val repo: AppnovaRepository) : ViewModel() {
    val content = repo.content
    val refreshing = repo.refreshing
    init { viewModelScope.launch { repo.load(); repo.refresh() } }
    fun refresh() { viewModelScope.launch { repo.refresh() } }
}

/** The banner shows to every workspace that the admin has not (yet) activated as paid. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AppnovaBannerViewModel @Inject constructor(workspaces: WorkspaceRepository, plans: PlanRepository) : ViewModel() {
    val show: StateFlow<Boolean> = workspaces.activeWorkspaceId.filterNotNull()
        .flatMapLatest { ws -> plans.plan(ws).map { !it.isPaidActive() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)
}
