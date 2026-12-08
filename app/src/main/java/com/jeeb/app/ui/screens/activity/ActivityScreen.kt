package com.jeeb.app.ui.screens.activity

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.jeeb.app.R
import com.jeeb.app.domain.model.Activity
import com.jeeb.app.domain.model.Permission
import com.jeeb.app.domain.repository.ActivityRepository
import com.jeeb.app.domain.repository.WorkspaceRepository
import com.jeeb.app.ui.components.ActivityText
import com.jeeb.app.ui.components.BaseViewModel
import com.jeeb.app.ui.components.EmptyState
import com.jeeb.app.ui.components.ErrorText
import com.jeeb.app.ui.components.Fmt
import com.jeeb.app.ui.components.JeebTopBar
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ActivityUi(val items: List<Activity> = emptyList(), val loading: Boolean = false, val endReached: Boolean = false, val error: String? = null)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ActivityViewModel @Inject constructor(
    private val workspaces: WorkspaceRepository,
    private val repo: ActivityRepository,
) : BaseViewModel() {
    private val _ui = MutableStateFlow(ActivityUi())
    val ui: StateFlow<ActivityUi> = _ui
    val allowed: StateFlow<Boolean?> = workspaces.activeWorkspaceId.filterNotNull()
        .flatMapLatest { workspaces.me(it) }.map { it?.has(Permission.VIEW_ACTIVITY) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun loadMore() {
        val cur = _ui.value
        if (cur.loading || cur.endReached) return
        _ui.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val ws = workspaces.activeWorkspaceId.filterNotNull().first()
                val page = repo.loadPage(ws, 30, cur.items.lastOrNull()?.createdAt)
                _ui.update { it.copy(items = (it.items + page).distinctBy { a -> a.id }, loading = false, endReached = page.size < 30) }
            } catch (e: Exception) {
                _ui.update { it.copy(loading = false, error = e.message) }
            }
        }
    }
}

@Composable
fun ActivityScreen(onBack: () -> Unit, vm: ActivityViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val allowed by vm.allowed.collectAsStateWithLifecycle()
    LaunchedEffect(allowed) { if (allowed == true && ui.items.isEmpty()) vm.loadMore() }
    Scaffold(topBar = { JeebTopBar(stringResource(R.string.activity_title), onBack = onBack) }) { p ->
        if (allowed == false) { EmptyState(Icons.Outlined.History, stringResource(R.string.activity_no_access), Modifier.padding(p)); return@Scaffold }
        LazyColumn(Modifier.padding(p), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (ui.items.isEmpty() && !ui.loading && ui.error == null) item { EmptyState(Icons.Outlined.History, stringResource(R.string.activity_empty)) }
            items(ui.items, key = { it.id }) { a ->
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.Top) {
                    Icon(ActivityText.icon(a), null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(ActivityText.describe(a), style = MaterialTheme.typography.bodyMedium)
                        Text(Fmt.dateTime(a.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item {
                Column(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    ErrorText(ui.error)
                    if (ui.loading) CircularProgressIndicator()
                    else if (!ui.endReached || ui.error != null) OutlinedButton(onClick = vm::loadMore) { Text(stringResource(if (ui.error != null) R.string.retry else R.string.load_more)) }
                }
            }
        }
    }
}
