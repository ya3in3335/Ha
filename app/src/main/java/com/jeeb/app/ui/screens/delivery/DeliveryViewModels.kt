package com.jeeb.app.ui.screens.delivery

import androidx.lifecycle.viewModelScope
import com.jeeb.app.domain.model.Customer
import com.jeeb.app.domain.model.CustomerDraft
import com.jeeb.app.domain.model.Member
import com.jeeb.app.domain.model.Role
import com.jeeb.app.domain.model.WorkspaceInvite
import com.jeeb.app.domain.model.WorkspacePlan
import com.jeeb.app.domain.repository.CustomerRepository
import com.jeeb.app.domain.repository.PlanRepository
import com.jeeb.app.domain.repository.WorkspaceRepository
import com.jeeb.app.ui.components.BaseViewModel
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
import javax.inject.Inject

/** Invitations the signed-in user received by username: accept or decline. */
@HiltViewModel
class InvitesViewModel @Inject constructor(private val repo: WorkspaceRepository) : BaseViewModel() {
    val invites: StateFlow<List<WorkspaceInvite>> = repo.myInvites.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    private val _busy = MutableStateFlow<String?>(null)
    val busy: StateFlow<String?> = _busy
    private val _accepted = Channel<String>(Channel.CONFLATED)
    val accepted = _accepted.receiveAsFlow()

    fun accept(i: WorkspaceInvite) {
        _busy.value = i.workspaceId
        launchSafely(onError = { _busy.value = null; message(it) }) {
            repo.acceptInvite(i.workspaceId)
            _busy.value = null
            message("انضممت إلى «${i.workspaceName}»")
            _accepted.send(i.workspaceId)
        }
    }

    fun decline(i: WorkspaceInvite) {
        _busy.value = i.workspaceId
        launchSafely(onError = { _busy.value = null; message(it) }) {
            repo.declineInvite(i.workspaceId)
            _busy.value = null
            message("رفضت الدعوة")
        }
    }
}

data class CustomersUi(
    val loading: Boolean = true,
    val workspaceId: String = "",
    val workspaceName: String = "",
    val plan: WorkspacePlan = WorkspacePlan(),
    val me: Member? = null,
    val members: List<Member> = emptyList(),
    val customers: List<Customer> = emptyList(),
) {
    val active: Boolean get() = plan.deliveryActive()
    val isAdmin: Boolean get() = me?.role == Role.ADMIN
    val located: Int get() = customers.count { it.hasLocation }
    fun canDelete(c: Customer) = isAdmin || c.createdBy == me?.uid
}

/** Shared by the delivery home, the customers list and the map. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class CustomersViewModel @Inject constructor(
    private val workspaces: WorkspaceRepository,
    plans: PlanRepository,
    private val repo: CustomerRepository,
) : BaseViewModel() {
    val query = MutableStateFlow("")

    val ui: StateFlow<CustomersUi> = workspaces.activeWorkspaceId.filterNotNull().flatMapLatest { ws ->
        combine(plans.plan(ws), repo.customers(ws), workspaces.me(ws), workspaces.members(ws), workspaces.memberships) { p, c, me, m, ms ->
            CustomersUi(false, ws, ms.firstOrNull { it.workspaceId == ws }?.workspaceName.orEmpty(), p, me, m, c)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CustomersUi())

    val filtered: StateFlow<List<Customer>> = combine(ui, query) { u, q -> filter(u.customers, q) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun delete(c: Customer) = launchSafely {
        repo.delete(c.workspaceId, c.id)
        message("حُذف «${c.name}»")
    }

    companion object {
        /** Search by name, phone (digits only) or address. */
        fun filter(list: List<Customer>, q: String): List<Customer> {
            val t = q.trim()
            if (t.isEmpty()) return list
            val digits = t.filter { it.isDigit() }
            return list.filter { c ->
                c.name.contains(t, ignoreCase = true) || c.address.contains(t, ignoreCase = true) ||
                    (digits.length >= 3 && c.phone.filter { it.isDigit() }.contains(digits))
            }
        }
    }
}

data class EditorUi(
    val name: String = "",
    val phone: String = "",
    val address: String = "",
    val notes: String = "",
    val lat: Double? = null,
    val lng: Double? = null,
    val saving: Boolean = false,
    val loaded: Boolean = false,
) {
    fun draft() = CustomerDraft(name, phone, address, notes, lat, lng)
}

@HiltViewModel
class CustomerEditorViewModel @Inject constructor(private val repo: CustomerRepository) : BaseViewModel() {
    private val _ui = MutableStateFlow(EditorUi())
    val ui: StateFlow<EditorUi> = _ui
    private val _saved = Channel<String>(Channel.CONFLATED)
    val saved = _saved.receiveAsFlow()
    private var ws = ""
    private var id: String? = null

    fun load(workspaceId: String, customerId: String?, lat: Double? = null, lng: Double? = null) {
        if (_ui.value.loaded) return
        ws = workspaceId; id = customerId
        _ui.update { it.copy(loaded = true, lat = lat, lng = lng) }
        if (customerId != null) launchSafely {
            repo.customer(workspaceId, customerId).filterNotNull().first().let { c ->
                _ui.update { it.copy(name = c.name, phone = c.phone, address = c.address, notes = c.notes, lat = c.lat, lng = c.lng) }
            }
        }
    }

    fun edit(f: (EditorUi) -> EditorUi) = _ui.update(f)
    fun setLocation(lat: Double?, lng: Double?) = _ui.update { it.copy(lat = lat, lng = lng) }

    fun save() {
        val d = _ui.value.draft()
        CustomerDraft.problem(d)?.let { message(it); return }
        _ui.update { it.copy(saving = true) }
        launchSafely(onError = { _ui.update { u -> u.copy(saving = false) }; message(it) }) {
            val saved = id?.also { repo.update(ws, it, d) } ?: repo.create(ws, d)
            _saved.send(saved)
        }
    }
}
