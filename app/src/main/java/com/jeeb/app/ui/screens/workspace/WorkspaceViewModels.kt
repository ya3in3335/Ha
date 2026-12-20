package com.jeeb.app.ui.screens.workspace

import com.jeeb.app.data.repository.InvitationRepositoryImpl
import androidx.lifecycle.viewModelScope
import com.jeeb.app.domain.model.InvitePreview
import com.jeeb.app.domain.model.Membership
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import com.jeeb.app.domain.repository.InvitationRepository
import com.jeeb.app.domain.repository.WorkspaceRepository
import com.jeeb.app.ui.components.BaseViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject

@HiltViewModel
class WorkspacePickerViewModel @Inject constructor(private val repo: WorkspaceRepository) : BaseViewModel() {
    val memberships: StateFlow<List<Membership>> =
        repo.memberships.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun open(workspaceId: String) = launchSafely { repo.setActiveWorkspace(workspaceId) }
}

@HiltViewModel
class CreateWorkspaceViewModel @Inject constructor(private val repo: WorkspaceRepository) : BaseViewModel() {
    val name = MutableStateFlow("")
    val kind = MutableStateFlow(com.jeeb.app.domain.model.WorkspaceKind.SHOP)
    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading
    private val _created = Channel<String>(Channel.CONFLATED)
    val created = _created.receiveAsFlow()

    fun create() {
        val n = name.value.trim()
        if (n.length < 2) { message("اسم مساحة العمل قصير جداً"); return }
        _loading.value = true
        launchSafely(onError = { _loading.value = false; message(it) }) {
            val id = repo.createWorkspace(n, kind.value)
            _created.send(id)
        }
    }
}

data class JoinUi(
    val input: String = "",
    val token: String? = null,
    val loading: Boolean = false,
    val preview: InvitePreview? = null,
    val error: String? = null,
    val accepting: Boolean = false,
)

@HiltViewModel
class JoinWorkspaceViewModel @Inject constructor(
    private val invitations: InvitationRepository,
    private val workspaces: WorkspaceRepository,
) : BaseViewModel() {
    private val _ui = MutableStateFlow(JoinUi())
    val ui: StateFlow<JoinUi> = _ui
    private val _joined = Channel<String>(Channel.CONFLATED)
    val joined = _joined.receiveAsFlow()
    private var initialised = false

    fun init(token: String?) {
        if (initialised) return
        initialised = true
        if (token != null) { _ui.update { it.copy(input = token) }; check() }
    }

    fun onInput(v: String) = _ui.update { it.copy(input = v, error = null, preview = null, token = null) }

    fun check() {
        val token = InvitationRepositoryImpl.extractToken(_ui.value.input)
        if (token == null) { _ui.update { it.copy(error = "الرابط أو الرمز غير صالح") }; return }
        _ui.update { it.copy(loading = true, error = null, token = token) }
        launchSafely(onError = { e -> _ui.update { it.copy(loading = false, error = e) } }) {
            val p = invitations.preview(token)
            _ui.update { it.copy(loading = false, preview = p) }
        }
    }

    fun accept() {
        val token = _ui.value.token ?: return
        _ui.update { it.copy(accepting = true) }
        launchSafely(onError = { e -> _ui.update { it.copy(accepting = false, error = e) } }) {
            val ws = invitations.accept(token)
            message("تم الانضمام بنجاح 🎉")
            _joined.send(ws)
        }
    }

    fun openExisting() {
        val ws = _ui.value.preview?.workspaceId ?: return
        launchSafely {
            workspaces.setActiveWorkspace(ws)
            _joined.send(ws)
        }
    }
}
