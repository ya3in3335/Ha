package com.jeeb.app.ui.screens.plans

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Redeem
import androidx.compose.material.icons.outlined.Rocket
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.jeeb.app.domain.model.BillingConfig
import com.jeeb.app.domain.model.BillingPeriod
import com.jeeb.app.domain.model.CodeKind
import com.jeeb.app.domain.model.LimitKind
import com.jeeb.app.domain.model.LimitReachedException
import com.jeeb.app.domain.model.PayMethod
import com.jeeb.app.domain.model.PlanTier
import com.jeeb.app.domain.model.PlanUsage
import com.jeeb.app.domain.model.Plans
import com.jeeb.app.domain.model.Role
import com.jeeb.app.domain.model.WorkspacePlan
import com.jeeb.app.domain.repository.PlanRepository
import com.jeeb.app.domain.repository.WorkspaceRepository
import com.jeeb.app.domain.usecase.PlanGuard
import com.jeeb.app.ui.components.BaseViewModel
import com.jeeb.app.ui.components.JeebTopBar
import com.jeeb.app.ui.components.LoadingBox
import com.jeeb.app.ui.components.SectionHeader
import com.jeeb.app.ui.theme.Jeeb
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import javax.inject.Inject

data class PlansUi(
    val loading: Boolean = true,
    val workspaceId: String = "",
    val plan: WorkspacePlan = WorkspacePlan(),
    val config: BillingConfig = BillingConfig(),
    val usage: PlanUsage = PlanUsage(0, 0, 0),
    val isAdmin: Boolean = false,
    val trialAvailable: Boolean = false,
    val paymentsAvailable: Boolean = true,
    val now: Long = System.currentTimeMillis(),
    val requests: List<com.jeeb.app.domain.model.PaymentRequest> = emptyList(),
) {
    val current: PlanTier get() = plan.effective(now)

    /** Payment methods offered for a currency (online ones need the billing server). */
    fun methods(currency: com.jeeb.app.domain.model.Currency): List<PayMethod> = PayMethod.entries.filter { m ->
        m.currency == currency && when (m) {
            PayMethod.EDAHABIA, PayMethod.CIB -> paymentsAvailable
            PayMethod.BARIDIMOB -> config.baridi != null
            PayMethod.CARD_USD -> paymentsAvailable && config.usdEnabled
        }
    }
}

data class PlansLocal(
    val period: BillingPeriod = BillingPeriod.YEAR,
    val busy: Boolean = false,
    val code: String = "",
    val referralCode: String? = null,
    val currency: com.jeeb.app.domain.model.Currency = com.jeeb.app.domain.model.Currency.DZD,
    val currencyChosen: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class PlansViewModel @Inject constructor(
    private val workspaces: WorkspaceRepository,
    private val plans: PlanRepository,
    guard: PlanGuard,
) : BaseViewModel() {
    val ui: StateFlow<PlansUi> = workspaces.activeWorkspaceId.filterNotNull().flatMapLatest { ws ->
        combine(
            combine(plans.plan(ws), plans.config, guard.usage(ws)) { p, c, u -> Triple(p, c, u) },
            workspaces.me(ws), plans.trialAvailable, plans.paymentRequests(ws),
        ) { (p, c, u), me, t, r ->
            PlansUi(false, ws, p, c, u, me?.role == Role.ADMIN, t, plans.paymentsAvailable, requests = r)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), PlansUi())

    private val _local = MutableStateFlow(PlansLocal())
    val local: StateFlow<PlansLocal> = _local

    private val _open = Channel<String>(Channel.BUFFERED)
    /** Payment pages / share texts to hand to the system. */
    val open = _open.receiveAsFlow()
    private val _share = Channel<String>(Channel.BUFFERED)
    val share = _share.receiveAsFlow()

    private suspend fun ws() = workspaces.activeWorkspaceId.filterNotNull().first()

    fun setPeriod(p: BillingPeriod) = _local.update { it.copy(period = p) }
    fun setCode(c: String) = _local.update { it.copy(code = c.take(16)) }

    private fun busy(block: suspend () -> Unit) {
        if (_local.value.busy) return
        _local.update { it.copy(busy = true) }
        launchSafely(onError = { _local.update { s -> s.copy(busy = false) }; message(it) }) {
            block()
            _local.update { it.copy(busy = false) }
        }
    }

    fun startTrial() = busy {
        plans.startTrial(ws())
        message("تفعّلت خطة «تاجر» مجاناً لمدة ${Plans.TRIAL_DAYS} يوماً 🎉")
    }

    /** First call (from the device country) sets the default; the user can switch afterwards. */
    fun setCurrency(c: com.jeeb.app.domain.model.Currency, user: Boolean) =
        _local.update { if (!user && it.currencyChosen) it else it.copy(currency = c, currencyChosen = user || it.currencyChosen) }

    fun submitTransfer(tier: PlanTier, reference: String, onDone: () -> Unit) = busy {
        plans.submitTransfer(ws(), tier, _local.value.period, reference)
        onDone()
        message("وصلنا طلبك ✅ تتفعّل الخطة كي يتأكد التحويل (عادةً في نفس النهار)")
    }

    fun subscribe(tier: PlanTier, method: PayMethod) = busy {
        val url = plans.checkout(ws(), tier, _local.value.period, method)
        _open.send(url)
    }

    fun shareReferral() = busy {
        val code = plans.referralCode(ws())
        _local.update { it.copy(referralCode = code) }
        _share.send(
            "جرّب تطبيق «جيب حتى يفرغ الجيب» لتنظيم مشتريات المحل مع العمال.\n" +
                "أدخل رمزي $code في صفحة الخطط، وكي تشترك نربحو بجوج شهر بلاش.",
        )
    }

    fun applyCode() = busy {
        val kind = plans.applyCode(ws(), _local.value.code)
        _local.update { it.copy(code = "") }
        message(
            when (kind) {
                CodeKind.REFERRAL -> "تم! كي تشترك أول مرة تاخذ شهر زيادة بلاش، وصاحب الرمز ثاني"
                CodeKind.PARTNER -> "تم ربط رمز الشريك: تخفيض على اشتراكك"
            },
        )
    }
}

@Composable
fun PlansScreen(onBack: () -> Unit, vm: PlansViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val local by vm.local.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
    LaunchedEffect(Unit) {
        vm.open.collect { url ->
            try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            catch (_: ActivityNotFoundException) { snackbar.showSnackbar("لا يوجد متصفح لفتح صفحة الدفع") }
        }
    }
    LaunchedEffect(Unit) {
        vm.share.collect { text ->
            context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
        }
    }
    var payFor by remember { mutableStateOf<PlanTier?>(null) }
    var transferFor by remember { mutableStateOf<PlanTier?>(null) }
    LaunchedEffect(Unit) { vm.setCurrency(deviceCurrency(context), user = false) }

    Scaffold(topBar = { JeebTopBar("الخطط والاشتراك", onBack) }, snackbarHost = { SnackbarHost(snackbar) }) { p ->
        if (ui.loading) { LoadingBox(Modifier.padding(p)); return@Scaffold }
        PlansContent(ui, local, Modifier.padding(p),
            onPeriod = vm::setPeriod, onTrial = vm::startTrial, onSubscribe = { payFor = it },
            onShare = vm::shareReferral, onCode = vm::setCode, onApplyCode = vm::applyCode,
            onCurrency = { vm.setCurrency(it, user = true) })
    }
    payFor?.let { tier ->
        PayMethodDialog(
            tier, local.period, local.currency.format(Plans.price(ui.config, tier, local.period, ui.plan, currency = local.currency)),
            ui.methods(local.currency),
            onPick = { m ->
                payFor = null
                if (m == PayMethod.BARIDIMOB) transferFor = tier else vm.subscribe(tier, m)
            },
            onDismiss = { payFor = null },
        )
    }
    transferFor?.let { tier ->
        val info = ui.config.baridi
        if (info != null) TransferDialog(
            tier, local.period, Plans.price(ui.config, tier, local.period, ui.plan), info, local.busy,
            onSend = { ref -> vm.submitTransfer(tier, ref) { transferFor = null } },
            onDismiss = { transferFor = null },
        )
    }
}

/** DZD for devices in Algeria (SIM / network / locale), USD elsewhere. */
fun deviceCurrency(context: android.content.Context): com.jeeb.app.domain.model.Currency {
    val tm = context.getSystemService(android.content.Context.TELEPHONY_SERVICE) as? android.telephony.TelephonyManager
    val country = listOfNotNull(tm?.simCountryIso, tm?.networkCountryIso, java.util.Locale.getDefault().country)
        .firstOrNull { it.isNotBlank() }?.lowercase()
    return if (country == null || country == "dz") com.jeeb.app.domain.model.Currency.DZD else com.jeeb.app.domain.model.Currency.USD
}

@Composable
fun PlansContent(
    ui: PlansUi,
    local: PlansLocal,
    modifier: Modifier = Modifier,
    onPeriod: (BillingPeriod) -> Unit = {},
    onTrial: () -> Unit = {},
    onSubscribe: (PlanTier) -> Unit = {},
    onShare: () -> Unit = {},
    onCode: (String) -> Unit = {},
    onApplyCode: () -> Unit = {},
    onCurrency: (com.jeeb.app.domain.model.Currency) -> Unit = {},
) {
    val canBuy = ui.isAdmin && ui.config.enabled && ui.methods(local.currency).isNotEmpty()
    LazyColumn(modifier, contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 40.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { StatusCard(ui, onTrial, local.busy) }
        ui.requests.firstOrNull()?.let { r -> if (r.status != "confirmed" || ui.now - r.createdAt < 3 * Plans.DAY_MS) item { RequestCard(r) } }
        item { UsageCard(ui) }
        if (ui.config.salePct(ui.now) > 0 || ui.config.promo != null) item { OfferBanner(ui.config, ui.now) }
        if (local.currency == com.jeeb.app.domain.model.Currency.DZD && ui.config.launchLeft > 0 && ui.current != PlanTier.BUSINESS) item { LaunchBanner(ui.config) }
        item {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                BillingPeriod.entries.forEachIndexed { i, per ->
                    SegmentedButton(
                        selected = local.period == per, onClick = { onPeriod(per) },
                        shape = SegmentedButtonDefaults.itemShape(i, BillingPeriod.entries.size),
                    ) {
                        val save = Plans.yearlySavingMonths(ui.config, PlanTier.TRADER)
                        val yearly = when { save == 2 -> "سنوي (شهرين بلاش)"; save > 0 -> "سنوي (وفّر $save أشهر)"; else -> per.labelAr }
                        Text(if (per == BillingPeriod.YEAR) yearly else per.labelAr)
                    }
                }
            }
        }
        PlanTier.entries.forEach { tier ->
            item(key = tier.wire) {
                PlanCard(tier, ui, local, canBuy, onSubscribe = { onSubscribe(tier) })
            }
        }
        if (ui.config.usdEnabled && ui.isAdmin) item {
            val usd = local.currency == com.jeeb.app.domain.model.Currency.USD
            TextButton(
                { onCurrency(if (usd) com.jeeb.app.domain.model.Currency.DZD else com.jeeb.app.domain.model.Currency.USD) },
                Modifier.fillMaxWidth(),
            ) { Text(if (usd) "راك في الجزائر؟ الدفع بالدينار" else "راك برّا الجزائر؟ الدفع بالدولار (Visa / Mastercard)") }
        }
        if (!ui.isAdmin) item {
            Text("المسؤول فقط يقدر يبدّل خطة مساحة العمل.", style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        }
        if (ui.isAdmin) {
            item { SectionHeader("عرّض محل وخذ شهر بلاش") }
            item { ReferralCard(ui, local, onShare) }
            if (ui.plan.canEnterCode) item { CodeCard(local, onCode, onApplyCode) }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Lock, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(6.dp))
                Text("دفع آمن عبر Chargily بالبطاقة الذهبية أو CIB", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun StatusCard(ui: PlansUi, onTrial: () -> Unit, busy: Boolean) {
    val shape = RoundedCornerShape(24.dp)
    Box(Modifier.fillMaxWidth().background(Jeeb.extras.heroGradient, shape).padding(20.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.WorkspacePremium, null, tint = Color.White)
                Spacer(Modifier.width(8.dp))
                Text("خطتك الحالية: ${ui.current.labelAr}", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
            val days = ui.plan.daysLeft(ui.now)
            val line = when {
                ui.plan.gift && ui.current != PlanTier.FREE && ui.plan.isLifetime -> "هدية من إدارة التطبيق 🎁 — مدى الحياة"
                ui.plan.gift && ui.current != PlanTier.FREE -> "هدية من إدارة التطبيق 🎁 — باقي $days يوم"
                ui.plan.isTrialActive(ui.now) -> "تجربة مجانية — باقي $days يوم"
                ui.current != PlanTier.FREE -> "مفعّلة — باقي $days يوم"
                ui.plan.trial || ui.plan.paidOnce -> "انتهت المدة، رجعت المساحة للخطة المجانية"
                else -> "الخطة المجانية بلا مدة"
            }
            Text(line, color = Color.White.copy(alpha = .85f), style = MaterialTheme.typography.bodyMedium)
            if (ui.isAdmin && ui.trialAvailable && ui.current == PlanTier.FREE) {
                Spacer(Modifier.height(6.dp))
                Button(
                    onClick = onTrial, enabled = !busy, modifier = Modifier.fillMaxWidth().height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF1D3FBF)),
                ) { Text("جرّب «تاجر» ${Plans.TRIAL_DAYS} يوم بلاش — بلا بطاقة", fontWeight = FontWeight.Bold) }
            }
        }
    }
}

@Composable
private fun UsageCard(ui: PlansUi) {
    val limits = Plans.limits(ui.current)
    Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("الاستعمال", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            LimitKind.entries.forEach { k ->
                val used = ui.usage.of(k)
                val max = limits.of(k)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row {
                        Text(k.labelAr, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Text(if (max == null) "$used (بلا حدود)" else "$used من $max", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    }
                    if (max != null) {
                        val f = (used.toFloat() / max).coerceIn(0f, 1f)
                        LinearProgressIndicator(
                            progress = { f }, modifier = Modifier.fillMaxWidth().height(6.dp),
                            color = if (used >= max) Jeeb.extras.danger else if (used >= max - 1) Jeeb.extras.warning else Jeeb.extras.success,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OfferBanner(config: BillingConfig, now: Long) {
    val pct = config.salePct(now)
    Row(
        Modifier.fillMaxWidth().background(Jeeb.extras.danger.copy(alpha = .10f), MaterialTheme.shapes.large)
            .border(1.dp, Jeeb.extras.danger.copy(alpha = .35f), MaterialTheme.shapes.large).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Redeem, null, tint = Jeeb.extras.danger)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            if (pct > 0) {
                val until = config.saleUntil?.let { " حتى ${java.text.SimpleDateFormat("d/M", java.util.Locale.ROOT).format(java.util.Date(it))}" }.orEmpty()
                Text("${config.saleLabel ?: "عرض خاص"}: تخفيض $pct% على كل الخطط$until", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge)
            }
            config.promo?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

@Composable
private fun LaunchBanner(config: BillingConfig) {
    Row(
        Modifier.fillMaxWidth().background(Jeeb.extras.warning.copy(alpha = .14f), MaterialTheme.shapes.large)
            .border(1.dp, Jeeb.extras.warning.copy(alpha = .4f), MaterialTheme.shapes.large).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Rocket, null, tint = Jeeb.extras.warning)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text("سعر الإطلاق: «تاجر» ${config.launchPrice} دج للعام كامل", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge)
            Text("لأول ${config.launchTotal} محل، ويبقى لك هذا السعر في كل تجديد. باقي ${config.launchLeft} مكان.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PlanCard(tier: PlanTier, ui: PlansUi, local: PlansLocal, canBuy: Boolean, onSubscribe: () -> Unit) {
    val highlight = tier == PlanTier.TRADER
    val isCurrent = ui.current == tier
    val border = if (highlight) MaterialTheme.colorScheme.primary else Jeeb.extras.cardBorder
    Card(
        Modifier.fillMaxWidth().animateContentSize().border(if (highlight) 2.dp else 1.dp, border, MaterialTheme.shapes.large),
        shape = MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tier.labelAr, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (highlight) Badge("الأكثر اختياراً", MaterialTheme.colorScheme.primary)
                if (isCurrent) { Spacer(Modifier.width(6.dp)); Badge("خطتك", Jeeb.extras.success) }
            }
            PriceLine(tier, ui, local.period, local.currency)
            Plans.featuresAr(tier).forEach { f ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.CheckCircle, null, Modifier.size(18.dp), tint = Jeeb.extras.success)
                    Spacer(Modifier.width(8.dp))
                    Text(f, style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (tier != PlanTier.FREE && canBuy) {
                val renew = isCurrent && !ui.plan.trial
                val label = when {
                    renew -> "جدّد الاشتراك"
                    ui.plan.isTrialActive(ui.now) && tier == PlanTier.TRADER -> "اشترك الآن (ما تخسرش أيام التجربة)"
                    else -> "اشترك في «${tier.labelAr}»"
                }
                if (highlight) Button(onSubscribe, Modifier.fillMaxWidth().height(50.dp), enabled = !local.busy) { Text(label) }
                else OutlinedButton(onSubscribe, Modifier.fillMaxWidth().height(50.dp), enabled = !local.busy) { Text(label) }
            }
        }
    }
}

@Composable
private fun PriceLine(tier: PlanTier, ui: PlansUi, period: BillingPeriod, currency: com.jeeb.app.domain.model.Currency) {
    if (tier == PlanTier.FREE) {
        Text(currency.format(0), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold); return
    }
    val price = Plans.price(ui.config, tier, period, ui.plan, currency = currency)
    val base = (if (currency == com.jeeb.app.domain.model.Currency.USD) ui.config.pricesUsd else ui.config.prices)[tier]?.get(period) ?: price
    val per = if (period == BillingPeriod.YEAR) "/ العام" else "/ الشهر"
    Row(verticalAlignment = Alignment.Bottom) {
        Text(currency.format(price), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(6.dp))
        Text(per, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (price < base) {
            Spacer(Modifier.width(10.dp))
            Text("بدل ${currency.format(base)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough)
        }
    }
    if (period == BillingPeriod.YEAR) {
        Text("يعني ${currency.format(price / 12)} في الشهر", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Badge(text: String, color: Color) {
    Text(text, Modifier.background(color.copy(alpha = .14f), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 3.dp),
        color = color, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
}

@Composable
private fun ReferralCard(ui: PlansUi, local: PlansLocal, onShare: () -> Unit) {
    Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Redeem, null, tint = Jeeb.extras.violet)
                Spacer(Modifier.width(8.dp))
                Text("كي يشترك محل بالرمز تاعك، تاخذو بجوج شهر «تاجر» بلاش.", style = MaterialTheme.typography.bodyMedium)
            }
            val code = local.referralCode ?: ui.plan.referralCode
            if (code != null) Text("رمزك: $code", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Jeeb.extras.violet)
            OutlinedButton(onShare, Modifier.fillMaxWidth(), enabled = !local.busy) {
                Icon(Icons.Outlined.Share, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("شارك الرمز")
            }
        }
    }
}

@Composable
private fun CodeCard(local: PlansLocal, onCode: (String) -> Unit, onApply: () -> Unit) {
    Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("عندك رمز؟", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text("رمز محل صديق (شهر بلاش) أو رمز تاجر الجملة تاعك (تخفيض).", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    local.code, onCode, Modifier.weight(1f), singleLine = true, placeholder = { Text("مثلاً: K7Q2MX") },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                )
                Spacer(Modifier.width(8.dp))
                Button(onApply, enabled = local.code.isNotBlank() && !local.busy, modifier = Modifier.height(54.dp)) { Text("تأكيد") }
            }
        }
    }
}

@Composable
private fun PayMethodDialog(tier: PlanTier, period: BillingPeriod, price: String, methods: List<PayMethod>, onPick: (PayMethod) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.CreditCard, null) },
        title = { Text("«${tier.labelAr}» ${period.labelAr} — $price") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("اختر طريقة الدفع. بالبطاقة تتحل صفحة دفع آمنة وتتفعّل الخطة وحدها؛ بالتحويل تتفعّل كي يتأكد التحويل.")
                methods.forEach { m ->
                    OutlinedButton({ onPick(m) }, Modifier.fillMaxWidth().height(50.dp)) { Text(m.labelAr) }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onDismiss) { Text("إلغاء") } },
    )
}

@Composable
private fun TransferDialog(
    tier: PlanTier, period: BillingPeriod, amount: Int, info: com.jeeb.app.domain.model.BaridiInfo, busy: Boolean,
    onSend: (String) -> Unit, onDismiss: () -> Unit,
) {
    var ref by rememberSaveable { mutableStateOf("") }
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("تحويل بريدي موب — $amount دج") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("1. حوّل $amount دج من BaridiMob (ولا من مكتب البريد) لهذا الحساب:")
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Column(Modifier.padding(12.dp).fillMaxWidth()) {
                        if (info.name.isNotBlank()) Text(info.name, fontWeight = FontWeight.Bold)
                        Text("RIP: ${info.rip}", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                        TextButton({ clipboard.setText(androidx.compose.ui.text.AnnotatedString(info.rip)) }) { Text("نسخ الـ RIP") }
                    }
                }
                info.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Text("2. اكتب رقم العملية (Référence) اللي يعطيهولك BaridiMob:")
                OutlinedTextField(ref, { ref = it.take(60) }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("رقم العملية") })
                Text("«${tier.labelAr}» ${period.labelAr}. تتفعّل الخطة كي نتأكدو من التحويل.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { Button({ onSend(ref) }, enabled = ref.trim().length >= 4 && !busy) { Text("بعث") } },
        dismissButton = { TextButton(onDismiss) { Text("إلغاء") } },
    )
}

@Composable
private fun RequestCard(r: com.jeeb.app.domain.model.PaymentRequest) {
    val (color, text) = when (r.status) {
        "confirmed" -> Jeeb.extras.success to "تأكد التحويل ✅ «${r.tier.labelAr}» مفعّلة"
        "rejected" -> Jeeb.extras.danger to ("ما لقيناش التحويل رقم ${r.reference}" + (r.note?.let { " — $it" } ?: ""))
        else -> Jeeb.extras.info to "تحويل ${r.amount} دج (رقم ${r.reference}) قيد التأكيد"
    }
    Row(
        Modifier.fillMaxWidth().background(color.copy(alpha = .10f), MaterialTheme.shapes.large)
            .border(1.dp, color.copy(alpha = .35f), MaterialTheme.shapes.large).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface) }
}

// ── Upgrade prompt (shown from anywhere when a limit is hit) ─────────────────

@HiltViewModel
class UpgradePromptViewModel @Inject constructor(guard: PlanGuard) : androidx.lifecycle.ViewModel() {
    val prompts = guard.prompts
}

@Composable
fun UpgradePromptHost(onOpenPlans: () -> Unit, vm: UpgradePromptViewModel = hiltViewModel()) {
    var shown by remember { mutableStateOf<LimitReachedException?>(null) }
    LaunchedEffect(Unit) { vm.prompts.collect { shown = it } }
    shown?.let { e -> UpgradeDialog(e, onOpen = { shown = null; onOpenPlans() }, onDismiss = { shown = null }) }
}

@Composable
fun UpgradeDialog(e: LimitReachedException, onOpen: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.WorkspacePremium, null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text("وصلت لحد خطة «${e.tier.labelAr}»") },
        text = {
            Text("خطة «${e.tier.labelAr}» فيها ${e.max} فقط (${e.kind.labelAr}). " +
                if (e.tier == PlanTier.FREE) "مع «تاجر» تخدم بلا حدود — وتقدر تجربها شهر بلاش." else "مع «أعمال» تخدم بلا حدود.")
        },
        confirmButton = { Button(onOpen) { Text("شوف الخطط") } },
        dismissButton = { TextButton(onDismiss) { Text("ماشي دروك") } },
    )
}

// ── Gentle nudge card for Home (admins) ──────────────────────────────────────

data class NudgeUi(val text: String, val action: String, val urgent: Boolean)

object NudgeText {
    fun of(ui: PlansUi): NudgeUi? {
        if (!ui.isAdmin) return null
        val p = ui.plan
        val days = p.daysLeft(ui.now)
        if (p.isTrialActive(ui.now) && days <= 7) return NudgeUi("باقي $days أيام من التجربة المجانية — اشترك باش ما تحبسش الخدمة", "اشترك", days <= 3)
        if (!p.trial && ui.current != PlanTier.FREE && days <= 5) return NudgeUi("اشتراكك يكمل بعد $days أيام", "جدّد", true)
        if (ui.current == PlanTier.BUSINESS) return null
        val n = com.jeeb.app.domain.model.PlanNudges.pick(ui.current, ui.usage) ?: return null
        val text = if (n.atLimit) "وصلت لحد ${n.kind.labelAr} في خطة «${ui.current.labelAr}» (${n.used} من ${n.max})"
        else "باقي لك واحد برك في ${n.kind.labelAr} (${n.used} من ${n.max})"
        val action = if (ui.current == PlanTier.FREE && ui.trialAvailable) "جرّب بلاش" else "رقّي الخطة"
        return NudgeUi(text, action, n.atLimit)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class PlanNudgeViewModel @Inject constructor(
    workspaces: WorkspaceRepository,
    plans: PlanRepository,
    guard: PlanGuard,
) : androidx.lifecycle.ViewModel() {
    val nudge: StateFlow<NudgeUi?> = workspaces.activeWorkspaceId.filterNotNull().flatMapLatest { ws ->
        combine(plans.plan(ws), plans.config, guard.usage(ws), workspaces.me(ws), plans.trialAvailable) { p, c, u, me, t ->
            NudgeText.of(PlansUi(false, ws, p, c, u, me?.role == Role.ADMIN, t))
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
}

@Composable
fun PlanNudgeCard(onOpenPlans: () -> Unit, modifier: Modifier = Modifier, vm: PlanNudgeViewModel = hiltViewModel()) {
    val n by vm.nudge.collectAsStateWithLifecycle()
    n?.let { NudgeCard(it, onOpenPlans, modifier) }
}

@Composable
fun NudgeCard(n: NudgeUi, onOpenPlans: () -> Unit, modifier: Modifier = Modifier) {
    val color = if (n.urgent) Jeeb.extras.warning else MaterialTheme.colorScheme.primary
    Row(
        modifier.fillMaxWidth().background(color.copy(alpha = .10f), MaterialTheme.shapes.large)
            .border(1.dp, color.copy(alpha = .35f), MaterialTheme.shapes.large).padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.WorkspacePremium, null, tint = color, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Text(n.text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        TextButton(onOpenPlans) { Text(n.action, fontWeight = FontWeight.Bold, color = color) }
    }
}
