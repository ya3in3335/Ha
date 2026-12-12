package com.jeeb.app.ui.components

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jeeb.app.data.remote.RemoteError
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/** Base VM with a one-shot message channel (snackbars) and safe launching. */
abstract class BaseViewModel : ViewModel() {
    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    protected fun message(text: String) { if (text.isNotBlank()) _messages.trySend(text) }

    protected fun launchSafely(onError: (String) -> Unit = ::message, block: suspend () -> Unit) {
        viewModelScope.launch {
            try { block() } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            // The upgrade dialog (shown by the root) already explains a plan limit.
            catch (e: com.jeeb.app.domain.model.LimitReachedException) { onError("") }
            catch (e: Exception) { onError(e.userMessage()) }
        }
    }
}

fun Throwable.userMessage(): String = when (this) {
    is RemoteError -> message ?: "حدث خطأ"
    else -> message?.takeIf { it.isNotBlank() && it.any { c -> c in '؀'..'ۿ' } } ?: "حدث خطأ غير متوقع، حاول مجدداً"
}
