package com.jeeb.app.data.messaging

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.jeeb.app.JeebApplication
import com.jeeb.app.MainActivity
import com.jeeb.app.R
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Shows a system notification that drops down from the top of the screen (heads-up, like messaging
 * apps): high-importance channel + high priority, sound and vibration, app icon, expandable text.
 */
@Singleton
class LocalNotifier @Inject constructor(@ApplicationContext private val context: Context) {
    fun show(id: String, title: String, body: String, workspaceId: String?, listId: String?, type: String? = null) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        if (!firstTime(id)) return // already shown by a push message
        runCatching { NotificationManagerCompat.from(context).notify(id, NOTIFY_ID, build(context, id, title, body, workspaceId, listId, type)) }
    }

    companion object {
        private const val GROUP = "jeeb_group"
        /** Shown as (tag = notification id, NOTIFY_ID): the same pair Android uses for a push (tag from the server). */
        const val NOTIFY_ID = 0
        private val shown = java.util.LinkedHashSet<String>()

        /**
         * The same notification can come twice: from the push server and from the in-app listener.
         * Returns false the second time (per process), so it drops down only once.
         */
        @Synchronized fun firstTime(id: String): Boolean {
            if (!shown.add(id)) return false
            if (shown.size > 200) shown.remove(shown.first())
            return true
        }

        fun build(context: Context, id: String, title: String, body: String, workspaceId: String?, listId: String?, type: String?): android.app.Notification {
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(MainActivity.EXTRA_WORKSPACE_ID, workspaceId)
                putExtra(MainActivity.EXTRA_LIST_ID, listId)
                putExtra(MainActivity.EXTRA_TYPE, type)
            }
            val pending = PendingIntent.getActivity(context, id.hashCode(), intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val large = runCatching { BitmapFactory.decodeResource(context.resources, R.mipmap.ic_launcher) }.getOrNull()
            return NotificationCompat.Builder(context, JeebApplication.CHANNEL_UPDATES)
                .setSmallIcon(R.drawable.ic_notification)
                .apply { if (large != null) setLargeIcon(large) }
                .setColor(0xFF1D3FBF.toInt())
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)          // heads-up on Android 7 and older
                .setCategory(if (type == "support") NotificationCompat.CATEGORY_MESSAGE else NotificationCompat.CATEGORY_SOCIAL)
                .setDefaults(NotificationCompat.DEFAULT_ALL)
                .setOnlyAlertOnce(true)                                 // same id again → no second sound
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setGroup(GROUP)
                .setWhen(System.currentTimeMillis()).setShowWhen(true)
                .setAutoCancel(true)
                .setContentIntent(pending)
                .build()
        }
    }
}
