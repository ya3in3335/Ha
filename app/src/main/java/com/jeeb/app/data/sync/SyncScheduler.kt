package com.jeeb.app.data.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SyncScheduler @Inject constructor(@ApplicationContext private val context: Context) {
    private val wm get() = WorkManager.getInstance(context)

    // Field-injected (unit tests build this class by hand and only use WorkManager).
    @Inject lateinit var processor: javax.inject.Provider<OutboxProcessor>
    @Inject lateinit var connectivity: ConnectivityObserver
    @Inject @com.jeeb.app.di.ApplicationScope lateinit var scope: kotlinx.coroutines.CoroutineScope

    /**
     * Sends queued changes RIGHT NOW when online (so the other members' notifications go out within a
     * second or two), and also through WorkManager, which retries later if this attempt can't finish.
     */
    fun schedule() {
        if (::processor.isInitialized && ::connectivity.isInitialized && ::scope.isInitialized && connectivity.isOnline()) {
            scope.launch { runCatching { processor.get().processAll() } }
        }
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
            .build()
        wm.enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    val running: Flow<Boolean> = wm.getWorkInfosForUniqueWorkFlow(WORK_NAME)
        .map { infos -> infos.any { it.state == WorkInfo.State.RUNNING } }

    companion object { const val WORK_NAME = "jeeb_outbox_sync" }
}
