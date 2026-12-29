package com.jeeb.app.ui.screens.delivery

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Directions
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.LocalShipping
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.MarkEmailUnread
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jeeb.app.domain.model.Customer
import com.jeeb.app.domain.model.CustomerDraft
import com.jeeb.app.domain.model.WorkspaceInvite
import com.jeeb.app.domain.model.WorkspaceKind
import com.jeeb.app.ui.components.ConfirmDialog
import com.jeeb.app.ui.components.EmptyState
import com.jeeb.app.ui.components.JeebTopBar
import com.jeeb.app.ui.components.LoadingBox
import com.jeeb.app.ui.components.LoadingButton
import com.jeeb.app.ui.components.SectionHeader
import com.jeeb.app.ui.theme.Jeeb
import kotlinx.coroutines.launch

// ── invitations by username ──────────────────────────────────────────────────

/** "You were invited" cards with accept / decline (home screens and the start screen). Hidden when empty. */
@Composable
fun InvitesCard(modifier: Modifier = Modifier, onAccepted: () -> Unit = {}, vm: InvitesViewModel = hiltViewModel()) {
    val invites by vm.invites.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.accepted.collect { onAccepted() } }
    AnimatedVisibility(invites.isNotEmpty(), modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            invites.forEach { InviteRow(it, busy == it.workspaceId, { vm.accept(it) }, { vm.decline(it) }) }
        }
    }
}

@Composable
fun InviteRow(i: WorkspaceInvite, busy: Boolean, onAccept: () -> Unit, onDecline: () -> Unit) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.MarkEmailUnread, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Text("دعوة للانضمام", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
            Text(i.workspaceName.ifBlank { "—" }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                buildString {
                    append(if (i.kind == WorkspaceKind.DELIVERY) "شركة توصيل" else "محل")
                    i.invitedByUsername?.let { append(" • من \u2066@").append(it).append("\u2069") }
                    append(" • الدور: ").append(i.role.labelAr)
                },
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LoadingButton("قبول", busy, onAccept, Modifier.weight(1f))
                OutlinedButton(onClick = onDecline, enabled = !busy, modifier = Modifier.weight(1f).height(54.dp), shape = MaterialTheme.shapes.medium) { Text("رفض") }
            }
        }
    }
}

@Composable
fun InvitesScreen(onBack: () -> Unit, onAccepted: () -> Unit, vm: InvitesViewModel = hiltViewModel()) {
    val invites by vm.invites.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
    Scaffold(topBar = { JeebTopBar("الدعوات", onBack = onBack) }, snackbarHost = { SnackbarHost(snackbar) }) { p ->
        if (invites.isEmpty()) EmptyState(Icons.Outlined.MarkEmailUnread, "لا توجد دعوات حالياً.\nعندما يدعوك مدير شركة باسم المستخدم تظهر الدعوة هنا.", Modifier.padding(p))
        else Column(Modifier.padding(p).padding(16.dp)) { InvitesCard(onAccepted = onAccepted, vm = vm) }
    }
}

// ── delivery home ────────────────────────────────────────────────────────────

@Composable
fun DeliveryHomeScreen(
    onCustomers: () -> Unit,
    onMap: () -> Unit,
    onNewCustomer: () -> Unit,
    onTeam: () -> Unit,
    onActivate: () -> Unit,
    onOpenCustomer: (String) -> Unit,
    vm: CustomersViewModel = hiltViewModel(),
    /** Invitations waiting for an answer, supplied by the root (keeps this screen testable without Hilt). */
    invites: (@Composable () -> Unit)? = null,
    /** Appnova banner (workspaces not activated as paid), supplied by the root. */
    promo: (@Composable () -> Unit)? = null,
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    if (ui.loading) { LoadingBox(); return }
    val x = Jeeb.extras
    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        promo?.invoke()
        // Header
        Box(
            Modifier.fillMaxWidth().background(x.accentGradient, RoundedCornerShape(28.dp)).padding(20.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.LocalShipping, null, tint = Color.White, modifier = Modifier.size(26.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("شركة توصيل", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelLarge)
                }
                Text(ui.workspaceName.ifBlank { "—" }, color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(
                    if (ui.active) "الحساب مفعّل • ${ui.plan.daysLeft()} يوم متبقٍ" else "الحساب غير مفعّل بعد",
                    color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        invites?.invoke()
        if (!ui.active) ActivationCard(ui.isAdmin, onActivate)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("الزبائن", ui.customers.size.toString(), Icons.Outlined.Storefront, Modifier.weight(1f), onCustomers)
            StatTile("على الخريطة", ui.located.toString(), Icons.Outlined.Place, Modifier.weight(1f), onMap)
            StatTile("السائقون", ui.members.size.toString(), Icons.Outlined.People, Modifier.weight(1f), onTeam)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = onNewCustomer, enabled = ui.active, modifier = Modifier.weight(1f).height(54.dp), shape = MaterialTheme.shapes.medium) {
                Icon(Icons.Outlined.Add, null); Spacer(Modifier.width(6.dp)); Text("زبون جديد")
            }
            FilledTonalButton(onClick = onMap, modifier = Modifier.weight(1f).height(54.dp), shape = MaterialTheme.shapes.medium) {
                Icon(Icons.Outlined.Map, null); Spacer(Modifier.width(6.dp)); Text("الخريطة")
            }
        }
        SectionHeader("آخر الزبائن", action = { TextButton(onClick = onCustomers) { Text("الكل") } })
        val recent = ui.customers.sortedByDescending { it.updatedAt ?: 0 }.take(5)
        if (recent.isEmpty()) {
            Text(
                if (ui.active) "لا يوجد زبائن بعد. أضف أول زبون مع رقمه وموقعه بالضبط." else "بعد تفعيل الحساب يسجّل السائقون الزبائن الأوفياء هنا.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        recent.forEach { CustomerCard(it, canDelete = false, onClick = { onOpenCustomer(it.id) }) }
        Spacer(Modifier.height(90.dp))
    }
}

@Composable
fun ActivationCard(isAdmin: Boolean, onActivate: () -> Unit) {
    Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Lock, null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
                Spacer(Modifier.width(8.dp))
                Text("فعّل حساب الشركة", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            Text(
                if (isAdmin) "تسجيل الزبائن والخريطة يعملان بعد تفعيل اشتراك «شركة توصيل». اطلب التفعيل وراسلنا، ونفعّله لك في دقائق."
                else "حساب الشركة غير مفعّل بعد. اطلب من مدير الشركة تفعيله لتسجيل الزبائن.",
                style = MaterialTheme.typography.bodyMedium,
            )
            if (isAdmin) Button(onClick = onActivate, shape = MaterialTheme.shapes.medium) { Text("اطلب التفعيل") }
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    Card(
        onClick = onClick, modifier = modifier, shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, Jeeb.extras.cardBorder),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

// ── customers list ───────────────────────────────────────────────────────────

@Composable
fun CustomersScreen(
    onAdd: () -> Unit,
    onEdit: (String) -> Unit,
    onActivate: () -> Unit,
    vm: CustomersViewModel = hiltViewModel(),
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val list by vm.filtered.collectAsStateWithLifecycle()
    val q by vm.query.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var confirm by remember { mutableStateOf<Customer?>(null) }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
    Scaffold(
        topBar = { JeebTopBar("الزبائن", subtitle = "${ui.customers.size} زبون • ${ui.located} على الخريطة") },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            if (ui.active) ExtendedFloatingActionButton(onClick = onAdd, icon = { Icon(Icons.Outlined.Add, null) }, text = { Text("زبون جديد") })
        },
    ) { p ->
        if (ui.loading) { LoadingBox(Modifier.padding(p)); return@Scaffold }
        LazyColumn(Modifier.padding(p), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 110.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!ui.active) item { ActivationCard(ui.isAdmin, onActivate) }
            item {
                OutlinedTextField(
                    q, { vm.query.value = it }, Modifier.fillMaxWidth(), singleLine = true,
                    leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    placeholder = { Text("ابحث بالاسم أو الهاتف أو العنوان") },
                    shape = RoundedCornerShape(18.dp),
                )
            }
            if (list.isEmpty()) item {
                EmptyState(Icons.Outlined.Storefront, if (q.isBlank()) "لا يوجد زبائن بعد" else "لا نتائج لـ «$q»")
            }
            items(list, key = { it.id }) { c ->
                CustomerCard(c, ui.canDelete(c), onClick = { onEdit(c.id) }, onEdit = { onEdit(c.id) }, onDelete = { confirm = c })
            }
        }
    }
    confirm?.let { c ->
        ConfirmDialog(title = "حذف الزبون", body = "حذف «${c.name}» من قائمة الشركة؟", confirmText = "حذف",
            onConfirm = { vm.delete(c) }, onDismiss = { confirm = null })
    }
}

@Composable
fun CustomerCard(c: Customer, canDelete: Boolean, onClick: () -> Unit, onEdit: (() -> Unit)? = null, onDelete: (() -> Unit)? = null) {
    val context = LocalContext.current
    Card(
        onClick = onClick, shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, Jeeb.extras.cardBorder),
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(42.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Text(c.name.take(1), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(c.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (c.address.isNotBlank()) Text(c.address, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (!c.hasLocation) {
                    Text("بلا موقع", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                }
            }
            if (c.notes.isNotBlank()) Text("📝 ${c.notes}", style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (c.phone.isNotBlank()) FilledTonalButton(onClick = { DeliveryIntents.call(context, c.phone) }, contentPadding = PaddingValues(horizontal = 12.dp)) {
                    Icon(Icons.Outlined.Call, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp))
                    // Phone numbers always read left-to-right, even inside Arabic text.
                    Text(c.phone, maxLines = 1, style = androidx.compose.material3.LocalTextStyle.current.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr))
                }
                if (c.hasLocation) FilledTonalIconButton(onClick = { DeliveryIntents.navigate(context, c) }) { Icon(Icons.Outlined.Directions, "الطريق") }
                IconButton(onClick = { DeliveryIntents.share(context, c) }) { Icon(Icons.Outlined.Share, "مشاركة") }
                Spacer(Modifier.weight(1f))
                if (onEdit != null) IconButton(onClick = onEdit) { Icon(Icons.Outlined.Edit, "تعديل") }
                if (onDelete != null && canDelete) IconButton(onClick = onDelete) { Icon(Icons.Outlined.DeleteOutline, "حذف", tint = MaterialTheme.colorScheme.error) }
            }
            c.createdByUsername?.let {
                Text("أضافه \u2066@$it\u2069", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

// ── customer editor + location picker ────────────────────────────────────────

@Composable
fun CustomerEditorScreen(workspaceId: String, customerId: String?, onDone: () -> Unit, vm: CustomerEditorViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var picking by remember { mutableStateOf(false) }
    LaunchedEffect(workspaceId, customerId) { vm.load(workspaceId, customerId) }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
    LaunchedEffect(Unit) { vm.saved.collect { onDone() } }
    Scaffold(
        topBar = { JeebTopBar(if (customerId == null) "زبون جديد" else "تعديل الزبون", onBack = onDone) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { p ->
        Column(
            Modifier.padding(p).verticalScroll(rememberScrollState()).padding(18.dp).imePadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(ui.name, { v -> vm.edit { it.copy(name = v.take(CustomerDraft.MAX_NAME)) } }, Modifier.fillMaxWidth(),
                label = { Text("اسم الزبون / المحل *") }, singleLine = true)
            OutlinedTextField(ui.phone, { v -> vm.edit { it.copy(phone = v.take(CustomerDraft.MAX_PHONE)) } }, Modifier.fillMaxWidth(),
                label = { Text("رقم الهاتف") }, singleLine = true,
                textStyle = androidx.compose.material3.LocalTextStyle.current.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                leadingIcon = { Icon(Icons.Outlined.Call, null) })
            OutlinedTextField(ui.address, { v -> vm.edit { it.copy(address = v.take(CustomerDraft.MAX_ADDRESS)) } }, Modifier.fillMaxWidth(),
                label = { Text("العنوان") }, leadingIcon = { Icon(Icons.Outlined.Place, null) })
            OutlinedTextField(ui.notes, { v -> vm.edit { it.copy(notes = v.take(CustomerDraft.MAX_NOTES)) } }, Modifier.fillMaxWidth(),
                label = { Text("ملاحظات (وقت الاستلام، الباب، …)") }, minLines = 2)

            SectionHeader("الموقع بالضبط")
            if (ui.lat != null && ui.lng != null) {
                Card(shape = RoundedCornerShape(22.dp)) {
                    Box(Modifier.fillMaxWidth().height(190.dp)) {
                        val point = Geo(ui.lat!!, ui.lng!!)
                        val pin = MaterialTheme.colorScheme.error.toArgb()
                        var handle by remember { mutableStateOf<MapHandle?>(null) }
                        JeebMap(Modifier.fillMaxSize(), start = point, startZoom = 17.0, startTilt = 50.0, interactive = false, onReady = { handle = it })
                        LaunchedEffect(handle, point) { handle?.let { it.setPin(point, pin); it.moveTo(point, 17.0, animate = false, tilt = 50.0) } }
                    }
                }
                Text("%.5f , %.5f".format(java.util.Locale.US, ui.lat, ui.lng), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilledTonalButton(onClick = { picking = true }) { Icon(Icons.Outlined.Edit, null); Spacer(Modifier.width(6.dp)); Text("تغيير الموقع") }
                    TextButton(onClick = { vm.setLocation(null, null) }) { Text("إزالة") }
                }
            } else {
                OutlinedButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth().height(54.dp), shape = MaterialTheme.shapes.medium) {
                    Icon(Icons.Outlined.Place, null); Spacer(Modifier.width(6.dp)); Text("حدّد الموقع على الخريطة")
                }
                Text("نصيحة: وأنت عند الزبون اضغط «موقعي الحالي» فيتسجّل مكانه بالضبط.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(8.dp))
            LoadingButton("حفظ", ui.saving, vm::save, Modifier.fillMaxWidth(), enabled = ui.name.isNotBlank())
        }
    }
    if (picking) {
        LocationPickerDialog(
            initial = ui.lat?.let { Geo(it, ui.lng!!) },
            onDismiss = { picking = false },
            onPicked = { g -> vm.setLocation(g.latitude, g.longitude); picking = false },
        )
    }
}

/** Full-screen map: move it under the pin (or jump to "my location"), then confirm. */
@Composable
fun LocationPickerDialog(initial: Geo?, onDismiss: () -> Unit, onPicked: (Geo) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var map by remember { mutableStateOf<MapHandle?>(null) }
    var threeD by remember { mutableStateOf(false) }
    var locating by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    fun goToMe() {
        locating = true; error = null
        scope.launch {
            val g = currentLocation(context)
            locating = false
            if (g == null) error = "تعذّر تحديد موقعك. شغّل الـ GPS وحاول مرة أخرى"
            else map?.let { it.showMe(g); it.moveTo(g, 18.0) }
        }
    }
    val askPermission = rememberLocationPermission { granted -> if (granted) goToMe() else error = "اسمح للتطبيق بالوصول للموقع" }
    LaunchedEffect(map) { if (map != null && initial == null && hasLocationPermission(context)) goToMe() }

    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize()) {
            JeebMap(
                Modifier.fillMaxSize(), start = initial ?: DefaultCenter, startZoom = if (initial != null) 18.0 else 12.0,
                onReady = { map = it },
            )
            Box(Modifier.align(Alignment.Center)) { CenterPin() }
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalIconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, "إغلاق") }
                Spacer(Modifier.width(8.dp))
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f), shadowElevation = 3.dp) {
                    Text("حرّك الخريطة حتى يكون الدبوس فوق مكان الزبون", Modifier.padding(horizontal = 12.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall)
                }
            }
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.End,
            ) {
                ViewModeButton(threeD) { threeD = !threeD; map?.set3d(threeD) }
                error?.let {
                    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                        Text(it, Modifier.padding(10.dp), color = MaterialTheme.colorScheme.onErrorContainer)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilledTonalButton(onClick = askPermission, enabled = !locating, modifier = Modifier.weight(1f).height(54.dp), shape = MaterialTheme.shapes.medium) {
                        Icon(Icons.Outlined.MyLocation, null); Spacer(Modifier.width(6.dp)); Text(if (locating) "جارٍ التحديد…" else "موقعي الحالي")
                    }
                    Button(
                        onClick = { map?.let { onPicked(it.center) } }, enabled = map != null,
                        modifier = Modifier.weight(1f).height(54.dp), shape = MaterialTheme.shapes.medium,
                    ) { Text("تأكيد الموقع") }
                }
            }
        }
    }
}

/** Round button that switches the map between the flat view and 3D (tilted, buildings standing). */
@Composable
fun ViewModeButton(threeD: Boolean, onClick: () -> Unit) {
    SmallFloatingActionButton(
        onClick = onClick,
        containerColor = if (threeD) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
        contentColor = if (threeD) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
    ) {
        Text(if (threeD) "2D" else "3D", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
    }
}

// ── map of every customer ────────────────────────────────────────────────────

@Composable
fun DeliveryMapScreen(onEdit: (String) -> Unit, focusId: String? = null, vm: CustomersViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf<Customer?>(null) }
    var map by remember { mutableStateOf<MapHandle?>(null) }
    var fitted by remember { mutableStateOf(false) }
    var threeD by remember { mutableStateOf(true) }
    val pin = MaterialTheme.colorScheme.primary.toArgb()
    val askPermission = rememberLocationPermission { granted ->
        if (granted) scope.launch { currentLocation(context)?.let { g -> map?.let { it.showMe(g); it.moveTo(g, 16.5) } } }
    }
    // pins follow the list and the selection
    LaunchedEffect(map, ui.customers, selected?.id) {
        val m = map ?: return@LaunchedEffect
        m.onPinTap = { id -> selected = ui.customers.firstOrNull { it.id == id } }
        m.setCustomers(ui.customers, selected?.id, pin)
        if (!fitted && ui.customers.any { it.hasLocation }) {
            fitted = true
            val focus = ui.customers.firstOrNull { it.id == focusId && it.hasLocation }
            if (focus != null) { selected = focus; m.moveTo(Geo(focus.lat!!, focus.lng!!), 17.0, animate = false, tilt = if (threeD) TILT_3D else 0.0) }
            else { m.fit(ui.customers); if (threeD) m.set3d(true) }
        }
    }
    // a tapped pin glides to the middle
    LaunchedEffect(selected?.id) {
        val c = selected ?: return@LaunchedEffect
        if (c.hasLocation) map?.moveTo(Geo(c.lat!!, c.lng!!), maxOf(16.5, map?.map?.cameraPosition?.zoom ?: 0.0))
    }
    Box(Modifier.fillMaxSize()) {
        JeebMap(Modifier.fillMaxSize(), startTilt = 0.0, onReady = { map = it })
        Surface(
            Modifier.statusBarsPadding().padding(14.dp).align(Alignment.TopStart),
            shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f), shadowElevation = 4.dp,
        ) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Map, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text("خريطة الزبائن", style = MaterialTheme.typography.titleMedium)
                    Text("${ui.located} من ${ui.customers.size} زبون على الخريطة", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(14.dp), horizontalAlignment = Alignment.End) {
            ViewModeButton(threeD) { threeD = !threeD; map?.set3d(threeD) }
            Spacer(Modifier.height(10.dp))
            SmallFloatingActionButton(onClick = askPermission) { Icon(Icons.Outlined.MyLocation, "موقعي") }
            Spacer(Modifier.height(10.dp))
            selected?.let { c ->
                Box(Modifier.fillMaxWidth()) {
                    CustomerCard(c, canDelete = false, onClick = { onEdit(c.id) }, onEdit = { onEdit(c.id) })
                    IconButton(onClick = { selected = null }, modifier = Modifier.align(Alignment.TopEnd)) { Icon(Icons.Outlined.Close, "إغلاق") }
                }
            }
            if (ui.customers.isNotEmpty() && ui.located == 0 && selected == null) {
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
                    Text("لم يُحدَّد موقع أي زبون بعد. افتح الزبون واضغط «حدّد الموقع».", Modifier.padding(12.dp))
                }
            }
        }
    }
}
