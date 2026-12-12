package com.jeeb.app.data.messaging

import android.Manifest
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.jeeb.app.JeebApplication
import com.jeeb.app.MainActivity
import com.jeeb.app.R
import com.jeeb.app.di.ApplicationScope
import com.jeeb.app.domain.repository.NotificationRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class JeebMessagingService : FirebaseMessagingService() {

    @Inject lateinit var notifications: NotificationRepository
    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override fun onNewToken(token: String) {
        scope.launch { runCatching { notifications.registerToken(token) } }
    }

    /**
     * Push messages from the Jeeb server are data-only, so this runs even when the app is closed or in
     * the background, and the notification drops down from the top (heads-up) exactly like in-app ones.
     * The id is the notification document's id, so the in-app listener never shows it a second time.
     */
    override fun onMessageReceived(message: RemoteMessage) {
        val data = message.data
        val title = data["title"] ?: message.notification?.title ?: return
        val body = data["body"] ?: message.notification?.body.orEmpty()
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val id = data["id"] ?: message.messageId ?: System.currentTimeMillis().toString()
        if (!LocalNotifier.firstTime(id)) return
        val n = LocalNotifier.build(this, id, title, body, data["workspaceId"], data["listId"], data["type"])
        runCatching { NotificationManagerCompat.from(this).notify(id, LocalNotifier.NOTIFY_ID, n) }
    }
}
