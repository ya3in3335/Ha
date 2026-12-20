package com.jeeb.admin.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jeeb.admin.Config
import com.jeeb.admin.Message
import com.jeeb.admin.Request
import com.jeeb.admin.Shop
import com.jeeb.admin.Thread
import com.jeeb.admin.dzd
import com.jeeb.admin.fmtTime

@Composable
fun InboxScreen(threads: List<Thread>, onOpen: (String) -> Unit) {
    if (threads.isEmpty()) return Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text("لا رسائل بعد. كي يطلب محل التفعيل من التطبيق ولا يكتب للدعم، تظهر هنا.")
    }
    LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
        items(threads, key = { it.uid }) { t ->
            Row(Modifier.fillMaxWidth().clickable { onOpen(t.uid) }.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).background(if (t.unread) Red else Color.Transparent, CircleShape))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Row {
                        Text("@${t.username.ifBlank { t.uid.take(6) }}", Modifier.weight(1f), fontWeight = if (t.unread) FontWeight.Bold else FontWeight.Normal)
                        Text(fmtTime(t.lastAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text((if (t.lastFrom == "owner") "أنت: " else "") + t.lastText, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            HorizontalDivider()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(uid: String, username: String, onBack: () -> Unit) {
    val ctx = LocalCtx.current
    val messages by remember(uid) { ctx.repo.messages(uid) }.collectAsState(initial = null)
    var draft by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var config by remember { mutableStateOf<Config?>(null) }
    var activate by remember { mutableStateOf<Pair<Shop, Request?>?>(null) }
    var gift by remember { mutableStateOf<Shop?>(null) }
    val list = messages.orEmpty()
    val lastRequest = list.lastOrNull { it.request != null }?.request
    val state = rememberLazyListState()
    LaunchedEffect(list.size) { ctx.repo.markThreadRead(uid); if (list.isNotEmpty()) state.animateScrollToItem(list.size - 1) }
    LaunchedEffect(Unit) { runCatching { config = ctx.repo.config() } }

    fun openActivate(r: Request?) = ctx.run {
        val wsId = r?.ws ?: ctx.repo.shops().firstOrNull { it.ownerUid == uid }?.id ?: error("هذا المستخدم ما عندوش محل")
        activate = (ctx.repo.shop(wsId) ?: error("المحل غير موجود")) to r
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("@${username.ifBlank { uid.take(6) }}") },
                navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "رجوع", tint = Color.White) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Navy, titleContentColor = Color.White),
            )
        },
        snackbarHost = { SnackbarHost(ctx.snackbar) },
    ) { p ->
        Column(Modifier.padding(p).fillMaxSize().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ openActivate(lastRequest) }, Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Green)) {
                    Text(lastRequest?.let { "✅ فعّل «${it.tier.ar}» ${it.period.ar}" } ?: "✅ تفعيل مدفوع", maxLines = 1)
                }
                OutlinedButton({
                    ctx.run { gift = ctx.repo.shops().firstOrNull { it.ownerUid == uid } ?: error("هذا المستخدم ما عندوش محل") }
                }) { Text("🎁 هدية") }
            }
            if (messages == null) Box(Modifier.weight(1f)) { Loading() }
            else LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = state, contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(list, key = { it.id }) { m -> Bubble(m, onActivate = { openActivate(it) }) }
            }
            Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(draft, { draft = it.take(1000) }, Modifier.weight(1f), placeholder = { Text("اكتب ردك…") }, maxLines = 4, shape = RoundedCornerShape(24.dp))
                Spacer(Modifier.width(8.dp))
                FilledIconButton(
                    onClick = { sending = true; val t = draft; ctx.run(onFinally = { sending = false }) { ctx.repo.reply(uid, t); draft = "" } },
                    enabled = draft.isNotBlank() && !sending, modifier = Modifier.size(52.dp),
                ) { Icon(Icons.AutoMirrored.Outlined.Send, "إرسال") }
            }
        }
    }
    activate?.let { (shop, r) ->
        ActivateDialog(shop, config, r?.tier?.takeIf { it in shop.tiers } ?: shop.tiers.first(), r?.period ?: com.jeeb.admin.Period.YEAR, r?.amount,
            onDismiss = { activate = null },
            onConfirm = { tier, period, amount ->
                activate = null
                ctx.run("تفعّل ✅ وتبعث الرد للمحل") {
                    val until = ctx.repo.activate(shop.id, tier, period, amount)
                    ctx.repo.reply(uid, activationReply(tier, period, until, amount))
                }
            })
    }
    gift?.let { shop ->
        GiftDialog("المحل: ${shop.name}", onDismiss = { gift = null }, tiers = shop.tiers) { tier, until, note ->
            gift = null
            ctx.run("🎁 تمّت الهدية") {
                ctx.repo.gift(shop.id, tier, until, note)
                ctx.repo.reply(uid, "🎁 هدية من إدارة جيب: خطة «${tier.ar}» ${if (until >= com.jeeb.admin.LIFETIME) "مدى الحياة" else "حتى ${com.jeeb.admin.fmtDate(until)}"}. بالتوفيق!")
            }
        }
    }
}

@Composable
private fun Bubble(m: Message, onActivate: (Request) -> Unit) {
    val mine = m.fromOwner
    val bg = if (mine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface
    val fg = if (mine) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    Box(Modifier.fillMaxWidth(), contentAlignment = if (mine) Alignment.CenterStart else Alignment.CenterEnd) {
        Column(Modifier.widthIn(max = 310.dp).background(bg, RoundedCornerShape(18.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            m.request?.let { r ->
                Text("طلب تفعيل «${r.tier.ar}» ${r.period.ar} — ${dzd(r.amount)}", fontWeight = FontWeight.Bold, color = fg)
            }
            Text(m.text, color = fg)
            m.request?.let { r -> OutlinedButton({ onActivate(r) }) { Text("فعّل هذا الطلب") } }
            Text(fmtTime(m.at), style = MaterialTheme.typography.labelSmall, color = fg.copy(alpha = .7f))
        }
    }
}
