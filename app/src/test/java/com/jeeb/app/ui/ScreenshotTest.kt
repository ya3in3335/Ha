package com.jeeb.app.ui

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
        // Software-draw the window (PixelCopy is not available under Robolectric).
        val view = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnIdle { view.draw(Canvas(bmp)) }
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val listState = SavedStateHandle(mapOf("ws" to "ws", "listId" to "L1"))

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
        ItemEditorScreen("ws", "L1", null, null, {}, ItemEditorViewModel(FakeItems(), FakeBranches(), FakeLists(), listState))
    }
    @Test fun branches() = shot("09_branches") { BranchesScreen(BranchesViewModel(FakeWorkspaces(), FakeBranches(), FakeItems())) }
    @Test fun team() = shot("10_team") { TeamScreen({}, {}, TeamViewModel(FakeWorkspaces())) }
    @Test fun invite() = shot("11_invite") { InviteScreen({}, InviteViewModel(FakeWorkspaces(), FakeInvitations())) }
    @Test fun memberView() = shot("12_list_details_member") {
        ListDetailsScreen("ws", "L1", {}, {}, {}, {}, ListDetailsViewModel(FakeLists(), FakeItems(), FakeBranches(), FakeWorkspaces("u2"), listState))
    }
}
