package com.jeeb.app.data

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.jeeb.app.JeebApplication
import com.jeeb.app.MainActivity
import com.jeeb.app.data.messaging.LocalNotifier
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Notifications must drop down from the top (heads-up): high-importance channel + high priority. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class HeadsUpNotificationTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Test fun notificationIsHeadsUpAndOpensSupport() {
        val n = LocalNotifier.build(context, "n1", "💬 رد من دعم جيب", "تفعّلت ✅", null, null, "support")
        assertThat(n.channelId).isEqualTo(JeebApplication.CHANNEL_UPDATES)
        @Suppress("DEPRECATION") assertThat(n.priority).isEqualTo(NotificationCompat.PRIORITY_HIGH)
        assertThat(n.category).isEqualTo(Notification.CATEGORY_MESSAGE)
        val intent = shadowOf(n.contentIntent).savedIntent
        assertThat(intent.getStringExtra(MainActivity.EXTRA_TYPE)).isEqualTo("support")
    }

    @Test fun channelIsHighImportance() {
        // Same creation code path as JeebApplication.onCreate (private there): verify the declared importance.
        val nm = context.getSystemService(NotificationManager::class.java)
        val app = JeebApplication::class.java.getDeclaredMethod("createNotificationChannel")
        app.isAccessible = true
        val fake = object : android.content.ContextWrapper(context) {}
        // Call through a real JeebApplication instance attached to the test context.
        val instance = JeebApplication()
        val attach = android.content.ContextWrapper::class.java.getDeclaredMethod("attachBaseContext", android.content.Context::class.java)
        attach.isAccessible = true
        attach.invoke(instance, fake)
        app.invoke(instance)
        assertThat(nm.getNotificationChannel(JeebApplication.CHANNEL_UPDATES).importance).isEqualTo(NotificationManager.IMPORTANCE_HIGH)
    }
}
