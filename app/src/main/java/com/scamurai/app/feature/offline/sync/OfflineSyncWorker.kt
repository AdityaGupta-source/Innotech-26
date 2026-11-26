package com.scamurai.app.feature.offline.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.scamurai.app.feature.offline.data.OfflineShieldRepository
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Runs the Offline Shield delta sync.
 *
 * - Every 4 hours while the phone has internet (periodic work).
 * - If 4 hours pass while offline, Android runs the overdue sync as soon as the network is back,
 *   because the work requires a connection.
 * - On app launch, a catch-up sync is queued if the last successful sync is older than 4 hours.
 */
class OfflineSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val repository = OfflineShieldRepository(applicationContext)
        if (!repository.isOfflineCapabilityEnabled()) return Result.success()
        val outcome = withContext(Dispatchers.IO) { PackSync(applicationContext).run() }
        // Retry with backoff on network/server errors; the saved data is never touched on failure.
        return if (outcome.success) Result.success() else if (runAttemptCount < 3) Result.retry() else Result.failure()
    }

    companion object {
        const val SYNC_INTERVAL_HOURS = 4L
        private const val PERIODIC_WORK = "scamurai_offline_shield_sync"
        private const val CATCH_UP_WORK = "scamurai_offline_shield_catch_up"

        private val networkRequired = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        fun schedulePeriodicSync(context: Context) {
            val request = PeriodicWorkRequestBuilder<OfflineSyncWorker>(SYNC_INTERVAL_HOURS, TimeUnit.HOURS)
                .setConstraints(networkRequired)
                .build()
            // UPDATE keeps the existing schedule's timing but applies the new interval/constraints.
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC_WORK, ExistingPeriodicWorkPolicy.UPDATE, request)
        }

        /** Queues one sync that waits for internet, if the last good sync is more than 4 hours old. */
        fun syncIfStale(context: Context) {
            val repository = OfflineShieldRepository(context)
            if (!repository.isOfflineCapabilityEnabled()) return
            val age = System.currentTimeMillis() - repository.getLastSyncTimestamp()
            if (age < TimeUnit.HOURS.toMillis(SYNC_INTERVAL_HOURS)) return
            val request = OneTimeWorkRequestBuilder<OfflineSyncWorker>()
                .setConstraints(networkRequired)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(CATCH_UP_WORK, ExistingWorkPolicy.KEEP, request)
        }

        fun cancelPeriodicSync(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(PERIODIC_WORK)
            WorkManager.getInstance(context).cancelUniqueWork(CATCH_UP_WORK)
        }
    }
}
