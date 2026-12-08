package com.jeeb.app.ui.screens.items

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.jeeb.app.R
import com.jeeb.app.domain.model.Branch
import com.jeeb.app.domain.model.Priority
import com.jeeb.app.domain.model.Quantities
import com.jeeb.app.domain.model.Units
import com.jeeb.app.domain.repository.BranchRepository
import com.jeeb.app.domain.repository.ItemDraft
import com.jeeb.app.domain.repository.ItemRepository
import com.jeeb.app.domain.repository.ListRepository
import com.jeeb.app.ui.components.BaseViewModel
import com.jeeb.app.ui.components.ConfirmDialog
import com.jeeb.app.ui.components.ErrorText
import com.jeeb.app.ui.components.JeebTopBar
import com.jeeb.app.ui.components.LoadingButton
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ItemEditorUi(
    val name: String = "",
    val quantity: String = "1",
    val unit: String = Units.defaults.first(),
    val customUnit: Boolean = false,
    val branchId: String = "",
    val description: String = "",
    val notes: String = "",
    val priority: Priority = Priority.NORMAL,
    val branches: List<Branch> = emptyList(),
    val isNew: Boolean = true,
    val saving: Boolean = false,
    val nameError: Boolean = false,
    val quantityError: Boolean = false,
    val addedCount: Int = 0,
)

@HiltViewModel
class ItemEditorViewModel @Inject constructor(
    private val items: ItemRepository,
    branches: BranchRepository,
    lists: ListRepository,
    savedState: SavedStateHandle,
) : BaseViewModel() {
    private val ws: String = savedState["ws"] ?: ""
    private val listId: String = savedState["listId"] ?: ""
    private val itemId: String? = savedState["itemId"]
    private val presetBranch: String? = savedState["branchId"]

    private val _ui = MutableStateFlow(ItemEditorUi(isNew = itemId == null))
    val ui: StateFlow<ItemEditorUi> = _ui
    private val _done = Channel<Unit>(Channel.CONFLATED)
    val done = _done.receiveAsFlow()

    init {
        viewModelScope.launch {
            val allBranches = branches.branches(ws).first()
            val list = lists.list(ws, listId).first()
            // Prefer the list's selected branches, in branch order; fall back to all branches.
            val listBranches = list?.branchIds.orEmpty()
            val ordered = allBranches.sortedBy { if (it.id in listBranches) 0 else 1 }
            _ui.update { it.copy(branches = ordered, branchId = presetBranch ?: listBranches.firstOrNull() ?: ordered.firstOrNull()?.id.orEmpty()) }
            if (itemId != null) {
                items.items(ws, listId).first().firstOrNull { it.id == itemId }?.let { i ->
                    _ui.update {
                        it.copy(
                            name = i.name, quantity = Quantities.format(i.quantity), unit = i.unit, customUnit = i.unit !in Units.defaults,
                            branchId = i.branchId, description = i.description, notes = i.notes, priority = i.priority,
                        )
                    }
                }
            }
        }
    }

    fun update(block: (ItemEditorUi) -> ItemEditorUi) = _ui.update(block)

    fun save(addAnother: Boolean) {
        val u = _ui.value
        val qty = u.quantity.replace(',', '.').replace('٫', '.').toDoubleOrNull()
        val nameErr = u.name.isBlank()
        val qtyErr = qty == null || qty <= 0 || qty > 1_000_000
        if (nameErr || qtyErr || u.unit.isBlank()) { _ui.update { it.copy(nameError = nameErr, quantityError = qtyErr) }; return }
        val draft = ItemDraft(u.name, u.description, qty!!, u.unit, u.branchId, u.notes, u.priority)
        _ui.update { it.copy(saving = true) }
        launchSafely(onError = { _ui.update { s -> s.copy(saving = false) }; message(it) }) {
            if (itemId == null) items.add(ws, listId, draft) else items.update(ws, listId, itemId, draft)
            if (addAnother) {
                _ui.update {
                    it.copy(name = "", quantity = "1", description = "", notes = "", priority = Priority.NORMAL, saving = false, addedCount = it.addedCount + 1)
                }
                message("تمت إضافة «${draft.name}»")
            } else _done.send(Unit)
        }
    }

    fun delete() = launchSafely {
        if (itemId != null) items.delete(ws, listId, itemId)
        _done.send(Unit)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ItemEditorScreen(
    @Suppress("UNUSED_PARAMETER") workspaceId: String,
    @Suppress("UNUSED_PARAMETER") listId: String,
    itemId: String?,
    @Suppress("UNUSED_PARAMETER") branchId: String?,
    onDone: () -> Unit,
    vm: ItemEditorViewModel = hiltViewModel(),
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val nameFocus = remember { FocusRequester() }
    var confirmDelete by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
    LaunchedEffect(Unit) { vm.done.collect { onDone() } }
    LaunchedEffect(ui.addedCount) { if (ui.isNew) runCatching { nameFocus.requestFocus() } }

    Scaffold(
        topBar = {
            JeebTopBar(stringResource(if (ui.isNew) R.string.item_new else R.string.item_edit), onBack = onDone, actions = {
                if (itemId != null) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Outlined.DeleteOutline, stringResource(R.string.delete)) }
            })
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { p ->
        Column(Modifier.padding(p).imePadding().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            OutlinedTextField(
                ui.name, { v -> vm.update { it.copy(name = v.take(120), nameError = false) } },
                label = { Text(stringResource(R.string.item_name)) },
                isError = ui.nameError, singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth().focusRequester(nameFocus),
            )
            if (ui.nameError) ErrorText(stringResource(R.string.item_name_required))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    ui.quantity, { v -> vm.update { it.copy(quantity = v.take(10), quantityError = false) } },
                    label = { Text(stringResource(R.string.item_quantity)) },
                    isError = ui.quantityError, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
                if (ui.customUnit) {
                    OutlinedTextField(
                        ui.unit, { v -> vm.update { it.copy(unit = v.take(30)) } },
                        label = { Text(stringResource(R.string.item_custom_unit)) }, singleLine = true, modifier = Modifier.weight(1f),
                    )
                }
            }
            if (ui.quantityError) ErrorText(stringResource(R.string.item_invalid_quantity))
            Text(stringResource(R.string.item_unit), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Units.defaults.forEach { u ->
                    FilterChip(!ui.customUnit && ui.unit == u, { vm.update { it.copy(unit = u, customUnit = false) } }, label = { Text(u) })
                }
                FilterChip(ui.customUnit, { vm.update { it.copy(customUnit = true, unit = if (it.customUnit) it.unit else "") } }, label = { Text("+ " + stringResource(R.string.item_custom_unit)) })
            }
            Text(stringResource(R.string.item_branch), style = MaterialTheme.typography.titleSmall)
            if (ui.branches.isEmpty()) Text(stringResource(R.string.list_no_branches), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ui.branches.forEach { b -> FilterChip(ui.branchId == b.id, { vm.update { it.copy(branchId = b.id) } }, label = { Text(b.name) }) }
            }
            Text(stringResource(R.string.item_priority), style = MaterialTheme.typography.titleSmall)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                Priority.entries.forEachIndexed { i, pr ->
                    SegmentedButton(
                        selected = ui.priority == pr, onClick = { vm.update { it.copy(priority = pr) } },
                        shape = SegmentedButtonDefaults.itemShape(i, Priority.entries.size),
                    ) { Text(pr.labelAr) }
                }
            }
            OutlinedTextField(
                ui.description, { v -> vm.update { it.copy(description = v.take(500)) } },
                label = { Text(stringResource(R.string.item_description) + " (" + stringResource(R.string.optional) + ")") }, modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                ui.notes, { v -> vm.update { it.copy(notes = v.take(500)) } },
                label = { Text(stringResource(R.string.item_notes) + " (" + stringResource(R.string.optional) + ")") }, modifier = Modifier.fillMaxWidth(), minLines = 2,
            )
            LoadingButton(stringResource(R.string.save), ui.saving, { vm.save(false) }, Modifier.fillMaxWidth())
            if (ui.isNew) OutlinedButton(onClick = { vm.save(true) }, enabled = !ui.saving, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.item_save_and_new)) }
        }
    }
    if (confirmDelete) ConfirmDialog(stringResource(R.string.delete_confirm_title), stringResource(R.string.delete_confirm_body), stringResource(R.string.delete), vm::delete, { confirmDelete = false })
}
