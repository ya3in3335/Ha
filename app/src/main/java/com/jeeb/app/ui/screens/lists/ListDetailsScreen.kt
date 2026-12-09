package com.jeeb.app.ui.screens.lists

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import com.jeeb.app.ui.components.AnimatedCounter
import com.jeeb.app.ui.components.AuroraBlobs
import com.jeeb.app.ui.components.ConfettiBurst
import com.jeeb.app.ui.components.ModernCard
import com.jeeb.app.ui.components.ProgressRing
import com.jeeb.app.ui.components.enterRise
import com.jeeb.app.ui.screens.home.GradientFab
import com.jeeb.app.ui.theme.Jeeb
import com.jeeb.app.ui.theme.JeebAmber
import com.jeeb.app.ui.theme.NumberStyle
import com.jeeb.app.R
import com.jeeb.app.domain.model.Item
import com.jeeb.app.domain.model.ItemStatus
import com.jeeb.app.domain.model.ListStatus
import com.jeeb.app.domain.model.Permission
import com.jeeb.app.domain.model.Quantities
import com.jeeb.app.domain.model.Role
import com.jeeb.app.domain.usecase.BranchSection
import com.jeeb.app.domain.usecase.ShareListText
import com.jeeb.app.ui.components.ConfirmDialog
import com.jeeb.app.ui.components.EmptyState
import com.jeeb.app.ui.components.Fmt
import com.jeeb.app.ui.components.ItemStatusPill
import com.jeeb.app.ui.components.JeebTopBar
import com.jeeb.app.ui.components.ListStatusPill
import com.jeeb.app.ui.components.LoadingBox
import com.jeeb.app.ui.components.PriorityBadge
import com.jeeb.app.ui.components.itemStatusColors

private const val RULE = "━━━━━━━━━━━━━━━━━━"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListDetailsScreen(
    workspaceId: String,
    listId: String,
    onBack: () -> Unit,
    onAddItem: (String?) -> Unit,
    onEditItem: (String) -> Unit,
    onEditList: () -> Unit,
    vm: ListDetailsViewModel = hiltViewModel(),
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }

    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Item?>(null) }
    var partialFor by remember { mutableStateOf<Item?>(null) }
    var statusFor by remember { mutableStateOf<Item?>(null) }
    var moveFor by remember { mutableStateOf<Item?>(null) }
    var deleteItem by remember { mutableStateOf<Item?>(null) }

    if (!ui.loaded) { LoadingBox(); return }
    val list = ui.list
    if (list == null) {
        Scaffold(topBar = { JeebTopBar("", onBack = onBack) }) { p ->
            Box(Modifier.padding(p)) { EmptyState(Icons.Outlined.Inventory2, stringResource(R.string.list_not_found)) }
        }
        return
    }
    val me = ui.me
    val myUid = ui.myUid
    val isOwner = list.createdBy == myUid
    val canAdd = !list.archived && (me?.has(Permission.ADD_ITEMS) == true || isOwner)
    val canEditList = me?.has(Permission.EDIT_LISTS) == true || (isOwner && me?.has(Permission.CREATE_LISTS) == true)
    val canArchive = me?.has(Permission.EDIT_LISTS) == true
    val canDeleteList = me?.role == Role.ADMIN || isOwner
    fun canStatus(i: Item) = me?.has(Permission.UPDATE_STATUS) == true || me?.has(Permission.EDIT_ITEMS) == true || i.createdBy == myUid
    fun canEdit(i: Item) = me?.has(Permission.EDIT_ITEMS) == true || i.createdBy == myUid
    fun canDelete(i: Item) = me?.has(Permission.DELETE_ITEMS) == true || i.createdBy == myUid
    val creator = ui.members[list.createdBy]?.username
    val listState = rememberLazyListState()
    val fabExpanded by remember { derivedStateOf { listState.firstVisibleItemIndex == 0 } }

    // 🎉 Celebrate the moment the last item is brought (not when opening an already-finished list).
    var confetti by remember { mutableStateOf<Long?>(null) }
    var wasIncomplete by remember { mutableStateOf<Boolean?>(null) }
    val complete = ui.document.totalItems > 0 && ui.document.doneItems == ui.document.totalItems
    LaunchedEffect(complete) {
        if (complete && wasIncomplete == true) {
            confetti = System.currentTimeMillis()
            snackbar.showSnackbar(context.getString(R.string.list_complete_title))
        }
        wasIncomplete = !complete
    }

    Box(Modifier.fillMaxSize()) {
    Scaffold(
        topBar = {
            JeebTopBar(list.title, onBack = onBack, actions = {
                IconButton(onClick = {
                    val text = ShareListText.build(list, ui.document, creator)
                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
                }) { Icon(Icons.Outlined.Share, stringResource(R.string.share)) }
                if (canEditList || canArchive || canDeleteList) {
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, null) }
                        DropdownMenu(menu, { menu = false }) {
                            if (canEditList) {
                                DropdownMenuItem({ Text(stringResource(R.string.list_edit)) }, { menu = false; onEditList() }, leadingIcon = { Icon(Icons.Outlined.Edit, null) })
                                ListStatus.entries.filter { it != list.status }.forEach { s ->
                                    DropdownMenuItem({ Text("${stringResource(R.string.list_status)}: ${s.labelAr}") }, { menu = false; vm.setListStatus(s) }, leadingIcon = { Icon(Icons.Outlined.TaskAlt, null) })
                                }
                            }
                            if (canArchive) {
                                DropdownMenuItem(
                                    { Text(stringResource(if (list.archived) R.string.list_unarchive else R.string.list_archive)) },
                                    { menu = false; vm.setArchived(!list.archived) },
                                    leadingIcon = { Icon(if (list.archived) Icons.Outlined.Unarchive else Icons.Outlined.Archive, null) },
                                )
                            }
                            if (canDeleteList) {
                                DropdownMenuItem({ Text(stringResource(R.string.list_delete), color = MaterialTheme.colorScheme.error) }, { menu = false; confirmDelete = true }, leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null, tint = MaterialTheme.colorScheme.error) })
                            }
                        }
                    }
                }
            })
        },
        floatingActionButton = {
            if (canAdd) GradientFab(stringResource(R.string.list_add_item), fabExpanded) { onAddItem(null) }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { p ->
        LazyColumn(Modifier.padding(p), state = listState, contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 110.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            // ── document header (gradient hero with progress ring) ──
            item {
                val x = Jeeb.extras
                val shape = MaterialTheme.shapes.extraLarge
                Box(Modifier.fillMaxWidth().enterRise(0).shadow(16.dp, shape, ambientColor = x.shadow, spotColor = x.shadow).clip(shape).background(x.heroGradient)) {
                    AuroraBlobs(Modifier.matchParentSize())
                    Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            ListStatusPill(list.status)
                            Text(list.title, style = MaterialTheme.typography.headlineSmall, color = Color.White)
                            list.requiredDate?.let {
                                Text(stringResource(R.string.list_date, Fmt.date(it)) + "  ·  " + Fmt.dueLabel(it), color = Color.White.copy(alpha = .82f), style = MaterialTheme.typography.bodyMedium)
                            }
                            creator?.let { Text(stringResource(R.string.list_created_by, it), color = Color.White.copy(alpha = .82f), style = MaterialTheme.typography.bodyMedium) }
                            if (list.description.isNotBlank()) Text(list.description, style = MaterialTheme.typography.bodyMedium, color = Color.White)
                            if (list.archived) Text(stringResource(R.string.lists_archived), color = JeebAmber, style = MaterialTheme.typography.labelLarge)
                        }
                        if (ui.document.totalItems > 0) {
                            Spacer(Modifier.width(12.dp))
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                ProgressRing(ui.document.progress, size = 96.dp, stroke = 9.dp, trackColor = Color.White.copy(alpha = .16f)) {
                                    AnimatedCounter((ui.document.progress * 100).toInt(), NumberStyle.copy(fontSize = 22.sp), Color.White, suffix = "%")
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(stringResource(R.string.list_progress, ui.document.doneItems, ui.document.totalItems), style = MaterialTheme.typography.labelLarge, color = Color.White)
                            }
                        }
                    }
                }
            }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ItemFilter.entries.forEach { f ->
                        FilterChip(ui.filter == f, { vm.setFilter(f) }, label = {
                            Text(when (f) { ItemFilter.ALL -> "الكل"; ItemFilter.REMAINING -> "المتبقية"; ItemFilter.DONE -> "تمت"; ItemFilter.URGENT -> "عاجلة" })
                        })
                    }
                }
            }
            item { Text(RULE, color = MaterialTheme.colorScheme.outline, maxLines = 1, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center) }

            if (ui.document.sections.all { it.items.isEmpty() }) {
                item { EmptyState(Icons.Outlined.Inventory2, stringResource(R.string.list_empty_items)) }
            }
            itemsIndexed(ui.document.sections, key = { _, it -> "s_" + it.branchId }) { idx, section ->
                SectionCard(
                    modifier = Modifier.enterRise(2 + idx).animateItem(),
                    section = section,
                    canAdd = canAdd,
                    onAdd = { onAddItem(section.branchId.ifEmpty { null }) },
                    onItem = { selected = it },
                    onQuickDone = { if (canStatus(it)) { if (it.status == ItemStatus.RECEIVED) vm.setStatus(it, ItemStatus.NOT_ORDERED) else vm.markReceived(it) } },
                    canQuick = ::canStatus,
                )
            }
            item { Text(RULE, color = MaterialTheme.colorScheme.outline, maxLines = 1, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center) }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.list_total_items, ui.document.totalItems), style = MaterialTheme.typography.titleMedium)
                    if (list.notes.isNotBlank()) {
                        Text(stringResource(R.string.list_notes_header), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                        Text(list.notes, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
    }

    ConfettiBurst(confetti)
    }

    // ── item actions sheet ──
    selected?.let { item ->
        ModalBottomSheet(onDismissRequest = { selected = null }) {
            Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(item.name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    PriorityBadge(item.priority)
                    Spacer(Modifier.width(6.dp))
                    ItemStatusPill(item.status, short = false)
                }
                Text(stringResource(R.string.item_required, "${Quantities.format(item.quantity)} ${item.unit}"))
                if (item.receivedQuantity > 0) {
                    Text(stringResource(R.string.item_received_qty, Quantities.format(item.receivedQuantity)))
                    Text(stringResource(R.string.item_remaining, Quantities.format(item.remainingQuantity)), fontWeight = FontWeight.SemiBold)
                }
                if (item.description.isNotBlank()) Text(item.description, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (item.notes.isNotBlank()) Text("📝 " + item.notes, color = MaterialTheme.colorScheme.onSurfaceVariant)
                (item.statusUpdatedBy ?: item.updatedBy)?.let { uid ->
                    val who = ui.members[uid]?.username ?: stringResource(R.string.unknown_user)
                    Text(stringResource(R.string.item_updated_by, who, Fmt.relative(item.statusUpdatedAt ?: item.updatedAt)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                if (canStatus(item)) {
                    SheetAction(Icons.Outlined.CheckCircle, stringResource(R.string.item_mark_received)) { vm.markReceived(item); selected = null }
                    SheetAction(Icons.Outlined.Inventory2, stringResource(R.string.item_partial)) { partialFor = item; selected = null }
                    SheetAction(Icons.Outlined.Tune, stringResource(R.string.item_change_status)) { statusFor = item; selected = null }
                }
                if (canEdit(item)) {
                    SheetAction(Icons.AutoMirrored.Outlined.DriveFileMove, stringResource(R.string.item_move)) { moveFor = item; selected = null }
                    SheetAction(Icons.Outlined.Edit, stringResource(R.string.edit)) { selected = null; onEditItem(item.id) }
                }
                if (canDelete(item)) {
                    SheetAction(Icons.Outlined.DeleteOutline, stringResource(R.string.delete), destructive = true) { deleteItem = item; selected = null }
                }
            }
        }
    }

    partialFor?.let { item -> PartialDialog(item, onDismiss = { partialFor = null }, onSave = { vm.setReceived(item, it) }) }

    statusFor?.let { item ->
        AlertDialog(
            onDismissRequest = { statusFor = null },
            title = { Text(stringResource(R.string.item_change_status)) },
            text = {
                Column {
                    ItemStatus.entries.forEach { s ->
                        ListItem(
                            headlineContent = { Text(s.labelAr) },
                            leadingContent = { Icon(if (s == item.status) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked, null) },
                            modifier = Modifier.clickable { vm.setStatus(item, s); statusFor = null },
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { statusFor = null }) { Text(stringResource(R.string.close)) } },
        )
    }

    moveFor?.let { item ->
        AlertDialog(
            onDismissRequest = { moveFor = null },
            title = { Text(stringResource(R.string.item_move)) },
            text = {
                Column {
                    ui.branches.forEach { b ->
                        ListItem(
                            headlineContent = { Text(b.name) },
                            leadingContent = { Icon(if (b.id == item.branchId) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked, null) },
                            modifier = Modifier.clickable { vm.move(item, b.id); moveFor = null },
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { moveFor = null }) { Text(stringResource(R.string.close)) } },
        )
    }

    deleteItem?.let { item ->
        ConfirmDialog(stringResource(R.string.delete_confirm_title), "«${item.name}» — " + stringResource(R.string.delete_confirm_body), stringResource(R.string.delete), { vm.deleteItem(item) }, { deleteItem = null })
    }
    if (confirmDelete) {
        ConfirmDialog(stringResource(R.string.list_delete), stringResource(R.string.delete_confirm_body), stringResource(R.string.delete), { vm.deleteList(onBack) }, { confirmDelete = false })
    }
}

@Composable
private fun SectionCard(
    section: BranchSection,
    canAdd: Boolean,
    onAdd: () -> Unit,
    onItem: (Item) -> Unit,
    onQuickDone: (Item) -> Unit,
    canQuick: (Item) -> Boolean,
    modifier: Modifier = Modifier,
) {
    ModernCard(modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().animateContentSize()) {
            // "01 - فرع المشروبات"
            Row(
                Modifier.fillMaxWidth()
                    .background(Brush.horizontalGradient(listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.primaryContainer.copy(alpha = .35f))))
                    .padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(34.dp).background(Jeeb.extras.accentGradient, RoundedCornerShape(11.dp)), contentAlignment = Alignment.Center) {
                    Text("%02d".format(java.util.Locale.US, section.number), color = Color.White, style = MaterialTheme.typography.labelLarge)
                }
                Spacer(Modifier.width(12.dp))
                Text(section.branchName, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.weight(1f))
                Text("${section.doneCount}/${section.items.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                if (canAdd) IconButton(onClick = onAdd) { Icon(Icons.Default.Add, stringResource(R.string.list_add_item), tint = MaterialTheme.colorScheme.onPrimaryContainer) }
            }
            if (section.items.isEmpty()) {
                Text("—", Modifier.fillMaxWidth().padding(16.dp), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                return@Column
            }
            // table header
            // Same column weights as ItemRow, so the header lines up on every screen width.
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp)) {
                Text(stringResource(R.string.list_col_item), Modifier.weight(COL_NAME + 0.1f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.list_col_qty), Modifier.weight(COL_QTY), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                Text(stringResource(R.string.list_col_status), Modifier.weight(COL_STATUS), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            section.items.forEachIndexed { idx, item ->
                ItemRow(item, onClick = { onItem(item) }, onQuickDone = { onQuickDone(item) }, quickEnabled = canQuick(item))
                if (idx < section.items.lastIndex) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}

// Proportional table columns (item / quantity / status): no mid-word breaks on narrow phones or large fonts.
private const val COL_NAME = 1.5f
private const val COL_QTY = 1f
private const val COL_STATUS = 1.1f

@Composable
private fun ItemRow(item: Item, onClick: () -> Unit, onQuickDone: () -> Unit, quickEnabled: Boolean) {
    val closed = item.status.isClosed
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 4.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onQuickDone, enabled = quickEnabled) {
            val (_, fg) = itemStatusColors(item.status)
            val done = item.status == ItemStatus.RECEIVED
            // The check "pops" in with a bouncy spring when an item is marked as brought.
            AnimatedContent(
                done,
                transitionSpec = {
                    (scaleIn(spring(dampingRatio = 0.45f, stiffness = 500f), initialScale = 0.3f) + fadeIn(tween(120)))
                        .togetherWith(scaleOut(tween(120), targetScale = 0.6f) + fadeOut(tween(120)))
                },
                label = "check",
            ) { isDone ->
                if (isDone) Box(Modifier.size(26.dp).background(Jeeb.extras.accentGradient, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Check, stringResource(R.string.item_mark_received), tint = Color.White, modifier = Modifier.size(17.dp))
                } else Icon(Icons.Outlined.RadioButtonUnchecked, stringResource(R.string.item_mark_received), tint = fg)
            }
        }
        Column(Modifier.weight(COL_NAME)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    item.name, style = MaterialTheme.typography.bodyLarge,
                    color = if (closed) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    textDecoration = if (item.status == ItemStatus.CANCELLED) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (item.pendingSync) Icon(Icons.Outlined.CloudUpload, stringResource(R.string.sync_pending_item), Modifier.padding(start = 4.dp).size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            PriorityBadge(item.priority)
            if (item.status == ItemStatus.PARTIAL) {
                Text(
                    stringResource(R.string.item_partial_line, Quantities.format(item.receivedQuantity), Quantities.format(item.quantity), Quantities.format(item.remainingQuantity)),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary,
                )
            }
        }
        Text("${Quantities.format(item.quantity)} ${item.unit}", Modifier.weight(COL_QTY).padding(horizontal = 2.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
        Box(Modifier.weight(COL_STATUS), contentAlignment = Alignment.Center) { ItemStatusPill(item.status) }
    }
}

@Composable
private fun SheetAction(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, destructive: Boolean = false, onClick: () -> Unit) {
    val color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = color)
        Spacer(Modifier.width(16.dp))
        Text(text, color = color, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun PartialDialog(item: Item, onDismiss: () -> Unit, onSave: (Double) -> Unit) {
    var text by remember { mutableStateOf(if (item.receivedQuantity > 0) Quantities.format(item.receivedQuantity) else "") }
    val value = text.replace(',', '.').replace('٫', '.').toDoubleOrNull()
    val valid = value != null && value >= 0 && value <= item.quantity
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.item_partial) + " — " + item.name) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.item_required, "${Quantities.format(item.quantity)} ${item.unit}"))
                OutlinedTextField(
                    text, { text = it.take(10) },
                    label = { Text(stringResource(R.string.item_received_label)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true, isError = text.isNotEmpty() && !valid,
                )
                if (valid) Text(
                    stringResource(R.string.item_remaining, Quantities.format(Quantities.remaining(item.quantity, value!!))) + " ${item.unit}",
                    fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary,
                )
            }
        },
        confirmButton = { TextButton(enabled = valid, onClick = { onSave(value!!); onDismiss() }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
