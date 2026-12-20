package com.jeeb.app.ui.screens.team

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jeeb.app.R
import com.jeeb.app.domain.model.Invitation
import com.jeeb.app.domain.model.Member
import com.jeeb.app.domain.model.Permission
import com.jeeb.app.domain.model.Role
import com.jeeb.app.ui.components.Avatar
import com.jeeb.app.ui.components.ConfirmDialog
import com.jeeb.app.ui.components.Fmt
import com.jeeb.app.ui.components.JeebTopBar
import com.jeeb.app.ui.components.LoadingBox
import com.jeeb.app.ui.components.LoadingButton
import com.jeeb.app.ui.components.Pill
import com.jeeb.app.ui.components.SectionHeader

@Composable
fun TeamScreen(onInvite: () -> Unit, onActivity: () -> Unit, vm: TeamViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
    var editing by remember { mutableStateOf<Member?>(null) }
    var removing by remember { mutableStateOf<Member?>(null) }
    var renaming by remember { mutableStateOf(false) }
    var invitingByName by remember { mutableStateOf(false) }
    val pending by vm.pending.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.invited.collect { invitingByName = false } }
    if (!ui.loaded) { LoadingBox(); return }
    val isAdmin = ui.me?.role == Role.ADMIN

    Scaffold(
        topBar = {
            JeebTopBar(stringResource(R.string.team_title), subtitle = ui.workspaceName, actions = {
                if (isAdmin) IconButton(onClick = { renaming = true }) { Icon(Icons.Outlined.Edit, stringResource(R.string.workspace_rename)) }
                if (ui.me?.has(Permission.VIEW_ACTIVITY) == true) IconButton(onClick = onActivity) { Icon(Icons.Outlined.History, stringResource(R.string.nav_activity)) }
            })
        },
        floatingActionButton = {
            if (isAdmin) ExtendedFloatingActionButton(onClick = { invitingByName = true }, icon = { Icon(Icons.Outlined.PersonAdd, null) }, text = { Text(stringResource(R.string.team_invite)) })
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { p ->
        LazyColumn(Modifier.padding(p), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (pending.isNotEmpty()) {
                item { com.jeeb.app.ui.components.SectionHeader("دعوات بانتظار الرد") }
                items(pending, key = { "inv_" + it.inviteeUid }) { inv ->
                    Card(shape = MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Avatar(inv.inviteeUsername, null, 40)
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text("@${inv.inviteeUsername.orEmpty()}", style = MaterialTheme.typography.titleSmall)
                                Text("لم يرد بعد • ${inv.role.labelAr}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(onClick = { vm.cancelInvite(inv.inviteeUid) }) { Text("إلغاء") }
                        }
                    }
                }
                item { com.jeeb.app.ui.components.SectionHeader("الأعضاء") }
            }
            items(ui.members, key = { it.uid }) { m ->
                val isMe = m.uid == ui.me?.uid
                Card(
                    onClick = { if (isAdmin && !isMe) editing = m },
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(m.displayName ?: m.username, m.photoUrl, 44)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text("@${m.username} " + if (isMe) stringResource(R.string.team_you) else "", style = MaterialTheme.typography.titleSmall)
                            m.displayName?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            if (m.role != Role.ADMIN) Text(
                                m.permissions.joinToString(" · ") { it.labelAr }.ifEmpty { "مشاهدة فقط" },
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2,
                            )
                        }
                        Pill(
                            m.role.labelAr,
                            if (m.role == Role.ADMIN) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            if (m.role == Role.ADMIN) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

    editing?.let { m ->
        MemberDialog(m, onDismiss = { editing = null }, onSave = { r, perms -> vm.updateMember(m.uid, r, perms) }, onRemove = { editing = null; removing = m })
    }
    removing?.let { m ->
        ConfirmDialog(stringResource(R.string.team_remove), stringResource(R.string.team_remove_confirm, m.username), stringResource(R.string.team_remove), { vm.remove(m.uid) }, { removing = null })
    }
    if (invitingByName) {
        val inviting by vm.inviting.collectAsStateWithLifecycle()
        InviteByUsernameDialog(inviting, onInvite = vm::inviteByUsername, onLink = { invitingByName = false; onInvite() }, onDismiss = { invitingByName = false })
    }
    if (renaming) {
        var name by remember { mutableStateOf(ui.workspaceName) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text(stringResource(R.string.workspace_rename)) },
            text = { OutlinedTextField(name, { name = it.take(60) }, singleLine = true, label = { Text(stringResource(R.string.workspace_name)) }) },
            confirmButton = { TextButton(enabled = name.trim().length >= 2, onClick = { vm.rename(name); renaming = false }) { Text(stringResource(R.string.save)) } },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun PermissionEditor(role: Role, onRole: (Role) -> Unit, perms: Set<Permission>, onToggle: (Permission) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.team_role), style = MaterialTheme.typography.titleSmall)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            Role.entries.forEachIndexed { i, r ->
                SegmentedButton(selected = role == r, onClick = { onRole(r) }, shape = SegmentedButtonDefaults.itemShape(i, Role.entries.size)) { Text(r.labelAr) }
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.team_permissions), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
        if (role == Role.ADMIN) {
            Text(stringResource(R.string.team_admin_all), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        } else Permission.entries.forEach { p ->
            Row(Modifier.fillMaxWidth().clickable { onToggle(p) }, verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = p in perms, onCheckedChange = { onToggle(p) })
                Text(p.labelAr, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun MemberDialog(m: Member, onDismiss: () -> Unit, onSave: (Role, Set<Permission>) -> Unit, onRemove: () -> Unit) {
    var role by remember { mutableStateOf(m.role) }
    var perms by remember { mutableStateOf(m.permissions) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.team_edit_member, m.username)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                PermissionEditor(role, { role = it }, perms) { p -> perms = if (p in perms) perms - p else perms + p }
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                TextButton(onClick = onRemove) { Text(stringResource(R.string.team_remove), color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(role, perms); onDismiss() }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

private fun copy(context: Context, text: String) {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("invite", text))
}

private fun shareWhatsApp(context: Context, text: String) {
    val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text).setPackage("com.whatsapp")
    try { context.startActivity(intent) } catch (e: Exception) {
        // WhatsApp not installed → fall back to wa.me / generic share sheet
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/?text=" + Uri.encode(text)))) }
            .onFailure { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InviteScreen(onBack: () -> Unit, vm: InviteViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val invites by vm.invitationsList.collectAsStateWithLifecycle()
    val isAdmin by vm.isAdmin.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val copiedMsg = stringResource(R.string.copied)
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
    var revoking by remember { mutableStateOf<Invitation?>(null) }

    Scaffold(topBar = { JeebTopBar(stringResource(R.string.invite_title), onBack = onBack) }, snackbarHost = { SnackbarHost(snackbar) }) { p ->
        if (isAdmin == false) {
            Text(stringResource(R.string.no_permission), Modifier.padding(p).padding(24.dp))
            return@Scaffold
        }
        LazyColumn(Modifier.padding(p), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Card(shape = MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        PermissionEditor(ui.role, { r -> vm.update { it.copy(role = r) } }, ui.permissions, vm::togglePermission)
                        Text(stringResource(R.string.invite_expiry), style = MaterialTheme.typography.titleSmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(24 to R.string.hours_24, 24 * 7 to R.string.days_7, 24 * 30 to R.string.days_30, null to R.string.invite_never_expires).forEach { (h, label) ->
                                FilterChip(ui.expiresInHours == h, { vm.update { it.copy(expiresInHours = h) } }, label = { Text(stringResource(label)) })
                            }
                        }
                        Text(stringResource(R.string.invite_max_uses), style = MaterialTheme.typography.titleSmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(1, 5, 20, null).forEach { n ->
                                FilterChip(ui.maxUses == n, { vm.update { it.copy(maxUses = n) } }, label = { Text(n?.toString() ?: stringResource(R.string.invite_unlimited)) })
                            }
                        }
                        LoadingButton(stringResource(R.string.invite_create), ui.creating, vm::create, Modifier.fillMaxWidth())
                    }
                }
            }
            ui.created?.let { c ->
                item {
                    val shareText = stringResource(R.string.invite_share_text, ui.workspaceName, c.link)
                    Card(shape = MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(stringResource(R.string.invite_created), style = MaterialTheme.typography.titleMedium)
                            Text(c.link, style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr))
                            Text(stringResource(R.string.invite_once_warning), style = MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { copy(context, c.link) }) {
                                    Icon(Icons.Outlined.ContentCopy, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.copy))
                                }
                                Button(onClick = { shareWhatsApp(context, shareText) }) {
                                    Icon(Icons.Outlined.Share, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.invite_share_whatsapp))
                                }
                            }
                            LaunchedEffect(c.inviteId) { copy(context, c.link); snackbar.showSnackbar(copiedMsg) }
                        }
                    }
                }
            }
            item { SectionHeader(stringResource(R.string.invites_title)) }
            if (invites.isEmpty()) item { Text(stringResource(R.string.invites_empty), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(invites, key = { it.id }) { inv -> InvitationRow(inv, onRevoke = { revoking = inv }, onRegenerate = { vm.regenerate(inv) }) }
        }
    }
    revoking?.let { inv ->
        ConfirmDialog(stringResource(R.string.invite_revoke), "…${inv.tokenHint.orEmpty()}", stringResource(R.string.invite_revoke), { vm.revoke(inv) }, { revoking = null })
    }
}

@Composable
private fun InvitationRow(inv: Invitation, onRevoke: () -> Unit, onRegenerate: () -> Unit) {
    val now = System.currentTimeMillis()
    val (label, active) = when {
        inv.status == "revoked" -> stringResource(R.string.invite_status_revoked) to false
        inv.expiresAt != null && inv.expiresAt <= now -> stringResource(R.string.invite_status_expired) to false
        !inv.isUsable(now) -> stringResource(R.string.invite_status_exhausted) to false
        else -> stringResource(R.string.invite_status_active) to true
    }
    Card(shape = MaterialTheme.shapes.medium, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("…${inv.tokenHint.orEmpty()} · ${inv.role.labelAr}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Pill(label, if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurface)
            }
            Text(stringResource(R.string.invite_uses, inv.usedCount, inv.maxUses?.toString() ?: "∞"), style = MaterialTheme.typography.bodySmall)
            Text(inv.expiresAt?.let { stringResource(R.string.invite_expires, Fmt.dateTime(it)) } ?: stringResource(R.string.invite_never_expires), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            inv.createdByUsername?.let { Text("@$it · " + (inv.createdAt?.let(Fmt::relative) ?: ""), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            Row {
                if (active) TextButton(onClick = onRevoke) { Text(stringResource(R.string.invite_revoke), color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onRegenerate) { Text(stringResource(R.string.invite_regenerate)) }
            }
        }
    }
}

/** Invite by username only: the person gets the invitation in their app and accepts or declines. */
@Composable
fun InviteByUsernameDialog(inviting: Boolean, onInvite: (String, Role) -> Unit, onLink: () -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var role by remember { mutableStateOf(Role.MEMBER) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("دعوة باسم المستخدم") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("اكتب اسم المستخدم كما يظهر في حسابه. تصله الدعوة داخل التطبيق ويقبل أو يرفض.", style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    name, { name = it.trim().take(21) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    label = { Text("اسم المستخدم") }, prefix = { Text("@") },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Role.entries.forEach { r ->
                        androidx.compose.material3.FilterChip(selected = role == r, onClick = { role = r }, label = { Text(r.labelAr) })
                    }
                }
                TextButton(onClick = onLink) { Text("أو أرسل رابط دعوة بدلاً من ذلك") }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && !inviting, onClick = { onInvite(name, role) }) { Text(if (inviting) "جارٍ الإرسال…" else "إرسال الدعوة") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
