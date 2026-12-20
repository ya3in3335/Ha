package com.jeeb.admin.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.jeeb.admin.Config
import com.jeeb.admin.DAY
import com.jeeb.admin.Period
import com.jeeb.admin.Tier
import com.jeeb.admin.fmtDate

@Composable
fun OffersScreen() {
    val ctx = LocalCtx.current
    var c by remember { mutableStateOf<Config?>(null) }
    LaunchedEffect(Unit) { ctx.run { c = ctx.repo.config() } }
    val cfg = c ?: return Loading()
    var tm by remember { mutableStateOf(cfg.prices[Tier.TRADER]!![Period.MONTH]!!.toString()) }
    var ty by remember { mutableStateOf(cfg.prices[Tier.TRADER]!![Period.YEAR]!!.toString()) }
    var bm by remember { mutableStateOf(cfg.prices[Tier.BUSINESS]!![Period.MONTH]!!.toString()) }
    var by by remember { mutableStateOf(cfg.prices[Tier.BUSINESS]!![Period.YEAR]!!.toString()) }
    var dm by remember { mutableStateOf((cfg.prices[Tier.DELIVERY]?.get(Period.MONTH) ?: 1490).toString()) }
    var dy by remember { mutableStateOf((cfg.prices[Tier.DELIVERY]?.get(Period.YEAR) ?: 14900).toString()) }
    var lp by remember { mutableStateOf(cfg.launchPrice.toString()) }
    var lt by remember { mutableStateOf(cfg.launchTotal.toString()) }
    val now = System.currentTimeMillis()
    var sp by remember { mutableStateOf(cfg.activeSale(now).toString()) }
    var sd by remember { mutableStateOf(cfg.saleUntil?.takeIf { it > now }?.let { (((it - now) + DAY - 1) / DAY).toString() } ?: "7") }
    var sl by remember { mutableStateOf(cfg.saleLabel) }
    var promo by remember { mutableStateOf(cfg.promo) }
    var pd by remember { mutableStateOf(cfg.partnerPct.toString()) }
    var wa by remember { mutableStateOf(cfg.whatsapp) }
    var enabled by remember { mutableStateOf(cfg.enabled) }
    var saving by remember { mutableStateOf(false) }
    fun n(s: String) = s.toIntOrNull() ?: 0

    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Section("💬 واتساب الدعم") {
            OutlinedTextField(wa, { wa = it.take(20) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("رقمك (مثلاً 0555123456)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
            Text("يظهر للمحلات زر «راسلنا في واتساب» برسالة جاهزة فيها الخطة والسعر ورقم المحل. فارغ = داخل التطبيق فقط.",
                style = MaterialTheme.typography.bodySmall)
        }
        Section("الأسعار (دج)") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { NumField("تاجر / شهر", tm, { tm = it }, Modifier.weight(1f)); NumField("تاجر / عام", ty, { ty = it }, Modifier.weight(1f)) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { NumField("أعمال / شهر", bm, { bm = it }, Modifier.weight(1f)); NumField("أعمال / عام", by, { by = it }, Modifier.weight(1f)) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { NumField("شركة توصيل / شهر", dm, { dm = it }, Modifier.weight(1f)); NumField("شركة توصيل / عام", dy, { dy = it }, Modifier.weight(1f)) }
        }
        Section("سعر الإطلاق («تاجر» سنوي)") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { NumField("السعر", lp, { lp = it }, Modifier.weight(1f)); NumField("لأول كم محل", lt, { lt = it }, Modifier.weight(1f)) }
            Text("استُعمل: ${cfg.launchUsed} مكان", style = MaterialTheme.typography.bodySmall)
        }
        Section("🏷️ عرض لمدة محددة") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { NumField("التخفيض %", sp, { sp = it }, Modifier.weight(1f)); NumField("لمدة (أيام)", sd, { sd = it }, Modifier.weight(1f)) }
            OutlinedTextField(sl, { sl = it.take(40) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("اسم العرض (مثلاً: عرض رمضان)") })
            OutlinedTextField(promo, { promo = it.take(200) }, Modifier.fillMaxWidth().height(96.dp), label = { Text("رسالة في صفحة الخطط (اختياري)") })
            Text(if (n(sp) > 0) "ينتهي في ${fmtDate(now + n(sd) * DAY)}" else "0% = بلا عرض", style = MaterialTheme.typography.bodySmall)
        }
        Section("الشركاء") { NumField("تخفيض المحل اللي يدخل رمز شريك %", pd, { pd = it }, Modifier.fillMaxWidth()) }
        Section {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("الاشتراكات مفتوحة (يظهر زر الاشتراك)", Modifier.weight(1f)); Switch(enabled, { enabled = it })
            }
        }
        Button(
            onClick = {
                saving = true
                val sale = n(sp).coerceIn(0, 90)
                val next = cfg.copy(
                    prices = mapOf(Tier.TRADER to mapOf(Period.MONTH to n(tm), Period.YEAR to n(ty)), Tier.BUSINESS to mapOf(Period.MONTH to n(bm), Period.YEAR to n(by)),
                        Tier.DELIVERY to mapOf(Period.MONTH to n(dm), Period.YEAR to n(dy))),
                    launchPrice = n(lp), launchTotal = n(lt), salePct = sale,
                    saleUntil = if (sale > 0) now + n(sd).coerceAtLeast(1) * DAY else null,
                    saleLabel = sl, promo = promo, partnerPct = n(pd).coerceIn(0, 50), whatsapp = wa, enabled = enabled,
                )
                ctx.run("✅ تم الحفظ — يظهر في التطبيق فوراً", onFinally = { saving = false }) { ctx.repo.saveConfig(next); c = ctx.repo.config() }
            },
            enabled = !saving, modifier = Modifier.fillMaxWidth().height(54.dp),
        ) { Text("حفظ") }
    }
}
