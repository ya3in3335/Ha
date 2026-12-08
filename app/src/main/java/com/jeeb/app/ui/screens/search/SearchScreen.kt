package com.jeeb.app.ui.screens.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.jeeb.app.R
import com.jeeb.app.domain.model.Branch
import com.jeeb.app.domain.model.Item
import com.jeeb.app.domain.model.ItemStatus
import com.jeeb.app.domain.model.Member
import com.jeeb.app.domain.model.Priority
import com.jeeb.app.domain.model.Quantities
import com.jeeb.app.domain.model.ShoppingList
import com.jeeb.app.domain.repository.BranchRepository
import com.jeeb.app.domain.repository.ItemRepository
import com.jeeb.app.domain.repository.ListRepository
import com.jeeb.app.domain.repository.WorkspaceRepository
import com.jeeb.app.ui.components.BaseViewModel
import com.jeeb.app.ui.components.EmptyState
import com.jeeb.app.ui.components.Fmt
import com.jeeb.app.ui.components.ItemStatusPill
import com.jeeb.app.ui.components.JeebTopBar
import com.jeeb.app.ui.components.SectionHeader
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import javax.inject.Inject

enum class DateFilter { ANY, TODAY, TOMORROW, WEEK }

data class SearchFilters(
    val status: ItemStatus? = null,
    val priority: Priority? = null,
    val branchId: String? = null,
    val date: DateFilter = DateFilter.ANY,
) { val active get() = status != null || priority != null || branchId != null || date != DateFilter.ANY }

data class SearchUi(
    val workspaceId: String = "",
    val query: String = "",
    val filters: SearchFilters = SearchFilters(),
    val items: List<Pair<Item, ShoppingList?>> = emptyList(),
    val lists: List<ShoppingList> = emptyList(),
    val branches: List<Branch> = emptyList(),
    val allBranches: List<Branch> = emptyList(),
    val members: List<Member> = emptyList(),
)

/** Searches the locally synced data (instant, offline-capable, zero Firestore reads). */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    workspaces: WorkspaceRepository,
    lists: ListRepository,
    items: ItemRepository,
    branches: BranchRepository,
) : BaseViewModel() {
    private val query = MutableStateFlow("")
    val queryText: StateFlow<String> = query
    private val filters = MutableStateFlow(SearchFilters())

    val ui: StateFlow<SearchUi> = workspaces.activeWorkspaceId.filterNotNull().flatMapLatest { ws ->
        val data = combine(lists.activeLists(ws), items.activeItems(ws), branches.branches(ws), workspaces.members(ws)) { l, i, b, m -> Data(l, i, b, m) }
        combine(data, query.debounce(150), filters) { d, q, f -> compute(ws, d, q.trim(), f) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SearchUi())

    private data class Data(val lists: List<ShoppingList>, val items: List<Item>, val branches: List<Branch>, val members: List<Member>)

    private fun compute(ws: String, d: Data, q: String, f: SearchFilters): SearchUi {
        val listById = d.lists.associateBy { it.id }
        val branchById = d.branches.associateBy { it.id }
        val memberById = d.members.associateBy { it.uid }
        val now = System.currentTimeMillis()
        fun dateOk(millis: Long?): Boolean {
            if (f.date == DateFilter.ANY) return true
            millis ?: return false
            return when (f.date) {
                DateFilter.TODAY -> Fmt.sameDay(millis, now)
                DateFilter.TOMORROW -> Fmt.sameDay(millis, now + 86_400_000)
                DateFilter.WEEK -> millis in Fmt.startOfDay(now)..(Fmt.startOfDay(now) + 7 * 86_400_000)
                DateFilter.ANY -> true
            }
        }
        fun matches(vararg fields: String?) = q.isEmpty() || fields.any { it != null && it.contains(q, ignoreCase = true) }

        val items = d.items.filter { i ->
            val list = listById[i.listId]
            (f.status == null || i.status == f.status) &&
                (f.priority == null || i.priority == f.priority) &&
                (f.branchId == null || i.branchId == f.branchId) &&
                dateOk(list?.requiredDate ?: i.createdAt) &&
                matches(i.name, i.notes, i.description, branchById[i.branchId]?.name, list?.title, memberById[i.createdBy]?.username, Fmt.date(i.createdAt), list?.requiredDate?.let(Fmt::date))
        }.take(100).map { it to listById[it.listId] }

        val itemFilterOnly = f.status != null || f.priority != null
        val lists = if (itemFilterOnly) emptyList() else d.lists.filter { l ->
            (f.branchId == null || f.branchId in l.branchIds) && dateOk(l.requiredDate ?: l.createdAt) &&
                matches(l.title, l.notes, l.description, memberById[l.createdBy]?.username, l.requiredDate?.let(Fmt::date), Fmt.date(l.createdAt))
        }
        val showOthers = q.isNotEmpty() && !f.active
        return SearchUi(
            workspaceId = ws, query = q, filters = f, items = if (q.isEmpty() && !f.active) emptyList() else items,
            lists = if (q.isEmpty() && !f.active) emptyList() else lists,
            branches = if (showOthers) d.branches.filter { matches(it.name, it.description) } else emptyList(),
            allBranches = d.branches,
            members = if (showOthers) d.members.filter { matches(it.username, it.displayName) } else emptyList(),
        )
    }

    fun setQuery(q: String) { query.value = q }
    fun setFilters(block: (SearchFilters) -> SearchFilters) = filters.update(block)
}

@Composable
fun SearchScreen(onBack: () -> Unit, onOpenList: (String, String) -> Unit, vm: SearchViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val text by vm.queryText.collectAsStateWithLifecycle()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    Scaffold(topBar = { JeebTopBar(stringResource(R.string.search), onBack = onBack) }) { p ->
        LazyColumn(Modifier.padding(p), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 32.dp)) {
            item {
                OutlinedTextField(
                    text, { vm.setQuery(it) },
                    leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    placeholder = { Text(stringResource(R.string.search_hint)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
            }
            item { Filters(ui, vm) }
            val empty = ui.items.isEmpty() && ui.lists.isEmpty() && ui.branches.isEmpty() && ui.members.isEmpty()
            if (empty && (ui.query.isNotEmpty() || ui.filters.active)) item { EmptyState(Icons.Outlined.SearchOff, stringResource(R.string.search_no_results)) }

            if (ui.lists.isNotEmpty()) item { SectionHeader(stringResource(R.string.search_lists) + " (${ui.lists.size})") }
            items(ui.lists, key = { "l" + it.id }) { l ->
                ListItem(
                    headlineContent = { Text(l.title) },
                    supportingContent = { Text(l.requiredDate?.let(Fmt::dueLabel) ?: Fmt.date(l.createdAt)) },
                    modifier = Modifier.clickable { onOpenList(ui.workspaceId, l.id) },
                )
            }
            if (ui.items.isNotEmpty()) item { SectionHeader(stringResource(R.string.search_items) + " (${ui.items.size})") }
            items(ui.items, key = { "i" + it.first.id }) { (i, l) ->
                ListItem(
                    headlineContent = { Text(i.name) },
                    supportingContent = {
                        val branch = ui.allBranches.firstOrNull { it.id == i.branchId }?.name
                        Text(listOfNotNull("${Quantities.format(i.quantity)} ${i.unit}", branch, l?.title).joinToString(" · "))
                    },
                    trailingContent = { ItemStatusPill(i.status) },
                    modifier = Modifier.clickable { onOpenList(ui.workspaceId, i.listId) },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            if (ui.branches.isNotEmpty()) item { SectionHeader(stringResource(R.string.search_branches)) }
            items(ui.branches, key = { "b" + it.id }) { b -> ListItem(headlineContent = { Text(b.name) }, supportingContent = { if (b.description.isNotBlank()) Text(b.description) }) }
            if (ui.members.isNotEmpty()) item { SectionHeader(stringResource(R.string.search_members)) }
            items(ui.members, key = { "m" + it.uid }) { m -> ListItem(headlineContent = { Text("@${m.username}") }, supportingContent = { Text(m.role.labelAr) }) }
        }
    }
}

@Composable
private fun Filters(ui: SearchUi, vm: SearchViewModel) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        DropdownChip(stringResource(R.string.filter_status), ui.filters.status?.labelAr, ItemStatus.entries.map { it.labelAr to it }) { s -> vm.setFilters { it.copy(status = s) } }
        DropdownChip(stringResource(R.string.filter_priority), ui.filters.priority?.labelAr, Priority.entries.map { it.labelAr to it }) { s -> vm.setFilters { it.copy(priority = s) } }
        DropdownChip(stringResource(R.string.filter_branch), ui.allBranches.firstOrNull { it.id == ui.filters.branchId }?.name, ui.allBranches.map { it.name to it.id }) { s -> vm.setFilters { it.copy(branchId = s) } }
        DropdownChip(
            stringResource(R.string.filter_date),
            when (ui.filters.date) { DateFilter.ANY -> null; DateFilter.TODAY -> stringResource(R.string.date_today); DateFilter.TOMORROW -> stringResource(R.string.date_tomorrow); DateFilter.WEEK -> stringResource(R.string.date_week) },
            listOf(stringResource(R.string.date_today) to DateFilter.TODAY, stringResource(R.string.date_tomorrow) to DateFilter.TOMORROW, stringResource(R.string.date_week) to DateFilter.WEEK),
        ) { d -> vm.setFilters { it.copy(date = d ?: DateFilter.ANY) } }
        if (ui.filters.active) TextButton(onClick = { vm.setFilters { SearchFilters() } }) { Text(stringResource(R.string.filter_clear)) }
    }
}

@Composable
private fun <T> DropdownChip(label: String, selected: String?, options: List<Pair<String, T>>, onSelect: (T?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(selected != null, { open = true }, label = { Text(if (selected != null) "$label: $selected" else label) })
        DropdownMenu(open, { open = false }) {
            DropdownMenuItem({ Text(stringResource(R.string.all)) }, { onSelect(null); open = false })
            options.forEach { (text, value) -> DropdownMenuItem({ Text(text) }, { onSelect(value); open = false }) }
        }
    }
}

