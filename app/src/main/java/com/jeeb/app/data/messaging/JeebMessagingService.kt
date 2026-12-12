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

    /** Called for messages received while the app is in the foreground. */
    override fun onMessageReceived(message: RemoteMessage) {
        val title = message.notification?.title ?: return
        val body = message.notification?.body.orEmpty()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            android.os.Build.VERSION.SDK_INT >= 33
        ) return

        val id = message.messageId ?: System.currentTimeMillis().toString()
        val n = LocalNotifier.build(this, id, title, body, message.data["workspaceId"], message.data["listId"], message.data["type"])
        NotificationManagerCompat.from(this).notify(id.hashCode(), n)
    }
}
