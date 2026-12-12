package com.jeeb.admin.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.foundation.layout.padding
import com.jeeb.admin.Stats
import com.jeeb.admin.Tier
import com.jeeb.admin.dzd

@Composable
fun DashboardScreen(onSupport: () -> Unit) {
    val ctx = LocalCtx.current
    var stats by remember { mutableStateOf<Stats?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    LaunchedEffect(reload) { ctx.run { stats = ctx.repo.stats() } }
    val s = stats ?: return Loading()
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (s.unreadSupport > 0) item {
            Section {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("💬 ${s.unreadSupport} رسالة دعم تنتظر الرد", fontWeight = FontWeight.Bold)
                    Button(onSupport) { Text("افتح") }
                }
            }
        }
        item { StatRow("مستخدم" to (s.users?.toString() ?: "—"), "محل" to s.shops.toString()) }
        item { StatRow("مشترك يدفع" to s.paying.toString(), "في التجربة" to s.trials.toString()) }
        item { StatRow("🎁 هدايا" to s.gifts.toString(), "أماكن الإطلاق الباقية" to s.launchLeft.toString()) }
        item { StatRow("مداخيل هذا الشهر" to dzd(s.monthIncome), "كل المداخيل" to dzd(s.totalIncome)) }
        item {
            Section("توزيع الخطط") {
                Text(Tier.entries.joinToString("   ·   ") { "${it.ar}: ${s.byTier[it] ?: 0}" })
            }
        }
        item { TextButton({ stats = null; reload++ }, Modifier.fillMaxWidth()) { Text("تحديث") } }
    }
}

@Composable
private fun StatRow(a: Pair<String, String>, b: Pair<String, String>) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf(a, b).forEach { (label, value) ->
            Card(Modifier.weight(1f), shape = MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(16.dp)) {
                    Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
