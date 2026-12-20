package com.jeeb.admin.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jeeb.admin.Config
import com.jeeb.admin.DAY
import com.jeeb.admin.LIFETIME
import com.jeeb.admin.Period
import com.jeeb.admin.Pricing
import com.jeeb.admin.Shop
import com.jeeb.admin.Tier
import com.jeeb.admin.dzd
import com.jeeb.admin.fmtDate

@Composable
private fun <T> Chips(options: List<T>, selected: T, label: (T) -> String, onPick: (T) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o -> FilterChip(selected = o == selected, onClick = { onPick(o) }, label = { Text(label(o)) }) }
    }
}

/** Paid activation: the shop paid after messaging support. Amount defaults to the shop's price. */
@Composable
fun ActivateDialog(
    shop: Shop, config: Config?, initialTier: Tier = shop.tiers.first(), initialPeriod: Period = Period.YEAR, initialAmount: Int? = null,
    onDismiss: () -> Unit, onConfirm: (Tier, Period, Int) -> Unit,
) {
    var tier by remember { mutableStateOf(initialTier) }
    var period by remember { mutableStateOf(initialPeriod) }
    var amount by remember { mutableStateOf(initialAmount?.toString() ?: "") }
    var touched by remember { mutableStateOf(initialAmount != null) }
    LaunchedEffect(tier, period, config) {
        if (!touched && config != null) amount = Pricing.price(config, shop, tier, period).toString()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("✅ تفعيل مدفوع — ${shop.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("الخطة", style = MaterialTheme.typography.labelLarge)
                Chips(shop.tiers, tier, { it.ar }) { tier = it; touched = false }
                Text("المدة", style = MaterialTheme.typography.labelLarge)
                Chips(Period.entries, period, { it.ar }) { period = it; touched = false }
                NumField("المبلغ المدفوع (دج)", amount, { amount = it; touched = true }, Modifier.fillMaxWidth())
                Text("يُضاف للمدة الحالية إن كانت نفس الخطة، مع مكافأة الإحالة وعمولة الشريك وسعر الإطلاق تلقائياً. الحالة الآن: ${shop.status()}",
                    style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { Button({ onConfirm(tier, period, amount.toIntOrNull() ?: 0) }, enabled = amount.isNotBlank()) { Text("تفعيل") } },
        dismissButton = { TextButton(onDismiss) { Text("إلغاء") } },
    )
}

private enum class GiftLen(val label: String, val days: Int?) { M1("شهر", 30), M3("3 أشهر", 90), Y1("عام", 365), CUSTOM("عدد أيام", null), LIFE("مدى الحياة", null) }

/** Free use (gift): any plan, any length, up to lifetime. */
@Composable
fun GiftDialog(target: String, onDismiss: () -> Unit, tiers: List<Tier> = listOf(Tier.TRADER, Tier.BUSINESS), onConfirm: (Tier, Long, String) -> Unit) {
    var tier by remember { mutableStateOf(tiers.last()) }
    var len by remember { mutableStateOf(GiftLen.LIFE) }
    var days by remember { mutableStateOf("60") }
    var note by remember { mutableStateOf("") }
    val until = when (len) {
        GiftLen.LIFE -> LIFETIME
        GiftLen.CUSTOM -> System.currentTimeMillis() + (days.toLongOrNull() ?: 0) * DAY
        else -> System.currentTimeMillis() + len.days!! * DAY
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("🎁 هدية: استعمال مجاني") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(target, style = MaterialTheme.typography.bodyMedium)
                Text("الخطة", style = MaterialTheme.typography.labelLarge)
                Chips(tiers, tier, { it.ar }) { tier = it }
                Text("المدة", style = MaterialTheme.typography.labelLarge)
                Chips(GiftLen.entries.take(3), len, { it.label }) { len = it }
                Chips(GiftLen.entries.drop(3), len, { it.label }) { len = it }
                if (len == GiftLen.CUSTOM) NumField("عدد الأيام", days, { days = it }, Modifier.fillMaxWidth())
                OutlinedTextField(note, { note = it.take(80) }, Modifier.fillMaxWidth(), label = { Text("ملاحظة تظهر للمحل (اختياري)") }, singleLine = true)
                Text(if (len == GiftLen.LIFE) "مدى الحياة" else "حتى ${fmtDate(until)}", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { Button({ onConfirm(tier, until, note) }, enabled = until > System.currentTimeMillis()) { Text("منح الهدية") } },
        dismissButton = { TextButton(onDismiss) { Text("إلغاء") } },
    )
}

@Composable
fun ConfirmDialog(title: String, text: String, ok: String, onDismiss: () -> Unit, onOk: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss, title = { Text(title) }, text = { Text(text) },
    confirmButton = { Button(onOk) { Text(ok) } }, dismissButton = { TextButton(onDismiss) { Text("إلغاء") } },
)

fun activationReply(tier: Tier, period: Period, until: Long, amount: Int): String =
    "تفعّلت خطة «${tier.ar}» ${period.ar} (${dzd(amount)}) ✅ صالحة حتى ${fmtDate(until)}. شكراً لثقتك!"
