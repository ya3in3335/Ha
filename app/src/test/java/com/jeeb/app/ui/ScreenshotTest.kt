package com.jeeb.app.ui

import androidx.compose.foundation.layout.padding
import com.jeeb.app.domain.model.Role

import com.jeeb.app.domain.model.Membership

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.SavedStateHandle
import com.jeeb.app.data.prefs.ThemeMode
import com.jeeb.app.ui.screens.auth.LoginScreen
import com.jeeb.app.ui.screens.auth.LoginViewModel
import com.jeeb.app.ui.screens.auth.UsernameScreen
import com.jeeb.app.ui.screens.auth.UsernameViewModel
import com.jeeb.app.ui.screens.branches.BranchesScreen
import com.jeeb.app.ui.screens.branches.BranchesViewModel
import com.jeeb.app.ui.screens.home.HomeScreen
import com.jeeb.app.ui.screens.home.HomeViewModel
import com.jeeb.app.ui.screens.items.ItemEditorScreen
import com.jeeb.app.ui.screens.items.ItemEditorViewModel
import com.jeeb.app.ui.screens.lists.ListDetailsScreen
import com.jeeb.app.ui.screens.lists.ListDetailsViewModel
import com.jeeb.app.ui.screens.lists.ListsScreen
import com.jeeb.app.ui.screens.lists.ListsViewModel
import com.jeeb.app.ui.screens.team.InviteScreen
import com.jeeb.app.ui.screens.team.InviteViewModel
import com.jeeb.app.ui.screens.team.TeamScreen
import com.jeeb.app.ui.screens.team.TeamViewModel
import com.jeeb.app.ui.screens.workspace.JoinWorkspaceScreen
import com.jeeb.app.ui.screens.workspace.JoinWorkspaceViewModel
import com.jeeb.app.ui.theme.JeebTheme
import androidx.test.core.app.ApplicationProvider
import com.jeeb.app.data.prefs.SessionPreferences
import com.jeeb.app.domain.model.NotificationPrefs
import com.jeeb.app.domain.model.UserProfile
import com.jeeb.app.ui.screens.activity.ActivityScreen
import com.jeeb.app.ui.screens.activity.ActivityViewModel
import com.jeeb.app.ui.screens.lists.ListEditorScreen
import com.jeeb.app.ui.screens.lists.ListEditorViewModel
import com.jeeb.app.ui.screens.notifications.NotificationsScreen
import com.jeeb.app.ui.screens.notifications.NotificationsViewModel
import com.jeeb.app.ui.screens.profile.ProfileScreen
import com.jeeb.app.ui.screens.profile.ProfileViewModel
import com.jeeb.app.ui.screens.search.SearchScreen
import com.jeeb.app.ui.screens.search.SearchViewModel
import com.jeeb.app.ui.screens.settings.SettingsScreen
import com.jeeb.app.ui.screens.settings.SettingsViewModel
import com.jeeb.app.ui.screens.setup.FirebaseNotConfiguredScreen
import com.jeeb.app.ui.screens.workspace.CreateWorkspaceScreen
import com.jeeb.app.ui.screens.workspace.CreateWorkspaceViewModel
import com.jeeb.app.ui.screens.workspace.OnboardingScreen
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Renders the real screens (real ViewModels + fake repositories) in Arabic/RTL and saves PNGs to
 * app/build/screenshots — a visual check that layouts, numbering and RTL mirroring are right.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [34], qualifiers = "ar-w400dp-h860dp-xxhdpi")
class ScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun shot(name: String, mode: ThemeMode = ThemeMode.LIGHT, content: @Composable () -> Unit) {
        compose.setContent { JeebTheme(mode) { content() } }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1000)
        // Let coroutine delays on the main looper (e.g. search debounce) elapse, then settle.
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(500))
        compose.waitForIdle()
        // Software-draw the window (PixelCopy is not available under Robolectric).
        val view = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnIdle { view.draw(Canvas(bmp)) }
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val listState = SavedStateHandle(mapOf("ws" to "ws", "listId" to "L1"))

    private val updateInfo = com.jeeb.app.update.UpdateInfo(
        versionCode = 3, versionName = "1.2.0", apkUrl = "https://example.com/jeeb.apk",
        notes = listOf("تحسينات في سرعة المزامنة", "إصلاح مشاكل صغيرة"),
    )
    @Test fun forcedUpdate() = shot("22_forced_update") {
        com.jeeb.app.update.ForcedUpdateScreen(updateInfo, com.jeeb.app.update.DownloadPhase.Idle, {}, {}, currentVersion = "1.1.0")
    }
    @Test fun forcedUpdateDownloadingDark() = shot("23_forced_update_downloading_dark", ThemeMode.DARK) {
        com.jeeb.app.update.ForcedUpdateScreen(updateInfo, com.jeeb.app.update.DownloadPhase.Downloading(0.42f), {}, {}, currentVersion = "1.1.0")
    }
    @Test fun login() = shot("01_login") { LoginScreen(LoginViewModel(FakeAuth())) }
    @Test fun username() = shot("02_username") { UsernameScreen(UsernameViewModel(FakeAuth()).also { it.onInput("ahmed_store") }) }
    @Test fun join() = shot("03_join") {
        JoinWorkspaceScreen("AbCdEf0123456789_-xyzABCDEFGHIJK", {}, {}, JoinWorkspaceViewModel(FakeInvitations(), FakeWorkspaces()))
    }
    @Test fun home() = shot("04_home") {
        HomeScreen({ _, _ -> }, {}, {}, HomeViewModel(FakeWorkspaces(), FakeLists(), FakeItems(), FakeActivity(), FakeNotifications()))
    }
    @Test fun lists() = shot("05_lists") { ListsScreen({ _, _ -> }, {}, {}, ListsViewModel(FakeWorkspaces(), FakeLists(), FakeItems())) }
    @Test fun listDetails() = shot("06_list_details") {
        ListDetailsScreen("ws", "L1", {}, {}, {}, {}, ListDetailsViewModel(FakeLists(), FakeItems(), FakeBranches(), FakeWorkspaces(), listState))
    }
    @Test fun listDetailsDark() = shot("07_list_details_dark", ThemeMode.DARK) {
        ListDetailsScreen("ws", "L1", {}, {}, {}, {}, ListDetailsViewModel(FakeLists(), FakeItems(), FakeBranches(), FakeWorkspaces(), listState))
    }
    @Test fun itemEditor() = shot("08_add_item") {
        ItemEditorScreen("ws", "L1", null, null, {}, ItemEditorViewModel(FakeItems(), FakeBranches(), FakeLists(), listState).also { v ->
            listOf("سكر" to "2", "زيت زيتون" to "3", "ماء معدني" to "12").forEach { (n, q) -> v.updateRow(v.ui.value.rows.last().key) { it.copy(name = n, quantity = q) } }
        })
    }
    @Test fun branches() = shot("09_branches") { BranchesScreen(BranchesViewModel(FakeWorkspaces(), FakeBranches(), FakeItems(), fakeGuard())) }
    @Test fun team() = shot("10_team") { TeamScreen({}, {}, TeamViewModel(FakeWorkspaces(), fakeGuard())) }
    @Test fun invite() = shot("11_invite") { InviteScreen({}, InviteViewModel(FakeWorkspaces(), FakeInvitations(), fakeGuard())) }
    @Test fun memberView() = shot("12_list_details_member") {
        ListDetailsScreen("ws", "L1", {}, {}, {}, {}, ListDetailsViewModel(FakeLists(), FakeItems(), FakeBranches(), FakeWorkspaces("u2"), listState))
    }

    private val profile = UserProfile("u1", "a@x.com", "أحمد", null, "ahmed_store", NotificationPrefs())

    @Test fun onboarding() = shot("13_onboarding") { OnboardingScreen(profile, {}, {}) }
    @Test fun workspacePicker() = shot("24_workspace_picker") {
        OnboardingScreen(profile, {}, {}, listOf(Membership("ws", "محل المواد الغذائية", Role.ADMIN), Membership("ws2", "فرع الحي الجديد", Role.MEMBER)))
    }
    @Test fun itemEditorSingle() = shot("25_add_item_single") {
        ItemEditorScreen("ws", "L1", null, null, {}, ItemEditorViewModel(FakeItems(), FakeBranches(), FakeLists(), listState).also { it.setMode(com.jeeb.app.ui.screens.items.EntryMode.SINGLE) })
    }
    @Test fun plansFree() = shot("26_plans_free") {
        com.jeeb.app.ui.screens.plans.PlansScreen({}, com.jeeb.app.ui.screens.plans.PlansViewModel(FakeWorkspaces(), FakePlans(), fakeGuard(), com.jeeb.app.data.demo.DemoSupportRepository()))
    }
    @Test fun plansTrialDark() = shot("27_plans_trial_dark", ThemeMode.DARK) {
        val trial = com.jeeb.app.domain.model.WorkspacePlan(com.jeeb.app.domain.model.PlanTier.TRADER, System.currentTimeMillis() + 12 * 86_400_000L, trial = true, referralCode = "K7Q2MX")
        com.jeeb.app.ui.screens.plans.PlansScreen({}, com.jeeb.app.ui.screens.plans.PlansViewModel(FakeWorkspaces(), FakePlans(trial, trial = false), fakeGuard(), com.jeeb.app.data.demo.DemoSupportRepository()))
    }
    @Test fun supportChat() = shot("30_support_chat") {
        val now = System.currentTimeMillis()
        val req = com.jeeb.app.domain.model.ActivationRequest("ws", com.jeeb.app.domain.model.PlanTier.TRADER, com.jeeb.app.domain.model.BillingPeriod.YEAR, 1900)
        androidx.compose.material3.Scaffold(topBar = { com.jeeb.app.ui.components.JeebTopBar("الدعم", {}) }) { p ->
            com.jeeb.app.ui.screens.support.SupportContent(listOf(
                com.jeeb.app.domain.model.SupportMessage("1", true, "مرحبا بيك في دعم «جيب» 👋 اكتبلنا أي سؤال، ولا اطلب تفعيل خطة من صفحة الخطط.", now - 7_200_000),
                com.jeeb.app.domain.model.SupportMessage("2", false, com.jeeb.app.domain.model.Support.activationText("محل المواد الغذائية", req.tier, req.period, 1900, "ws"), now - 3_600_000, req),
                com.jeeb.app.domain.model.SupportMessage("3", true, "مرحبا! حوّل 1900 دج لـ BaridiMob وابعثلنا صورة الوصل هنا، ونفعّلولك في الحين.", now - 3_000_000),
                com.jeeb.app.domain.model.SupportMessage("4", false, "بعثت الوصل، يعطيك الصحة", now - 600_000),
                com.jeeb.app.domain.model.SupportMessage("5", true, "تفعّلت «تاجر» لعام كامل ✅ بالتوفيق!", now - 300_000),
            ), com.jeeb.app.ui.screens.support.SupportLocal(), androidx.compose.ui.Modifier.padding(p))
        }
    }
    // ── delivery companies ──
    private val deliveryPlan = com.jeeb.app.domain.model.WorkspacePlan(com.jeeb.app.domain.model.PlanTier.DELIVERY,
        System.currentTimeMillis() + 24 * 86_400_000L, kind = com.jeeb.app.domain.model.WorkspaceKind.DELIVERY)
    private val inactiveDelivery = com.jeeb.app.domain.model.WorkspacePlan(kind = com.jeeb.app.domain.model.WorkspaceKind.DELIVERY)
    private fun customersVm(plan: com.jeeb.app.domain.model.WorkspacePlan = deliveryPlan) =
        com.jeeb.app.ui.screens.delivery.CustomersViewModel(FakeWorkspaces(), FakePlans(plan), FakeCustomers())

    @Test fun deliveryHome() = shot("31_delivery_home") {
        com.jeeb.app.ui.screens.delivery.DeliveryHomeScreen({}, {}, {}, {}, {}, {}, customersVm())
    }
    @Test fun deliveryHomeInactive() = shot("32_delivery_home_inactive") {
        com.jeeb.app.ui.screens.delivery.DeliveryHomeScreen({}, {}, {}, {}, {}, {}, customersVm(inactiveDelivery))
    }
    @Test fun deliveryCustomers() = shot("33_delivery_customers") {
        com.jeeb.app.ui.screens.delivery.CustomersScreen({}, {}, {}, customersVm())
    }
    @Test fun deliveryCustomerEditor() = shot("34_delivery_customer_editor") {
        com.jeeb.app.ui.screens.delivery.CustomerEditorScreen("ws", null, {},
            com.jeeb.app.ui.screens.delivery.CustomerEditorViewModel(FakeCustomers()).also { vm ->
                vm.edit { it.copy(name = "مخبزة الأمل", phone = "0770 45 67 89", address = "بئر مراد رايس", notes = "الباب الخلفي") }
            })
    }
    @Test fun deliveryInvites() = shot("35_delivery_invites") {
        val ws = FakeWorkspaces().also {
            it.invites.value = listOf(com.jeeb.app.domain.model.WorkspaceInvite("d1", "توصيل الجزائر السريع",
                com.jeeb.app.domain.model.WorkspaceKind.DELIVERY, com.jeeb.app.domain.model.Role.MEMBER, "ahmed_store", System.currentTimeMillis()))
        }
        com.jeeb.app.ui.screens.delivery.InvitesScreen({}, {}, com.jeeb.app.ui.screens.delivery.InvitesViewModel(ws))
    }
    @Test fun deliveryCreate() = shot("37_create_delivery") {
        CreateWorkspaceScreen({}, {}, CreateWorkspaceViewModel(FakeWorkspaces()).also {
            it.name.value = "توصيل الجزائر السريع"; it.kind.value = com.jeeb.app.domain.model.WorkspaceKind.DELIVERY
        })
    }
    @Test fun deliveryPlans() = shot("38_delivery_plans") {
        com.jeeb.app.ui.screens.plans.PlansScreen({}, com.jeeb.app.ui.screens.plans.PlansViewModel(FakeWorkspaces(), FakePlans(inactiveDelivery), fakeGuard(), com.jeeb.app.data.demo.DemoSupportRepository()))
    }
    @Test fun teamPending() = shot("39_team_pending") {
        val ws = FakeWorkspaces().also {
            it.sent.value = listOf(com.jeeb.app.domain.model.WorkspaceInvite("ws", "x", com.jeeb.app.domain.model.WorkspaceKind.DELIVERY,
                com.jeeb.app.domain.model.Role.MEMBER, "ahmed_store", System.currentTimeMillis(), "u9", "samir_truck"))
        }
        TeamScreen({}, {}, TeamViewModel(ws, fakeGuard()))
    }

    @Test fun homeAppnovaBanner() = shot("41_home_appnova_banner") {
        HomeScreen({ _, _ -> }, {}, {}, HomeViewModel(FakeWorkspaces(), FakeLists(), FakeItems(), FakeActivity(), FakeNotifications()),
            promo = { com.jeeb.app.ui.screens.appnova.AppnovaBanner({}) })
    }
    private val appnova by lazy {
        com.jeeb.app.ui.screens.appnova.AppnovaContent.parse(
            java.io.File("src/main/assets/appnova/content.json").readText(), java.io.File("src/main/assets/appnova/apps.json").readText())
    }
    @Test fun appnovaPage() = shot("42_appnova_page") { com.jeeb.app.ui.screens.appnova.AppnovaContentView(appnova) {} }
    @Test fun appnovaPageDark() = shot("43_appnova_page_dark", ThemeMode.DARK) { com.jeeb.app.ui.screens.appnova.AppnovaContentView(appnova) {} }

    @Test fun homeNudge() = shot("29_home_nudge") {
        HomeScreen({ _, _ -> }, {}, {}, HomeViewModel(FakeWorkspaces(), FakeLists(), FakeItems(), FakeActivity(), FakeNotifications())) {
            com.jeeb.app.ui.screens.plans.NudgeCard(com.jeeb.app.ui.screens.plans.NudgeUi("باقي لك واحد برك في القوائم المفتوحة (4 من 5)", "جرّب بلاش", false), {})
        }
    }
    @Test fun createWorkspace() = shot("14_create_workspace") { CreateWorkspaceScreen({}, {}, CreateWorkspaceViewModel(FakeWorkspaces()).also { it.name.value = "محل المواد الغذائية" }) }
    @Test fun listEditor() = shot("15_list_editor") { ListEditorScreen("ws", "L1", {}, {}, ListEditorViewModel(FakeLists(), FakeBranches(), fakeGuard())) }
    @Test fun notifications() = shot("16_notifications") { NotificationsScreen({}, { _, _ -> }, NotificationsViewModel(FakeNotifications())) }
    @Test fun activity() = shot("17_activity") { ActivityScreen({}, ActivityViewModel(FakeWorkspaces(), FakeActivity())) }
    @Test fun search() = shot("18_search") {
        SearchScreen({}, { _, _ -> }, SearchViewModel(FakeWorkspaces(), FakeLists(), FakeItems(), FakeBranches()).also { it.setQuery("ماء") })
    }
    @Test fun profile() = shot("19_profile") { ProfileScreen({}, ProfileViewModel(FakeAuth(), FakeWorkspaces())) }
    @Test fun settings() = shot("20_settings") {
        SettingsScreen({}, {}, {}, {}, {}, {}, vm = SettingsViewModel(FakeAuth(), FakeWorkspaces(), SessionPreferences(ApplicationProvider.getApplicationContext()), FakeNotifications()))
    }
    @Test fun notConfigured() = shot("21_firebase_not_configured") { FirebaseNotConfiguredScreen() }
}
