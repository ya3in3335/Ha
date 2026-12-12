package com.jeeb.app.ui.screens.branches

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.jeeb.app.R
import com.jeeb.app.domain.model.Branch
import com.jeeb.app.domain.model.Item
import com.jeeb.app.domain.model.Permission
import com.jeeb.app.domain.repository.BranchRepository
import com.jeeb.app.domain.repository.ItemRepository
import com.jeeb.app.domain.repository.WorkspaceRepository
import com.jeeb.app.ui.components.BaseViewModel
import com.jeeb.app.ui.components.ConfirmDialog
import com.jeeb.app.ui.components.EmptyState
import com.jeeb.app.ui.components.JeebTopBar
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class BranchesUi(
    val workspaceId: String = "",
    val branches: List<Branch> = emptyList(),
    val openItemCounts: Map<String, Int> = emptyMap(),
    val canManage: Boolean = false,
    val loaded: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class BranchesViewModel @Inject constructor(
    private val workspaces: WorkspaceRepository,
    private val repo: BranchRepository,
    items: ItemRepository,
    private val planGuard: com.jeeb.app.domain.usecase.PlanGuard,
) : BaseViewModel() {
    val ui: StateFlow<BranchesUi> = workspaces.activeWorkspaceId.filterNotNull().flatMapLatest { ws ->
        combine(repo.branches(ws), items.activeItems(ws), workspaces.me(ws)) { b, i: List<Item>, me ->
            BranchesUi(ws, b, i.filter { !it.status.isClosed }.groupingBy { it.branchId }.eachCount(), me?.has(Permission.MANAGE_BRANCHES) == true, true)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), BranchesUi())

    private suspend fun ws() = workspaces.activeWorkspaceId.filterNotNull().first()

    fun save(id: String?, name: String, description: String) = launchSafely {
        if (name.isBlank()) { message("اسم الفرع مطلوب"); return@launchSafely }
        if (id == null) { planGuard.check(ws(), com.jeeb.app.domain.model.LimitKind.BRANCHES); repo.create(ws(), name, description) } else repo.update(ws(), id, name, description)
    }

    fun delete(id: String) = launchSafely { repo.delete(ws(), id) }

    fun move(index: Int, delta: Int) = launchSafely {
        val list = ui.value.branches.map { it.id }.toMutableList()
        val target = index + delta
        if (target !in list.indices) return@launchSafely
        list.add(target, list.removeAt(index))
        repo.reorder(ws(), list)
    }
}

@Composable
fun BranchesScreen(vm: BranchesViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
    var editing by remember { mutableStateOf<Branch?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Branch?>(null) }

    Scaffold(
        topBar = { JeebTopBar(stringResource(R.string.branches_title), subtitle = if (ui.loaded) "${ui.branches.size}" else null) },
        floatingActionButton = {
            if (ui.canManage) ExtendedFloatingActionButton(onClick = { creating = true }, icon = { Icon(Icons.Default.Add, null) }, text = { Text(stringResource(R.string.branch_new)) })
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { p ->
        LazyColumn(Modifier.padding(p), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (ui.loaded && ui.branches.isEmpty()) item { EmptyState(Icons.Outlined.Category, stringResource(R.string.branches_empty)) }
            itemsIndexed(ui.branches, key = { _, b -> b.id }) { index, b ->
                Card(shape = MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("%02d".format(java.util.Locale.US, index + 1), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(b.name, style = MaterialTheme.typography.titleMedium)
                                if (b.pendingSync) Icon(Icons.Outlined.CloudUpload, null, Modifier.padding(start = 6.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (b.description.isNotBlank()) Text(b.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            val open = ui.openItemCounts[b.id] ?: 0
                            if (open > 0) Text("$open سلعة مطلوبة حالياً", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                        }
                        if (ui.canManage) {
                            IconButton(onClick = { vm.move(index, -1) }, enabled = index > 0) { Icon(Icons.Outlined.KeyboardArrowUp, stringResource(R.string.branch_move_up)) }
                            IconButton(onClick = { vm.move(index, 1) }, enabled = index < ui.branches.lastIndex) { Icon(Icons.Outlined.KeyboardArrowDown, stringResource(R.string.branch_move_down)) }
                            IconButton(onClick = { editing = b }) { Icon(Icons.Outlined.Edit, stringResource(R.string.edit)) }
                            IconButton(onClick = { deleting = b }) { Icon(Icons.Outlined.DeleteOutline, stringResource(R.string.delete)) }
                        }
                    }
                }
            }
        }
    }

    if (creating || editing != null) {
        BranchDialog(editing, onDismiss = { creating = false; editing = null }, onSave = { n, d -> vm.save(editing?.id, n, d) })
    }
    deleting?.let { b ->
        ConfirmDialog(stringResource(R.string.delete) + " «${b.name}»", stringResource(R.string.branch_delete_body), stringResource(R.string.delete), { vm.delete(b.id) }, { deleting = null })
    }
}

@Composable
private fun BranchDialog(branch: Branch?, onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var name by remember { mutableStateOf(branch?.name.orEmpty()) }
    var desc by remember { mutableStateOf(branch?.description.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (branch == null) R.string.branch_new else R.string.branch_edit)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(name, { name = it.take(60) }, label = { Text(stringResource(R.string.branch_name)) }, placeholder = { Text(stringResource(R.string.branch_name_hint)) }, singleLine = true)
                OutlinedTextField(desc, { desc = it.take(300) }, label = { Text(stringResource(R.string.branch_description) + " (" + stringResource(R.string.optional) + ")") })
            }
        },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onSave(name, desc); onDismiss() }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
