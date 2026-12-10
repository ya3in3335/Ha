package com.jeeb.app.ui.screens.items

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.TextButton
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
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

enum class EntryMode { BULK, SINGLE }

/** One line of the bulk entry table. [key] keeps Compose focus stable while rows are added/removed. */
data class BulkRow(
    val key: Long,
    val name: String = "",
    val quantity: String = "1",
    val unit: String = Units.defaults.first(),
    val quantityError: Boolean = false,
)

data class ItemEditorUi(
    val mode: EntryMode = EntryMode.BULK,
    val rows: List<BulkRow> = listOf(BulkRow(0)),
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

    private var nextKey = 1L

    fun setMode(mode: EntryMode) = _ui.update { it.copy(mode = mode) }

    /** Edits a row; typing into the last row opens a fresh empty one below it. */
    fun updateRow(key: Long, block: (BulkRow) -> BulkRow) = _ui.update { u ->
        var rows = u.rows.map { if (it.key == key) block(it) else it }
        val last = rows.last()
        if (last.name.isNotBlank() && rows.size < MAX_BULK_ROWS) rows = rows + BulkRow(nextKey++, unit = last.unit)
        u.copy(rows = rows)
    }

    fun addRow() = _ui.update { u ->
        if (u.rows.size >= MAX_BULK_ROWS) u else u.copy(rows = u.rows + BulkRow(nextKey++, unit = u.rows.last().unit))
    }

    fun removeRow(key: Long) = _ui.update { u ->
        val rows = u.rows.filterNot { it.key == key }
        u.copy(rows = rows.ifEmpty { listOf(BulkRow(nextKey++)) })
    }

    fun saveBulk() {
        val u = _ui.value
        val filled = u.rows.filter { it.name.isNotBlank() }
        if (filled.isEmpty()) { message("اكتب سلعة واحدة على الأقل"); return }
        val checked = u.rows.map { r -> if (r.name.isBlank()) r else r.copy(quantityError = parseQuantity(r.quantity) == null) }
        if (checked.any { it.quantityError }) { _ui.update { it.copy(rows = checked) }; message("أدخل كمية صحيحة أكبر من صفر"); return }
        val drafts = filled.map { r -> ItemDraft(r.name.trim(), "", parseQuantity(r.quantity)!!, r.unit, u.branchId, "", Priority.NORMAL) }
        _ui.update { it.copy(saving = true) }
        launchSafely(onError = { _ui.update { s -> s.copy(saving = false) }; message(it) }) {
            drafts.forEach { items.add(ws, listId, it) }
            message("تمت إضافة ${drafts.size} سلع")
            _done.send(Unit)
        }
    }

    fun save(addAnother: Boolean) {
        val u = _ui.value
        val qty = parseQuantity(u.quantity)
        val nameErr = u.name.isBlank()
        val qtyErr = qty == null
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

const val MAX_BULK_ROWS = 100

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BulkEntry(ui: ItemEditorUi, vm: ItemEditorViewModel) {
    BranchPicker(ui) { id -> vm.update { it.copy(branchId = id) } }
    Text(stringResource(R.string.item_bulk_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Card(shape = MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(vertical = 4.dp)) {
            ui.rows.forEachIndexed { index, row ->
                key(row.key) { BulkRowField(index, row, canRemove = ui.rows.size > 1, vm) }
                if (index < ui.rows.lastIndex) HorizontalDivider(Modifier.padding(horizontal = 12.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            }
        }
    }
    TextButton(onClick = vm::addRow, enabled = ui.rows.size < MAX_BULK_ROWS) {
        Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
        Text(stringResource(R.string.item_bulk_add_row), Modifier.padding(start = 6.dp))
    }
    val count = ui.rows.count { it.name.isNotBlank() }
    LoadingButton(
        if (count == 0) stringResource(R.string.item_bulk_save_empty) else stringResource(R.string.item_bulk_save, count),
        ui.saving, vm::saveBulk, Modifier.fillMaxWidth(), enabled = count > 0,
    )
}

@Composable
private fun BulkRowField(index: Int, row: BulkRow, canRemove: Boolean, vm: ItemEditorViewModel) {
    var unitMenu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("${index + 1}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(22.dp))
        OutlinedTextField(
            row.name, { v -> vm.updateRow(row.key) { it.copy(name = v.take(120)) } },
            placeholder = { Text(stringResource(R.string.item_bulk_row_name, index + 1)) },
            singleLine = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            modifier = Modifier.weight(1f),
        )
        OutlinedTextField(
            row.quantity, { v -> vm.updateRow(row.key) { it.copy(quantity = v.take(10), quantityError = false) } },
            placeholder = { Text(stringResource(R.string.item_bulk_qty)) },
            isError = row.quantityError, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
            modifier = Modifier.width(72.dp),
        )
        Box {
            AssistChip(onClick = { unitMenu = true }, label = { Text(row.unit, maxLines = 1) })
            DropdownMenu(unitMenu, { unitMenu = false }) {
                Units.defaults.forEach { u ->
                    DropdownMenuItem(text = { Text(u) }, onClick = { unitMenu = false; vm.updateRow(row.key) { it.copy(unit = u) } })
                }
            }
        }
        // Fixed slot so every row's fields line up, with or without the remove button.
        Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
            if (canRemove && row.name.isNotEmpty()) {
                IconButton(onClick = { vm.removeRow(row.key) }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Outlined.Close, stringResource(R.string.item_bulk_remove_row), Modifier.size(18.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BranchPicker(ui: ItemEditorUi, onPick: (String) -> Unit) {
    Text(stringResource(R.string.item_branch), style = MaterialTheme.typography.titleSmall)
    if (ui.branches.isEmpty()) Text(stringResource(R.string.list_no_branches), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ui.branches.forEach { b -> FilterChip(ui.branchId == b.id, { onPick(b.id) }, label = { Text(b.name) }) }
    }
}

/** Parses a user-typed quantity (Latin or Arabic digits and separators); null when invalid. */
fun parseQuantity(raw: String): Double? {
    val normalized = raw.trim().map { c -> if (c in '٠'..'٩') '0' + (c - '٠') else c }.joinToString("")
        .replace(',', '.').replace('٫', '.')
    val q = normalized.toDoubleOrNull() ?: return null
    return q.takeIf { it > 0 && it <= 1_000_000 }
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
    LaunchedEffect(ui.addedCount, ui.mode) { if (ui.isNew && ui.mode == EntryMode.SINGLE) runCatching { nameFocus.requestFocus() } }

    Scaffold(
        topBar = {
            JeebTopBar(stringResource(if (ui.isNew) R.string.item_new else R.string.item_edit), onBack = onDone, actions = {
                if (itemId != null) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Outlined.DeleteOutline, stringResource(R.string.delete)) }
            })
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { p ->
        Column(Modifier.padding(p).imePadding().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (ui.isNew) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf(EntryMode.BULK to R.string.item_mode_bulk, EntryMode.SINGLE to R.string.item_mode_single).forEachIndexed { i, (m, label) ->
                        SegmentedButton(
                            selected = ui.mode == m, onClick = { vm.setMode(m) },
                            shape = SegmentedButtonDefaults.itemShape(i, 2),
                            icon = {},
                        ) { Text(stringResource(label)) }
                    }
                }
            }
            if (ui.isNew && ui.mode == EntryMode.BULK) {
                BulkEntry(ui, vm)
                return@Column
            }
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
            BranchPicker(ui) { id -> vm.update { it.copy(branchId = id) } }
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
