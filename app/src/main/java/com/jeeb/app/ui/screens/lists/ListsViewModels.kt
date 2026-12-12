package com.jeeb.app.ui.screens.lists

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.jeeb.app.domain.model.Branch
import com.jeeb.app.domain.model.Item
import com.jeeb.app.domain.model.ItemStatus
import com.jeeb.app.domain.model.ListStatus
import com.jeeb.app.domain.model.Member
import com.jeeb.app.domain.model.Priority
import com.jeeb.app.domain.model.ShoppingList
import com.jeeb.app.domain.repository.BranchRepository
import com.jeeb.app.domain.repository.ItemRepository
import com.jeeb.app.domain.repository.ListDraft
import com.jeeb.app.domain.repository.ListRepository
import com.jeeb.app.domain.repository.WorkspaceRepository
import com.jeeb.app.domain.usecase.BuildListDocument
import com.jeeb.app.domain.usecase.ListDocument
import com.jeeb.app.ui.components.BaseViewModel
import com.jeeb.app.ui.screens.home.ListSummary
import com.jeeb.app.ui.screens.home.summarize
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

// ── Lists screen ────────────────────────────────────────────────────────────
enum class ListFilter { ALL, OPEN, IN_PROGRESS, COMPLETED }

data class ListsUi(
    val workspaceId: String = "",
    val active: List<ListSummary> = emptyList(),
    val members: Map<String, Member> = emptyMap(),
    val canCreate: Boolean = false,
    val filter: ListFilter = ListFilter.ALL,
    val loaded: Boolean = false,
)

data class ArchiveUi(val items: List<ShoppingList> = emptyList(), val loading: Boolean = false, val endReached: Boolean = false, val error: String? = null)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ListsViewModel @Inject constructor(
    private val workspaces: WorkspaceRepository,
    private val lists: ListRepository,
    items: ItemRepository,
) : BaseViewModel() {
    private val filter = MutableStateFlow(ListFilter.ALL)

    val ui: StateFlow<ListsUi> = workspaces.activeWorkspaceId.filterNotNull().flatMapLatest { ws ->
        combine(lists.activeLists(ws), items.activeItems(ws), workspaces.members(ws), workspaces.me(ws), filter) { l, i, m, me, f ->
            val filtered = when (f) {
                ListFilter.ALL -> l
                ListFilter.OPEN -> l.filter { it.status == ListStatus.OPEN }
                ListFilter.IN_PROGRESS -> l.filter { it.status == ListStatus.IN_PROGRESS }
                ListFilter.COMPLETED -> l.filter { it.status == ListStatus.COMPLETED || it.status == ListStatus.CANCELLED }
            }
            ListsUi(ws, summarize(filtered, i), m.associateBy { it.uid }, me?.has(com.jeeb.app.domain.model.Permission.CREATE_LISTS) == true, f, true)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ListsUi())

    private val _archive = MutableStateFlow(ArchiveUi())
    val archive: StateFlow<ArchiveUi> = _archive

    fun setFilter(f: ListFilter) { filter.value = f }

    fun loadArchive(reset: Boolean = false) {
        val cur = _archive.value
        if (cur.loading || (cur.endReached && !reset)) return
        _archive.value = if (reset) ArchiveUi(loading = true) else cur.copy(loading = true, error = null)
        viewModelScope.launch {
            try {
                val ws = workspaces.activeWorkspaceId.filterNotNull().first()
                val after = if (reset) null else _archive.value.items.lastOrNull()?.updatedAt
                val page = lists.loadArchivedPage(ws, PAGE, after)
                _archive.update { it.copy(items = (if (reset) page else it.items + page).distinctBy { l -> l.id }, loading = false, endReached = page.size < PAGE) }
            } catch (e: Exception) {
                _archive.update { it.copy(loading = false, error = e.message) }
            }
        }
    }

    companion object { const val PAGE = 20 }
}

// ── List editor ─────────────────────────────────────────────────────────────
data class ListEditorUi(
    val title: String = "",
    val description: String = "",
    val notes: String = "",
    val requiredDate: Long? = null,
    val branchIds: Set<String> = emptySet(),
    val branches: List<Branch> = emptyList(),
    val saving: Boolean = false,
    val isNew: Boolean = true,
)

@HiltViewModel
class ListEditorViewModel @Inject constructor(
    private val lists: ListRepository,
    private val branches: BranchRepository,
    private val planGuard: com.jeeb.app.domain.usecase.PlanGuard,
) : BaseViewModel() {
    private val _ui = MutableStateFlow(ListEditorUi())
    val ui: StateFlow<ListEditorUi> = _ui
    private val _saved = Channel<String>(Channel.CONFLATED)
    val saved = _saved.receiveAsFlow()
    private var ws = ""
    private var listId: String? = null

    fun init(workspaceId: String, id: String?) {
        if (ws.isNotEmpty()) return
        ws = workspaceId; listId = id
        viewModelScope.launch { branches.branches(ws).collect { b -> _ui.update { it.copy(branches = b) } } }
        if (id == null) {
            // Default: needed tomorrow — the app's core use case.
            val tomorrow = com.jeeb.app.ui.components.Fmt.startOfDay(System.currentTimeMillis() + 86_400_000) + 12 * 3_600_000
            _ui.update { it.copy(requiredDate = tomorrow, title = "مشتريات الغد") }
        } else viewModelScope.launch {
            lists.list(ws, id).filterNotNull().first().let { l ->
                _ui.update {
                    it.copy(title = l.title, description = l.description, notes = l.notes, requiredDate = l.requiredDate, branchIds = l.branchIds.toSet(), isNew = false)
                }
            }
        }
    }

    fun update(block: (ListEditorUi) -> ListEditorUi) = _ui.update(block)
    fun toggleBranch(id: String) = _ui.update { it.copy(branchIds = if (id in it.branchIds) it.branchIds - id else it.branchIds + id) }

    fun save() {
        val u = _ui.value
        if (u.title.isBlank()) { message("عنوان القائمة مطلوب"); return }
        _ui.update { it.copy(saving = true) }
        val ordered = u.branches.map { it.id }.filter { it in u.branchIds }
        val draft = ListDraft(u.title, u.description, u.notes, u.requiredDate, ordered)
        launchSafely(onError = { _ui.update { s -> s.copy(saving = false) }; message(it) }) {
            val id = listId?.also { lists.update(ws, it, draft) }
                ?: run { planGuard.check(ws, com.jeeb.app.domain.model.LimitKind.OPEN_LISTS); lists.create(ws, draft) }
            _saved.send(id)
        }
    }
}

// ── List details (order document) ───────────────────────────────────────────
enum class ItemFilter { ALL, REMAINING, DONE, URGENT }

data class ListDetailsUi(
    val loaded: Boolean = false,
    val list: ShoppingList? = null,
    val document: ListDocument = ListDocument(emptyList(), 0, 0),
    val branches: List<Branch> = emptyList(),
    val members: Map<String, Member> = emptyMap(),
    val me: Member? = null,
    val myUid: String? = null,
    val filter: ItemFilter = ItemFilter.ALL,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ListDetailsViewModel @Inject constructor(
    private val lists: ListRepository,
    private val itemsRepo: ItemRepository,
    branches: BranchRepository,
    workspaces: WorkspaceRepository,
    savedState: SavedStateHandle,
) : BaseViewModel() {
    private val ws: String = savedState["ws"] ?: ""
    private val listId: String = savedState["listId"] ?: ""
    private val filter = MutableStateFlow(ItemFilter.ALL)

    val ui: StateFlow<ListDetailsUi> = combine(
        lists.list(ws, listId),
        itemsRepo.items(ws, listId),
        branches.branches(ws),
        combine(workspaces.members(ws), workspaces.me(ws)) { m, me -> m to me },
        filter,
    ) { list, items, b, (m, me), f ->
        val visible = when (f) {
            ItemFilter.ALL -> items
            ItemFilter.REMAINING -> items.filter { !it.status.isClosed }
            ItemFilter.DONE -> items.filter { it.status.isClosed }
            ItemFilter.URGENT -> items.filter { it.priority == Priority.URGENT }
        }
        val doc = BuildListDocument(visible, b, list?.branchIds.orEmpty())
        ListDetailsUi(true, list, doc.copy(totalItems = items.size, doneItems = items.count { it.status.isClosed }), b, m.associateBy { it.uid }, me, me?.uid, f)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ListDetailsUi())

    init {
        // Archived lists are not covered by the live listener → fetch their items once.
        viewModelScope.launch {
            val l = lists.list(ws, listId).first()
            if (l == null || l.archived) itemsRepo.refreshList(ws, listId)
        }
    }

    fun setFilter(f: ItemFilter) { filter.value = f }

    fun markReceived(item: Item) = launchSafely { itemsRepo.setStatus(ws, listId, item.id, ItemStatus.RECEIVED) }
    fun setStatus(item: Item, s: ItemStatus) = launchSafely {
        val received = when (s) { ItemStatus.RECEIVED -> item.quantity; ItemStatus.NOT_ORDERED -> 0.0; else -> null }
        itemsRepo.setStatus(ws, listId, item.id, s, received)
    }
    fun setReceived(item: Item, qty: Double) = launchSafely { itemsRepo.setStatus(ws, listId, item.id, ItemStatus.PARTIAL, qty) }
    fun move(item: Item, branchId: String) = launchSafely { itemsRepo.move(ws, listId, item.id, branchId) }
    fun deleteItem(item: Item) = launchSafely { itemsRepo.delete(ws, listId, item.id) }

    fun setListStatus(s: ListStatus) = launchSafely { lists.setStatus(ws, listId, s) }
    fun setArchived(a: Boolean) = launchSafely { lists.setArchived(ws, listId, a) }
    fun deleteList(onDone: () -> Unit) = launchSafely { lists.delete(ws, listId); onDone() }
}
