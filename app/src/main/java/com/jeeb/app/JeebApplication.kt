package com.jeeb.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.google.firebase.FirebaseApp
import com.jeeb.app.data.sync.WorkspaceSyncManager
import com.jeeb.app.di.AppCheckInstaller
import dagger.Lazy
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class JeebApplication : Application(), Configuration.Provider {

    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var syncManager: Lazy<WorkspaceSyncManager>

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    val firebaseReady: Boolean by lazy { FirebaseApp.getApps(this).isNotEmpty() }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        if (!firebaseReady) return // google-services.json missing → app shows setup screen
        AppCheckInstaller.install()
        syncManager.get().start()
    }

    /**
     * High-importance channel: notifications drop down from the top of the screen (heads-up), with sound
     * and vibration. A channel's importance can't be raised once created, so the old default-importance
     * channel is replaced by a new id.
     */
    private fun createNotificationChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.deleteNotificationChannel(OLD_CHANNEL)
        val channel = NotificationChannel(CHANNEL_UPDATES, getString(R.string.channel_updates), NotificationManager.IMPORTANCE_HIGH).apply {
            description = getString(R.string.channel_updates_desc)
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 180, 90, 180)
            enableLights(true)
            lightColor = 0xFF1D3FBF.toInt()
            setShowBadge(true)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PRIVATE
        }
        nm.createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_UPDATES = "jeeb_alerts"
        private const val OLD_CHANNEL = "jeeb_updates"
    }
}
