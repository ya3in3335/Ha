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

    private fun createNotificationChannel() {
        val channel = NotificationChannel(CHANNEL_UPDATES, getString(R.string.channel_updates), NotificationManager.IMPORTANCE_DEFAULT)
            .apply { description = getString(R.string.channel_updates_desc) }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    companion object { const val CHANNEL_UPDATES = "jeeb_updates" }
}
