package com.jeeb.admin.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import com.google.firebase.auth.FirebaseAuth
import com.jeeb.admin.BuildConfig
import com.jeeb.admin.Partner
import com.jeeb.admin.dzd

@Composable
fun MoreScreen(onSignOut: () -> Unit) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PartnersSection()
        AnnounceSection()
        Section("الإشعارات") {
            val ctx = LocalCtx.current
            Text("اضغط ثم اخرج من التطبيق: يصلك إشعار من الخادم خلال 6 ثوانٍ.", style = MaterialTheme.typography.bodySmall)
            OutlinedButton({
                ctx.run {
                    ctx.snackbar.showSnackbar("اخرج من التطبيق الآن…")
                }
                ctx.run {
                    val r = ctx.repo.testPush(6)
                    ctx.snackbar.showSnackbar(r)
                }
            }, Modifier.fillMaxWidth()) { Text("جرّب إشعاراً") }
        }
        Section("الحساب") {
            Text(FirebaseAuth.getInstance().currentUser?.email.orEmpty())
            Text("نسخة ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onSignOut, Modifier.fillMaxWidth()) { Text("خروج") }
        }
    }
}

@Composable
private fun PartnersSection() {
    val ctx = LocalCtx.current
    var list by remember { mutableStateOf<List<Partner>?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var adding by remember { mutableStateOf(false) }
    LaunchedEffect(reload) { ctx.run { list = ctx.repo.partners() } }
    Section("🤝 الشركاء (تجار الجملة)") {
        Text("المحل اللي يدخل رمز الشريك ياخذ تخفيض، والشريك ياخذ عمولة على كل تفعيل.", style = MaterialTheme.typography.bodySmall)
        when (val l = list) {
            null -> Text("…")
            else -> if (l.isEmpty()) Text("لا شركاء بعد") else l.forEach { p ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row {
                        Text("${p.code} — ${p.name}", Modifier.weight(1f), fontWeight = FontWeight.Bold)
                        Text(if (p.active) "نشط" else "موقوف", color = if (p.active) Green else Red)
                    }
                    Text("عمولة ${(p.rate * 100).toInt()}% · ${p.phone} · مستحق: ${dzd(p.unpaid)} · المجموع: ${dzd(p.total)}", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (p.unpaid > 0) Button({ ctx.run("تعلّمت مدفوعة", onFinally = { reload++ }) { ctx.repo.markPaid(p.code, p.unpaidIds) } }) { Text("دفعت له ${dzd(p.unpaid)}") }
                        TextButton({ ctx.run(onFinally = { reload++ }) { ctx.repo.savePartner(p.code, p.name, p.phone, (p.rate * 100).toInt(), !p.active) } }) {
                            Text(if (p.active) "إيقاف" else "تنشيط")
                        }
                    }
                }
            }
        }
        OutlinedButton({ adding = true }, Modifier.fillMaxWidth()) { Text("+ شريك جديد") }
    }
    if (adding) {
        var code by remember { mutableStateOf("") }
        var name by remember { mutableStateOf("") }
        var phone by remember { mutableStateOf("") }
        var rate by remember { mutableStateOf("20") }
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text("شريك جديد") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(code, { code = it.uppercase().filter { c -> c.isLetterOrDigit() }.take(12) }, singleLine = true, label = { Text("الرمز (مثلاً GROS16)") })
                    OutlinedTextField(name, { name = it.take(60) }, singleLine = true, label = { Text("الاسم") })
                    OutlinedTextField(phone, { phone = it.take(20) }, singleLine = true, label = { Text("الهاتف") })
                    NumField("العمولة %", rate, { rate = it })
                }
            },
            confirmButton = {
                Button({ ctx.run("✅ أُضيف الشريك", onFinally = { adding = false; reload++ }) { ctx.repo.savePartner(code, name, phone, rate.toIntOrNull() ?: 0, true) } },
                    enabled = code.length >= 4 && name.isNotBlank()) { Text("إضافة") }
            },
            dismissButton = { TextButton({ adding = false }) { Text("إلغاء") } },
        )
    }
}

@Composable
private fun AnnounceSection() {
    val ctx = LocalCtx.current
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var progress by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    Section("📣 إشعار لكل المستخدمين") {
        OutlinedTextField(title, { title = it.take(160) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("العنوان") })
        OutlinedTextField(body, { body = it.take(600) }, Modifier.fillMaxWidth().height(110.dp), label = { Text("النص") })
        Button({ confirm = true }, Modifier.fillMaxWidth(), enabled = title.isNotBlank()) { Text("إرسال للجميع") }
        if (progress.isNotBlank()) Text(progress, style = MaterialTheme.typography.bodySmall)
    }
    if (confirm) ConfirmDialog("إرسال للجميع؟", "«$title» يوصل لكل المستخدمين داخل التطبيق.", "إرسال", { confirm = false }) {
        confirm = false
        ctx.run {
            val n = ctx.repo.announce(title, body) { done, total -> progress = "أُرسل $done من $total" }
            ctx.snackbar.showSnackbar("✅ أُرسل لـ $n مستخدم"); title = ""; body = ""
        }
    }
}
