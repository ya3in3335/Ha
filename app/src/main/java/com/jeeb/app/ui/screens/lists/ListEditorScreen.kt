package com.jeeb.app.ui.screens.lists

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jeeb.app.R
import com.jeeb.app.ui.components.Fmt
import com.jeeb.app.ui.components.JeebTopBar
import com.jeeb.app.ui.components.LoadingButton
import java.util.Calendar
import java.util.TimeZone

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ListEditorScreen(
    workspaceId: String,
    listId: String?,
    onBack: () -> Unit,
    onSaved: (String) -> Unit,
    vm: ListEditorViewModel = hiltViewModel(),
) {
    LaunchedEffect(workspaceId, listId) { vm.init(workspaceId, listId) }
    val ui by vm.ui.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
    LaunchedEffect(Unit) { vm.saved.collect { onSaved(it) } }
    var showDate by remember { mutableStateOf(false) }

    Scaffold(
        topBar = { JeebTopBar(stringResource(if (ui.isNew) R.string.list_new else R.string.list_edit), onBack = onBack) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { p ->
        Column(
            Modifier.padding(p).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            OutlinedTextField(
                ui.title, { v -> vm.update { it.copy(title = v.take(100)) } },
                label = { Text(stringResource(R.string.list_title_label)) },
                placeholder = { Text(stringResource(R.string.list_title_hint)) },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            OutlinedButton(onClick = { showDate = true }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Outlined.Event, null)
                Text(
                    "  " + stringResource(R.string.list_required_date) + ": " + (ui.requiredDate?.let { Fmt.dueLabel(it) } ?: stringResource(R.string.list_pick_date)),
                )
            }
            Text(stringResource(R.string.list_branches), style = MaterialTheme.typography.titleSmall)
            if (ui.branches.isEmpty()) {
                Text(stringResource(R.string.list_no_branches), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ui.branches.forEach { b ->
                    val selected = b.id in ui.branchIds
                    FilterChip(
                        selected = selected, onClick = { vm.toggleBranch(b.id) }, label = { Text(b.name) },
                        leadingIcon = if (selected) { { Icon(Icons.Default.Check, null) } } else null,
                    )
                }
            }
            OutlinedTextField(
                ui.description, { v -> vm.update { it.copy(description = v.take(500)) } },
                label = { Text(stringResource(R.string.list_description) + " (" + stringResource(R.string.optional) + ")") },
                modifier = Modifier.fillMaxWidth(), minLines = 2,
            )
            OutlinedTextField(
                ui.notes, { v -> vm.update { it.copy(notes = v.take(1000)) } },
                label = { Text(stringResource(R.string.list_notes) + " (" + stringResource(R.string.optional) + ")") },
                placeholder = { Text("يرجى إحضار جميع السلع المطلوبة.") },
                modifier = Modifier.fillMaxWidth(), minLines = 3,
            )
            LoadingButton(stringResource(R.string.save), ui.saving, vm::save, Modifier.fillMaxWidth(), enabled = ui.title.isNotBlank())
        }
    }

    if (showDate) {
        // DatePicker works in UTC millis; convert to/from local noon to avoid off-by-one days.
        val state = rememberDatePickerState(initialSelectedDateMillis = ui.requiredDate?.let(::localToUtcDate))
        DatePickerDialog(
            onDismissRequest = { showDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { utc -> vm.update { it.copy(requiredDate = utcDateToLocalNoon(utc)) } }
                    showDate = false
                }) { Text(stringResource(R.string.confirm)) }
            },
            dismissButton = { TextButton(onClick = { showDate = false }) { Text(stringResource(R.string.cancel)) } },
        ) { DatePicker(state) }
    }
}

private fun localToUtcDate(local: Long): Long {
    val c = Calendar.getInstance().apply { timeInMillis = local }
    return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        clear(); set(c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH))
    }.timeInMillis
}

private fun utcDateToLocalNoon(utc: Long): Long {
    val u = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = utc }
    return Calendar.getInstance().apply {
        clear(); set(u.get(Calendar.YEAR), u.get(Calendar.MONTH), u.get(Calendar.DAY_OF_MONTH), 12, 0)
    }.timeInMillis
}
