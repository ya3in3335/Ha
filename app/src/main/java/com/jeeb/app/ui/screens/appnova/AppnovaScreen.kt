package com.jeeb.app.ui.screens.appnova

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Handshake
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Rocket
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.jeeb.app.ui.components.LoadingBox
import com.jeeb.app.ui.components.SectionHeader

// Appnova's own colours (from its site), so the page reads as theirs inside Jeeb.
private val NovaBlue = Color(0xFF1E90FF)
private val NovaSky = Color(0xFF6FD2FF)
private val NovaDeep = Color(0xFF0B4BA8)
private val NovaInk = Color(0xFF04060C)
private val NovaHero = Brush.linearGradient(listOf(NovaInk, Color(0xFF0A1F4D), NovaDeep))
private const val LOGO = "file:///android_asset/appnova/logo.png"

// ── the banner on Home ───────────────────────────────────────────────────────

/** Top-of-Home banner for workspaces not activated as paid; opens the Appnova page. */
@Composable
fun AppnovaBannerSlot(onOpen: () -> Unit, modifier: Modifier = Modifier, vm: AppnovaBannerViewModel = hiltViewModel()) {
    val show by vm.show.collectAsStateWithLifecycle()
    if (show) AppnovaBanner(onOpen, modifier)
}

@Composable
fun AppnovaBanner(onOpen: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(NovaHero)
            .border(1.dp, NovaSky.copy(alpha = .35f), RoundedCornerShape(22.dp))
            .clickable(onClick = onOpen).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = .08f)), contentAlignment = Alignment.Center) {
            AsyncImage(LOGO, "Appnova", Modifier.size(34.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("تحب تطبيق ولا موقع لمشروعك؟", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
            Text("Appnova تصنعهولك من الفكرة حتى النشر · شوف الخدمات", color = NovaSky, style = MaterialTheme.typography.bodySmall)
        }
        Box(Modifier.size(34.dp).clip(CircleShape).background(NovaBlue), contentAlignment = Alignment.Center) {
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, "افتح", tint = Color.White)
        }
    }
}

// ── the page ─────────────────────────────────────────────────────────────────

@Composable
fun AppnovaScreen(onBack: () -> Unit, vm: AppnovaViewModel = hiltViewModel()) {
    val c by vm.content.collectAsStateWithLifecycle()
    val content = c ?: run { LoadingBox(); return }
    AppnovaContentView(content, onBack)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppnovaContentView(c: AppnovaContent, onBack: () -> Unit) {
    val context = LocalContext.current
    var playing by remember { mutableStateOf<AppnovaContent.Video?>(null) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { Hero(c, onBack, onOrder = { openWhatsApp(context, c.contact, null) }) }
        if (c.stats.isNotEmpty()) item {
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                c.stats.forEach { s -> StatTile(s, Modifier.weight(1f)) }
            }
        }
        if (c.videos.isNotEmpty()) {
            item { Section("شاهد الفيديو") }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    c.videos.forEach { v -> VideoCard(v) { playing = v } }
                }
            }
        }
        if (c.services.isNotEmpty()) {
            item { Section("خدماتنا", "من الفكرة إلى الإطلاق، فريق واحد يتكفّل بكل شيء.") }
            c.services.forEach { s -> item { ServiceCard(s, Modifier.padding(horizontal = 16.dp)) } }
        }
        if (c.apps.isNotEmpty()) {
            item { Section("تطبيقات من صنعنا", "تطبيقات حقيقية يستعملها زبائن كل يوم.") }
            c.apps.forEach { a -> item { AppCard(a, Modifier.padding(horizontal = 16.dp)) { openUrl(context, it) } } }
        }
        if (c.projects.isNotEmpty()) {
            item { Section("أعمالنا", "مشاريع تعمل في الواقع.") }
            c.projects.forEach { p -> item { ProjectCard(p, Modifier.padding(horizontal = 16.dp)) } }
        }
        if (c.process.isNotEmpty()) {
            item { Section("طريقة العمل", "تعرف في كل لحظة أين وصل مشروعك.") }
            item { Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { c.process.forEachIndexed { i, s -> StepRow(i + 1, s) } } }
        }
        if (c.testimonials.isNotEmpty()) {
            item { Section("آراء العملاء") }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    c.testimonials.forEach { TestimonialCard(it) }
                }
            }
        }
        c.partners?.let { p -> item { PartnersCard(p, Modifier.padding(horizontal = 16.dp)) { openUrl(context, AppnovaContent.SITE + "/#partners") } } }
        item { Section(c.contact.title, c.contact.subtitle) }
        item { OrderForm(c.contact, Modifier.padding(horizontal = 16.dp)) }
        item { ContactRow(c.contact, Modifier.padding(horizontal = 16.dp)) }
        item {
            Text("${c.name} — ${c.tagline}", Modifier.fillMaxWidth().padding(16.dp), textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    playing?.let { VideoPlayerDialog(it) { playing = null } }
}

@Composable
private fun Hero(c: AppnovaContent, onBack: () -> Unit, onOrder: () -> Unit) {
    val context = LocalContext.current
    Box(Modifier.fillMaxWidth().background(NovaHero, RoundedCornerShape(bottomStart = 34.dp, bottomEnd = 34.dp))) {
        // soft glow behind the logo
        Box(Modifier.align(Alignment.TopCenter).padding(top = 40.dp).size(260.dp).background(Brush.radialGradient(listOf(NovaBlue.copy(alpha = .45f), Color.Transparent)), CircleShape))
        Column(Modifier.fillMaxWidth().statusBarsPadding().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.background(Color.White.copy(alpha = .1f), CircleShape)) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, "رجوع", tint = Color.White)
                }
                Spacer(Modifier.weight(1f))
                Text("بالتعاون مع جيب", color = Color.White.copy(alpha = .6f), style = MaterialTheme.typography.labelMedium)
            }
            AsyncImage(LOGO, c.name, Modifier.size(110.dp))
            Text(c.name, color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold)
            if (c.badge.isNotBlank()) {
                Surface(shape = RoundedCornerShape(50), color = NovaBlue.copy(alpha = .18f), border = BorderStroke(1.dp, NovaSky.copy(alpha = .5f)), modifier = Modifier.padding(top = 6.dp)) {
                    Text(c.badge, Modifier.padding(horizontal = 14.dp, vertical = 5.dp), color = NovaSky, style = MaterialTheme.typography.labelLarge)
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(c.heroTitle.ifBlank { c.tagline }, color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(c.heroSubtitle.ifBlank { c.description }, color = Color.White.copy(alpha = .8f), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onOrder, colors = ButtonDefaults.buttonColors(containerColor = NovaBlue, contentColor = Color.White), modifier = Modifier.height(50.dp)) {
                    Icon(Icons.Outlined.Rocket, null); Spacer(Modifier.width(6.dp)); Text("اطلب مشروعك", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(onClick = { openUrl(context, AppnovaContent.SITE) }, border = BorderStroke(1.dp, Color.White.copy(alpha = .4f)), modifier = Modifier.height(50.dp)) {
                    Icon(Icons.Outlined.Language, null, tint = Color.White); Spacer(Modifier.width(6.dp)); Text("الموقع", color = Color.White)
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun Section(title: String, sub: String? = null) {
    Column(Modifier.padding(horizontal = 16.dp).padding(top = 6.dp)) {
        SectionHeader(title)
        if (!sub.isNullOrBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun StatTile(s: AppnovaContent.Stat, modifier: Modifier) {
    Card(modifier, shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.fillMaxWidth().padding(vertical = 12.dp, horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(s.value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = NovaBlue)
            Text(s.label, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
        }
    }
}

private fun serviceIcon(key: String): ImageVector = when (key) {
    "android" -> Icons.Outlined.PhoneAndroid
    "web" -> Icons.Outlined.Language
    "erp" -> Icons.Outlined.Inventory2
    "shield" -> Icons.Outlined.Security
    "bot" -> Icons.Outlined.SmartToy
    "design" -> Icons.Outlined.Palette
    else -> Icons.Outlined.AutoAwesome
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ServiceCard(s: AppnovaContent.Service, modifier: Modifier) {
    Card(modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(16.dp)).background(Brush.linearGradient(listOf(NovaBlue, NovaDeep))), contentAlignment = Alignment.Center) {
                Icon(serviceIcon(s.icon), null, tint = Color.White)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(s.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(s.desc, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (s.tags.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { s.tags.forEach { Tag(it) } }
            }
        }
    }
}

@Composable
private fun Tag(t: String) {
    Text(t, Modifier.background(NovaBlue.copy(alpha = .12f), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 3.dp),
        color = NovaBlue, style = MaterialTheme.typography.labelSmall)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppCard(a: AppnovaContent.AppItem, modifier: Modifier, onOpen: (String) -> Unit) {
    var open by rememberSaveable(a.name) { mutableStateOf(false) }
    val color = runCatching { Color(android.graphics.Color.parseColor(a.color)) }.getOrDefault(NovaBlue)
    Card(modifier.fillMaxWidth().animateContentSize().clickable { open = !open }, shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(color), contentAlignment = Alignment.Center) {
                    Text(a.name.take(1), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 22.sp)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(a.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(listOf(a.subtitle, a.category).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (a.hook.isNotBlank()) Text(a.hook, style = MaterialTheme.typography.bodyMedium)
            if (open) {
                if (a.description.isNotBlank()) Text(a.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                a.features.forEach { (emoji, t, d) ->
                    Row { Text(emoji); Spacer(Modifier.width(8.dp)); Column { Text(t, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium); Text(d, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { open = !open }) { Text(if (open) "أقل" else "التفاصيل") }
                Spacer(Modifier.weight(1f))
                a.download?.let { url ->
                    Button(onClick = { onOpen(url) }, colors = ButtonDefaults.buttonColors(containerColor = color)) {
                        Icon(Icons.Outlined.Download, null); Spacer(Modifier.width(6.dp)); Text(if (a.size.isNotBlank()) "حمّل · ${a.size}" else "حمّل")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProjectCard(p: AppnovaContent.Project, modifier: Modifier) {
    Card(modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .5f))) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(p.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (p.year.isNotBlank()) Text(p.year, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(p.desc, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { p.tags.forEach { Tag(it) } }
        }
    }
}

@Composable
private fun StepRow(n: Int, s: AppnovaContent.Step) {
    Row(verticalAlignment = Alignment.Top) {
        Box(Modifier.size(38.dp).clip(CircleShape).background(Brush.linearGradient(listOf(NovaBlue, NovaDeep))), contentAlignment = Alignment.Center) {
            Text("$n", color = Color.White, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(s.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(s.desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun TestimonialCard(t: AppnovaContent.Testimonial) {
    Card(Modifier.width(280.dp), shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row { repeat(t.rating.coerceIn(1, 5)) { Icon(Icons.Outlined.Star, null, tint = Color(0xFFF5B83D), modifier = Modifier.size(18.dp)) } }
            Text("«${t.text}»", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.heightIn(min = 72.dp))
            Text(t.name, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
            if (t.role.isNotBlank()) Text(t.role, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PartnersCard(p: AppnovaContent.Partners, modifier: Modifier, onJoin: () -> Unit) {
    Box(modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(NovaHero).padding(18.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Handshake, null, tint = NovaSky)
                Spacer(Modifier.width(8.dp))
                Text(p.title, color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (p.commission.isNotBlank()) Text(p.commission, color = NovaInk, fontWeight = FontWeight.Bold,
                    modifier = Modifier.background(Color(0xFFF5B83D), RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 4.dp))
            }
            Text(p.subtitle, color = Color.White.copy(alpha = .8f), style = MaterialTheme.typography.bodyMedium)
            p.benefits.filter { it.isNotBlank() }.forEach { Text("✓  $it", color = Color.White, style = MaterialTheme.typography.bodySmall) }
            p.steps.forEachIndexed { i, s -> Text("${i + 1}. ${s.title} — ${s.desc}", color = NovaSky, style = MaterialTheme.typography.bodySmall) }
            if (p.terms.isNotBlank()) Text(p.terms, color = Color.White.copy(alpha = .55f), style = MaterialTheme.typography.labelSmall)
            Button(onClick = onJoin, colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = NovaDeep), modifier = Modifier.fillMaxWidth()) {
                Text("ولّي وسيط وخذ رابطك", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OrderForm(contact: AppnovaContent.Contact, modifier: Modifier) {
    val context = LocalContext.current
    val types = listOf("تطبيق أندرويد", "موقع / متجر", "نظام إدارة", "شيء آخر")
    var name by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var type by rememberSaveable { mutableStateOf(types[0]) }
    var idea by rememberSaveable { mutableStateOf("") }
    Card(modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(name, { name = it.take(60) }, Modifier.fillMaxWidth(), label = { Text("الاسم الكامل") }, singleLine = true)
            OutlinedTextField(phone, { phone = it.take(20) }, Modifier.fillMaxWidth(), label = { Text("رقم الهاتف") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                textStyle = androidx.compose.material3.LocalTextStyle.current.copy(textDirection = TextDirection.Ltr))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                types.forEach { t -> FilterChip(selected = type == t, onClick = { type = t }, label = { Text(t) }) }
            }
            OutlinedTextField(idea, { idea = it.take(600) }, Modifier.fillMaxWidth(), label = { Text("اشرح فكرتك باختصار") }, minLines = 3)
            Button(
                onClick = { openWhatsApp(context, contact, orderText(name, phone, type, idea)) },
                enabled = name.isNotBlank() && idea.isNotBlank() && contact.whatsapp != null,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A34A), contentColor = Color.White),
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Icon(Icons.Outlined.Send, null); Spacer(Modifier.width(8.dp)); Text("أرسل الطلب في واتساب", fontWeight = FontWeight.Bold) }
            Text("يوصلهم طلبك في واتساب، ويردّو عليك بعرض واضح: المدة، السعر، وواش تاخذ بالضبط.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The WhatsApp message a request opens with (also used by the tests). */
fun orderText(name: String, phone: String, type: String, idea: String) = buildString {
    append("السلام عليكم Appnova 👋\n")
    append("الاسم: ").append(name.trim()).append('\n')
    if (phone.isNotBlank()) append("الهاتف: ").append(phone.trim()).append('\n')
    append("نوع المشروع: ").append(type).append('\n')
    append("الفكرة: ").append(idea.trim()).append('\n')
    append("(من تطبيق جيب)")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ContactRow(c: AppnovaContent.Contact, modifier: Modifier) {
    val context = LocalContext.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            c.email?.let { e -> OutlinedButton(onClick = { openUrl(context, "mailto:$e") }) { Icon(Icons.Outlined.Email, null); Spacer(Modifier.width(6.dp)); Text(e) } }
            OutlinedButton(onClick = { openUrl(context, c.website) }) { Icon(Icons.Outlined.Language, null); Spacer(Modifier.width(6.dp)); Text("appnovadz.com") }
        }
        if (c.hours.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Schedule, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant); Spacer(Modifier.width(6.dp))
            Text(listOf(c.hours, c.address).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ── videos ───────────────────────────────────────────────────────────────────

@Composable
private fun VideoCard(v: AppnovaContent.Video, onPlay: () -> Unit) {
    val w = if (v.vertical) 200.dp else 300.dp
    Column(Modifier.width(w)) {
        Box(Modifier.fillMaxWidth().aspectRatio(if (v.vertical) 9f / 16f else 16f / 9f).clip(RoundedCornerShape(22.dp)).background(NovaHero).clickable(onClick = onPlay),
            contentAlignment = Alignment.Center) {
            v.poster?.let { p ->
                AsyncImage(if (p.startsWith("asset:")) "file:///android_asset/appnova/" + p.removePrefix("asset:") else p, null,
                    Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .55f)))))
            Box(Modifier.size(64.dp).clip(CircleShape).background(Color.White.copy(alpha = .92f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.PlayArrow, "شغّل", tint = NovaDeep, modifier = Modifier.size(40.dp))
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(v.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 2)
        if (v.desc.isNotBlank()) Text(v.desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3)
    }
}

/** Plays the video full screen with sound and the usual controls (streams from Appnova's site). */
@Composable
private fun VideoPlayerDialog(v: AppnovaContent.Video, onClose: () -> Unit) {
    var ready by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            AndroidView(factory = { ctx ->
                VideoView(ctx).apply {
                    val mc = MediaController(ctx); mc.setAnchorView(this); setMediaController(mc)
                    setOnPreparedListener { ready = true; start() }
                    setOnErrorListener { _, _, _ -> failed = true; true }
                    setVideoURI(Uri.parse(v.url))
                }
            }, modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp), onRelease = { it.stopPlayback() })
            if (!ready && !failed) CircularProgressIndicator(color = Color.White)
            if (failed) Text("تعذّر تشغيل الفيديو. تأكّد من الأنترنت وعاود.", color = Color.White, modifier = Modifier.padding(24.dp), textAlign = TextAlign.Center)
            IconButton(onClick = onClose, modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(12.dp).background(Color.White.copy(alpha = .15f), CircleShape)) {
                Icon(Icons.Outlined.Close, "إغلاق", tint = Color.White)
            }
        }
    }
}

// ── intents ──────────────────────────────────────────────────────────────────

private fun openUrl(context: Context, url: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

private fun openWhatsApp(context: Context, c: AppnovaContent.Contact, text: String?) {
    val url = c.whatsappUrl(text ?: "السلام عليكم Appnova 👋 حاب نطلب مشروع (من تطبيق جيب)") ?: c.website
    openUrl(context, url)
}
