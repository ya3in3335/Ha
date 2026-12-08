package com.jeeb.app.ui.screens.auth

import androidx.lifecycle.viewModelScope
import com.jeeb.app.domain.repository.AuthRepository
import com.jeeb.app.domain.usecase.UsernameValidator
import com.jeeb.app.ui.components.BaseViewModel
import com.jeeb.app.ui.components.userMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class LoginViewModel @Inject constructor(private val auth: AuthRepository) : BaseViewModel() {
    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading

    fun onIdToken(idToken: String) {
        _loading.value = true
        launchSafely(onError = { _loading.value = false; message("تعذر تسجيل الدخول: $it") }) {
            auth.signInWithGoogleIdToken(idToken)
            // Gate switches automatically once the auth state updates.
        }
    }

    fun onError(msg: String) { _loading.value = false; message(msg) }
    fun onStart() { _loading.value = true }
    fun onCancelled() { _loading.value = false }
}

data class UsernameUi(
    val input: String = "",
    val localError: String? = null,
    val checking: Boolean = false,
    val available: Boolean? = null,
    val serverMessage: String? = null,
    val submitting: Boolean = false,
)

@OptIn(FlowPreview::class)
@HiltViewModel
class UsernameViewModel @Inject constructor(private val auth: AuthRepository) : BaseViewModel() {
    private val _ui = MutableStateFlow(UsernameUi())
    val ui: StateFlow<UsernameUi> = _ui
    private val query = MutableStateFlow("")

    init {
        viewModelScope.launch {
            query.debounce(450).distinctUntilChanged().collect { name ->
                if (name.isBlank() || UsernameValidator.validate(name) != null) return@collect
                _ui.update { it.copy(checking = true) }
                val result = runCatching { auth.checkUsername(name) }
                if (_ui.value.input.trim() != name) return@collect
                _ui.update {
                    result.fold(
                        { (ok, msg) -> it.copy(checking = false, available = ok, serverMessage = msg) },
                        { e -> it.copy(checking = false, available = null, serverMessage = null) },
                    )
                }
            }
        }
    }

    fun onInput(value: String) {
        val v = value.filter { !it.isWhitespace() }.take(UsernameValidator.MAX + 5)
        val err = if (v.isEmpty()) null else UsernameValidator.validate(v)?.messageAr
        _ui.update { it.copy(input = v, localError = err, available = null, serverMessage = null) }
        query.value = v.trim()
    }

    fun submit() {
        val name = _ui.value.input.trim()
        UsernameValidator.validate(name)?.let { e -> _ui.update { it.copy(localError = e.messageAr) }; return }
        _ui.update { it.copy(submitting = true) }
        viewModelScope.launch {
            try {
                auth.claimUsername(name) // atomic server-side reservation
            } catch (e: Exception) {
                _ui.update { it.copy(submitting = false, available = false, serverMessage = e.userMessage()) }
            }
        }
    }

    fun signOut() = launchSafely { auth.signOut() }
}
