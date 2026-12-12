package com.jeeb.app.ui.screens.support

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Chat
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.jeeb.app.domain.model.Currency
import com.jeeb.app.domain.model.Support
import com.jeeb.app.domain.model.SupportMessage
import com.jeeb.app.domain.repository.PlanRepository
import com.jeeb.app.domain.repository.SupportRepository
import com.jeeb.app.ui.components.BaseViewModel
import com.jeeb.app.ui.components.JeebTopBar
import com.jeeb.app.ui.theme.Jeeb
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

data class SupportLocal(val draft: String = "", val sending: Boolean = false)

@HiltViewModel
class SupportViewModel @Inject constructor(
    private val support: SupportRepository,
    plans: PlanRepository,
) : BaseViewModel() {
    val chat: StateFlow<List<SupportMessage>?> = support.messages.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val whatsapp: StateFlow<String?> = plans.config.map { it.whatsapp }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    private val _local = MutableStateFlow(SupportLocal())
    val local: StateFlow<SupportLocal> = _local

    fun setDraft(t: String) = _local.update { it.copy(draft = t.take(Support.MAX_TEXT)) }

    fun send() {
        val text = _local.value.draft
        if (text.isBlank() || _local.value.sending) return
        _local.update { it.copy(sending = true) }
        launchSafely(onError = { _local.update { s -> s.copy(sending = false) }; message(it) }) {
            support.send(text)
            _local.value = SupportLocal()
        }
    }

    fun markRead() = launchSafely { support.markRead() }
}

@Composable
fun SupportScreen(onBack: () -> Unit, vm: SupportViewModel = hiltViewModel()) {
    val messages by vm.chat.collectAsStateWithLifecycle()
    val local by vm.local.collectAsStateWithLifecycle()
    val whatsapp by vm.whatsapp.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
    LaunchedEffect(messages?.size) { vm.markRead() }
    Scaffold(
        topBar = {
            JeebTopBar("الدعم", onBack, actions = {
                whatsapp?.let { phone ->
                    TextButton({
                        try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Support.whatsappUrl(phone, "السلام عليكم، ")))) }
                        catch (_: ActivityNotFoundException) { }
                    }) { Icon(Icons.Outlined.Chat, null, Modifier.size(18.dp), tint = Color(0xFF1FA855)); Spacer(Modifier.width(6.dp)); Text("واتساب", color = Color(0xFF1FA855)) }
                }
            })
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { p ->
        SupportContent(messages, local, Modifier.padding(p), vm::setDraft, vm::send)
    }
}

@Composable
fun SupportContent(
    messages: List<SupportMessage>?,
    local: SupportLocal,
    modifier: Modifier = Modifier,
    onDraft: (String) -> Unit = {},
    onSend: () -> Unit = {},
) {
    val list = messages.orEmpty()
    val state = rememberLazyListState()
    LaunchedEffect(list.size) { if (list.isNotEmpty()) state.animateScrollToItem(list.size - 1) }
    Column(modifier.fillMaxSize().imePadding()) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = state, contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (messages != null && list.isEmpty()) item {
                Text("اكتبلنا أي سؤال أو مشكل، ولا اطلب تفعيل خطة. نردّو عليك هنا، وتوصلك إشعار.",
                    Modifier.fillMaxWidth().padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
            items(list, key = { it.id }) { Bubble(it) }
        }
        Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(local.draft, onDraft, Modifier.weight(1f), placeholder = { Text("اكتب رسالتك…") }, maxLines = 4,
                shape = RoundedCornerShape(24.dp))
            Spacer(Modifier.width(8.dp))
            FilledIconButton(onSend, enabled = local.draft.isNotBlank() && !local.sending, modifier = Modifier.size(52.dp)) {
                Icon(Icons.AutoMirrored.Outlined.Send, "إرسال")
            }
        }
    }
}

@Composable
private fun Bubble(m: SupportMessage) {
    val mine = !m.fromSupport
    val bg = if (mine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
    val fg = if (mine) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    // In RTL, Start is the right side: the user's own messages sit on the right.
    Box(Modifier.fillMaxWidth(), contentAlignment = if (mine) Alignment.CenterStart else Alignment.CenterEnd) {
        Column(
            Modifier.widthIn(max = 300.dp).background(bg, RoundedCornerShape(18.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (m.fromSupport) Text("دعم جيب", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = Jeeb.extras.violet)
            m.request?.let { r ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.WorkspacePremium, null, Modifier.size(16.dp), tint = fg)
                    Spacer(Modifier.width(4.dp))
                    Text("طلب تفعيل «${r.tier.labelAr}» ${r.period.labelAr} — ${Currency.DZD.format(r.amount)}",
                        style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = fg)
                }
            }
            Text(m.text, color = fg, style = MaterialTheme.typography.bodyMedium)
            Text(SimpleDateFormat("d/M HH:mm", Locale.ROOT).format(Date(m.at)), style = MaterialTheme.typography.labelSmall, color = fg.copy(alpha = .7f))
        }
    }
}
