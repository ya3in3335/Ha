package com.jeeb.app.ui.screens.settings

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ExitToApp
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.AddBusiness
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.GroupAdd
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material.icons.outlined.SupportAgent
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.clickable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.jeeb.app.BuildConfig
import com.jeeb.app.R
import com.jeeb.app.data.prefs.SessionPreferences
import com.jeeb.app.data.prefs.ThemeMode
import com.jeeb.app.domain.model.Member
import com.jeeb.app.domain.model.NotificationPrefs
import com.jeeb.app.domain.model.Permission
import com.jeeb.app.domain.model.Role
import com.jeeb.app.domain.repository.AuthRepository
import com.jeeb.app.domain.repository.AuthState
import com.jeeb.app.domain.repository.WorkspaceRepository
import com.jeeb.app.ui.components.BaseViewModel
import com.jeeb.app.ui.components.ConfirmDialog
import com.jeeb.app.ui.components.JeebTopBar
import com.jeeb.app.ui.components.SectionHeader
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val workspaces: WorkspaceRepository,
    private val prefs: SessionPreferences,
    private val notifications: com.jeeb.app.domain.repository.NotificationRepository,
) : BaseViewModel() {
    val theme: StateFlow<ThemeMode> = prefs.themeMode.stateIn(viewModelScope, SharingStarted.Eagerly, ThemeMode.SYSTEM)
    val notifPrefs: StateFlow<NotificationPrefs> = auth.authState.map { (it as? AuthState.Ready)?.profile?.notificationPrefs ?: NotificationPrefs() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), NotificationPrefs())
    val me: StateFlow<Member?> = workspaces.activeWorkspaceId.filterNotNull().flatMapLatest { workspaces.me(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun setTheme(m: ThemeMode) = viewModelScope.launch { prefs.setThemeMode(m) }
    fun setPrefs(p: NotificationPrefs) = launchSafely { auth.updateNotificationPrefs(p) }
    fun leave() = launchSafely { workspaces.leaveWorkspace(workspaces.activeWorkspaceId.filterNotNull().first()) }
    fun signOut() = launchSafely { auth.signOut() }

    /** Server test: leave the app after tapping, the notification should drop down in a few seconds. */
    fun testPush(onResult: (String) -> Unit) = launchSafely {
        message("اخرج من التطبيق الآن… سيصلك إشعار من الخادم خلال 6 ثوانٍ")
        val r = notifications.testPush(6)
        message(r)
        onResult(r)
    }
}

@Composable
fun SettingsScreen(
    onProfile: () -> Unit,
    onNotifications: () -> Unit,
    onActivity: () -> Unit,
    onInvites: () -> Unit,
    onJoin: () -> Unit,
    onCreateWorkspace: () -> Unit,
    onPlans: () -> Unit = {},
    onSupport: () -> Unit = {},
    vm: SettingsViewModel = hiltViewModel(),
) {
    val theme by vm.theme.collectAsStateWithLifecycle()
    val prefs by vm.notifPrefs.collectAsStateWithLifecycle()
    val me by vm.me.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
    var confirmLeave by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    Scaffold(topBar = { JeebTopBar(stringResource(R.string.settings_title)) }, snackbarHost = { SnackbarHost(snackbar) }) { p ->
        LazyColumn(Modifier.padding(p), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 32.dp)) {
            item {
                Group {
                    Nav(Icons.Outlined.WorkspacePremium, "الخطط والاشتراك", onPlans)
                    Nav(Icons.Outlined.SupportAgent, "الدعم والمساعدة", onSupport)
                    Nav(Icons.Outlined.Person, stringResource(R.string.profile_title), onProfile)
                    Nav(Icons.Outlined.Notifications, stringResource(R.string.notifications_title), onNotifications)
                    if (me?.has(Permission.VIEW_ACTIVITY) == true) Nav(Icons.Outlined.History, stringResource(R.string.activity_title), onActivity)
                    if (me?.role == Role.ADMIN) Nav(Icons.Outlined.Link, stringResource(R.string.invites_title), onInvites)
                }
            }
            item { SectionHeader(stringResource(R.string.settings_theme)) }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(ThemeMode.SYSTEM to R.string.theme_system, ThemeMode.LIGHT to R.string.theme_light, ThemeMode.DARK to R.string.theme_dark).forEach { (m, l) ->
                        FilterChip(theme == m, { vm.setTheme(m) }, label = { Text(stringResource(l)) })
                    }
                }
            }
            item { SectionHeader(stringResource(R.string.settings_notifications)) }
            item {
                Group {
                    Toggle(stringResource(R.string.notif_enabled), prefs.enabled) { v ->
                        if (v && Build.VERSION.SDK_INT >= 33) permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        vm.setPrefs(prefs.copy(enabled = v))
                    }
                    if (prefs.enabled) {
                        Toggle(stringResource(R.string.notif_listCreated), prefs.listCreated) { vm.setPrefs(prefs.copy(listCreated = it)) }
                        Toggle(stringResource(R.string.notif_itemAdded), prefs.itemAdded) { vm.setPrefs(prefs.copy(itemAdded = it)) }
                        Toggle(stringResource(R.string.notif_listUpdated), prefs.listUpdated) { vm.setPrefs(prefs.copy(listUpdated = it)) }
                        Toggle(stringResource(R.string.notif_listCompleted), prefs.listCompleted) { vm.setPrefs(prefs.copy(listCompleted = it)) }
                        Toggle(stringResource(R.string.notif_itemStatusChanged), prefs.itemStatusChanged) { vm.setPrefs(prefs.copy(itemStatusChanged = it)) }
                        Toggle(stringResource(R.string.notif_inviteAccepted), prefs.inviteAccepted) { vm.setPrefs(prefs.copy(inviteAccepted = it)) }
                        Toggle(stringResource(R.string.notif_inviteRevoked), prefs.inviteRevoked) { vm.setPrefs(prefs.copy(inviteRevoked = it)) }
                        Nav(Icons.Outlined.NotificationsActive, "جرّب إشعار (يهبط من الفوق)", onClick = {
                            if (Build.VERSION.SDK_INT >= 33) permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            com.jeeb.app.data.messaging.LocalNotifier(context).show(
                                "test_" + System.currentTimeMillis(), "جيب 👋", "هكذا تظهر الإشعارات: من فوق الشاشة، بالصوت والاهتزاز.", null, null,
                            )
                        })
                        Nav(Icons.Outlined.NotificationsActive, "جرّب إشعاراً من الخادم (والتطبيق مغلق)", onClick = {
                            if (Build.VERSION.SDK_INT >= 33) permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            vm.testPush { r ->
                                // A failure is also shown as a notification, in case the app is in the background.
                                if (r.startsWith("✘") || r.startsWith("خطأ") || r.startsWith("تعذّر") || r.startsWith("لا يوجد") || r.startsWith("الخادم"))
                                    com.jeeb.app.data.messaging.LocalNotifier(context).show("pushtest_" + System.currentTimeMillis(), "اختبار الإشعارات", r, null, null)
                            }
                        })
                        Nav(Icons.Outlined.Tune, "إعدادات الإشعارات في الهاتف", onClick = {
                            // Some phones (e.g. Xiaomi) keep "floating / pop-up" notifications off until the user allows them here.
                            runCatching {
                                context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName))
                            }
                        })
                    }
                }
            }
            item { SectionHeader(stringResource(R.string.settings_workspace)) }
            item {
                Group {
                    Nav(Icons.Outlined.AddBusiness, stringResource(R.string.workspace_new), onCreateWorkspace)
                    Nav(Icons.Outlined.GroupAdd, stringResource(R.string.workspace_join), onJoin)
                    Nav(Icons.AutoMirrored.Outlined.ExitToApp, stringResource(R.string.workspace_leave), { confirmLeave = true }, destructive = true)
                }
            }
            item { SectionHeader(stringResource(R.string.settings_about)) }
            item {
                Group {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.app_name)) },
                        supportingContent = { Text(stringResource(R.string.settings_version, BuildConfig.VERSION_NAME)) },
                        leadingContent = { Icon(Icons.Outlined.Info, null) },
                        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
                    )
                    HorizontalDivider()
                    Nav(Icons.AutoMirrored.Outlined.Logout, stringResource(R.string.sign_out), vm::signOut, destructive = true)
                }
            }
        }
    }
    if (confirmLeave) ConfirmDialog(stringResource(R.string.workspace_leave), stringResource(R.string.workspace_leave_confirm), stringResource(R.string.workspace_leave), vm::leave, { confirmLeave = false })
}

@Composable
private fun Group(content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp), shape = MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column { content() }
    }
}

@Composable
private fun Nav(icon: ImageVector, text: String, onClick: () -> Unit, destructive: Boolean = false) {
    val color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    ListItem(
        headlineContent = { Text(text, color = color) },
        leadingContent = { Icon(icon, null, tint = color) },
        modifier = Modifier.clickable(onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
    )
}

@Composable
private fun Toggle(text: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(text) },
        trailingContent = { Switch(checked, onChange) },
        modifier = Modifier.clickable { onChange(!checked) },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
    )
}
