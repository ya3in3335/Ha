package com.jeeb.admin.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.jeeb.admin.Config
import com.jeeb.admin.Shop
import com.jeeb.admin.Tier
import com.jeeb.admin.UserInfo
import com.jeeb.admin.fmtDate

private enum class Filter(val label: String) { ALL("الكل"), PAID("مدفوع"), TRIAL("تجربة"), GIFT("هدية"), FREE("مجاني") }

@Composable
fun ShopsScreen() {
    val ctx = LocalCtx.current
    var shops by remember { mutableStateOf<List<Shop>?>(null) }
    var owners by remember { mutableStateOf<Map<String, UserInfo>>(emptyMap()) }
    var config by remember { mutableStateOf<Config?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var q by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(Filter.ALL) }
    var byEmail by remember { mutableStateOf<Set<String>?>(null) }
    var selected by remember { mutableStateOf<Shop?>(null) }
    LaunchedEffect(reload) {
        ctx.run {
            shops = ctx.repo.shops()
            config = runCatching { ctx.repo.config() }.getOrNull()
        }
    }
    val all = shops ?: return Loading()
    val now = System.currentTimeMillis()
    val list = all.filter { s ->
        val e = s.effective(now)
        val textOk = q.isBlank() || byEmail?.contains(s.ownerUid) == true || s.name.contains(q.trim(), ignoreCase = true) || s.id == q.trim()
        textOk && when (filter) {
            Filter.ALL -> true
            Filter.FREE -> e == Tier.FREE
            Filter.GIFT -> e != Tier.FREE && s.gift
            Filter.TRIAL -> e != Tier.FREE && s.trial && !s.gift
            Filter.PAID -> e != Tier.FREE && s.paidOnce && !s.gift && !s.trial
        }
    }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(q, { q = it; byEmail = null }, Modifier.weight(1f), singleLine = true,
                        placeholder = { Text("اسم المحل، رقمه، الإيميل أو @المستخدم") })
                    Button({
                        ctx.run {
                            val users = ctx.repo.findUsers(q)
                            byEmail = users.map { it.uid }.toSet()
                            owners = owners + users.associateBy { it.uid }
                            if (users.isEmpty()) ctx.snackbar.showSnackbar("ما لقيت حتى مستخدم بهذا الإيميل/الاسم (يبحث بالاسم كيف ما راه)")
                        }
                    }, enabled = q.isNotBlank(), modifier = Modifier.padding(top = 6.dp)) { Text("بحث") }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Filter.entries.forEach { f -> FilterChip(filter == f, { filter = f }, label = { Text(f.label) }) }
                }
                Text("${list.size} محل", style = MaterialTheme.typography.bodySmall)
            }
        }
        items(list, key = { it.id }) { s ->
            Section {
                Row {
                    Text(s.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Pill(s.effective(now).ar, if (s.effective(now) == Tier.FREE) MaterialTheme.colorScheme.onSurfaceVariant else Blue)
                }
                Text(s.status(now), style = MaterialTheme.typography.bodyMedium)
                owners[s.ownerUid]?.let { Text("المالك: @${it.username} · ${it.email}", style = MaterialTheme.typography.bodySmall) }
                Text("أنشئ ${s.createdAt?.let(::fmtDate) ?: "—"}" + (s.partnerCode?.let { " · شريك $it" } ?: "") + (s.referredBy?.let { " · إحالة $it" } ?: ""),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button({ selected = s }, Modifier.fillMaxWidth()) { Text("إدارة") }
            }
        }
    }
    selected?.let { s -> ShopActions(s, config, onDone = { selected = null; reload++ }, onDismiss = { selected = null }) }
}

@Composable
private fun ShopActions(shop: Shop, config: Config?, onDone: () -> Unit, onDismiss: () -> Unit) {
    val ctx = LocalCtx.current
    var mode by remember { mutableStateOf("menu") }
    var members by remember { mutableStateOf<List<String>?>(null) }
    var owner by remember { mutableStateOf<UserInfo?>(null) }
    LaunchedEffect(shop.id) {
        runCatching { members = ctx.repo.members(shop.id) }
        owner = shop.ownerUid?.let { ctx.repo.user(it) }
    }
    when (mode) {
        "activate" -> ActivateDialog(shop, config, onDismiss = onDismiss) { tier, period, amount ->
            ctx.run(onFinally = onDone) {
                val until = ctx.repo.activate(shop.id, tier, period, amount)
                ctx.snackbar.showSnackbar("تفعّل «${tier.ar}» حتى ${fmtDate(until)}")
            }
        }
        "gift" -> GiftDialog("${if (shop.isDelivery) "الشركة" else "المحل"}: ${shop.name}", onDismiss, shop.tiers) { tier, until, note ->
            ctx.run("🎁 تمّت الهدية", onFinally = onDone) { ctx.repo.gift(shop.id, tier, until, note) }
        }
        "reset" -> ConfirmDialog("إرجاع للمجاني؟", "«${shop.name}» يرجع للخطة المجانية فوراً.", "إرجاع", onDismiss) {
            ctx.run("رجع للمجاني", onFinally = onDone) { ctx.repo.resetToFree(shop.id) }
        }
        else -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(shop.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(shop.status())
                    owner?.let { Text("المالك: @${it.username}\n${it.email}", style = MaterialTheme.typography.bodySmall) }
                    Text("رقم المحل: ${shop.id}", style = MaterialTheme.typography.bodySmall)
                    Text("الأعضاء:", fontWeight = FontWeight.Bold)
                    Text(members?.joinToString("\n") ?: "…", style = MaterialTheme.typography.bodySmall)
                    Button({ mode = "activate" }, Modifier.fillMaxWidth()) { Text("✅ تفعيل مدفوع") }
                    OutlinedButton({ mode = "gift" }, Modifier.fillMaxWidth()) { Text("🎁 هدية / تمديد مجاني") }
                    if (shop.effective() != Tier.FREE) OutlinedButton({ mode = "reset" }, Modifier.fillMaxWidth()) { Text("إرجاع للمجاني", color = Red) }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onDismiss) { Text("إغلاق") } },
        )
    }
}
