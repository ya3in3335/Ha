package com.jeeb.app.data.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

@HiltWorker
class SyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val processor: OutboxProcessor,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = when (processor.processAll()) {
        OutboxProcessor.Outcome.DONE -> Result.success()
        OutboxProcessor.Outcome.RETRY -> if (runAttemptCount < 20) Result.retry() else Result.failure()
    }
}
