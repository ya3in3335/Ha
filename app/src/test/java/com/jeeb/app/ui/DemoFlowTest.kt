package com.jeeb.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.compose.ui.test.SemanticsNodeInteractionCollection
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.performTextInput
import com.jeeb.app.MainActivity
import org.junit.Rule
import androidx.compose.ui.test.onFirst
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration

/**
 * Drives the real app (MainActivity + Hilt + real ViewModels) in demo mode, i.e. built without
 * google-services.json, the way a user would: demo sign-in → username → home → list → receive items.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
// No width qualifier: under Robolectric, setting the screen width makes any Material dialog never go idle.
@Config(sdk = [34], qualifiers = "ar-h860dp-xxhdpi")
class DemoFlowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun settle(ms: Long = 300) {
        repeat(4) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms / 4 + 1))
            compose.mainClock.advanceTimeBy(ms / 4 + 1)
            compose.waitForIdle()
        }
    }

    private fun all(text: String, substring: Boolean = false): SemanticsNodeInteractionCollection =
        compose.onAllNodes(hasText(text, substring = substring), useUnmergedTree = true)

    private fun waitFor(text: String, substring: Boolean = false) {
        repeat(40) { if (all(text, substring).fetchSemanticsNodes().isNotEmpty()) return; settle(250) }
        shot("demo_fail")
        throw AssertionError("Text never appeared: $text")
    }

    private fun tap(text: String) {
        // Items further down a list are only composed once scrolled into view.
        if (all(text).fetchSemanticsNodes().isEmpty()) runCatching { compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text)); settle() }
        waitFor(text)
        val node = compose.onAllNodesWithText(text)[0]
        runCatching { node.performScrollTo() }
        node.performClick()
        settle()
    }

    private fun shot(name: String) {
        val view = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnIdle { view.draw(Canvas(bmp)) }
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun demoFlowWorksEndToEnd() {
        settle()
        shot("demo_01_login")
        tap("دخول تجريبي")

        // Username step (validated locally in demo mode).
        waitFor("اختر اسم المستخدم")
        compose.onNode(hasSetTextAction()).performTextInput("yacin_shop")
        waitFor("الاسم متاح ✓")
        tap("تأكيد اسم المستخدم")

        // Home of the sample workspace.
        waitFor("محل المواد الغذائية", substring = true)
        waitFor("وضع العرض", substring = true)
        shot("demo_02_home")

        // The demo also shows an invitation from a delivery company above the lists: scroll past it.
        waitFor("توصيل الجزائر السريع")
        compose.onAllNodes(androidx.compose.ui.test.hasScrollAction()).onFirst()
            .performScrollToNode(androidx.compose.ui.test.hasText("قائمة مشتريات الغد"))
        settle()

        // Open the order document.
        tap("قائمة مشتريات الغد")
        waitFor("فرع المشروبات")
        waitFor("2 من 8")

        // Mark sugar as fully received → progress goes from 2/8 to 3/8.
        tap("سكر")
        tap("تم الإحضار")
        waitFor("3 من 8")

        // Partial receipt: 4 of 10 soft drinks → remaining 6 computed automatically.
        tap("مشروبات غازية")
        tap("استلام جزئي")
        compose.onAllNodes(hasSetTextAction())[0].performTextInput("4")
        settle()
        tap("حفظ")
        waitFor("وصل 4 من 10 · الباقي 6")
        shot("demo_03_list_after_receiving")
    }
}
