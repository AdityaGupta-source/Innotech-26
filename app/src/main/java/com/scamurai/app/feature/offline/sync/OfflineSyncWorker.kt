package com.scamurai.app.feature.offline.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.scamurai.app.feature.offline.data.OfflineShieldRepository
import java.util.concurrent.TimeUnit

class OfflineSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val repository = OfflineShieldRepository(applicationContext)

        if (!repository.isOfflineCapabilityEnabled()) {
            return Result.success()
        }

        val region = repository.getStoredRegion() ?: repository.defaultAllIndiaRegion

        try {
            // Incremental sync - checks version hashes, updates only changed safety data
            // without deleting or redownloading maps or ML Kit translation models
            val syncResult = repository.performIncrementalSync(region)
            return Result.success()
        } catch (e: Exception) {
            repository.setLastSyncStatus("Sync failed: ${e.message ?: "Network error"}")
            return Result.retry()
        }
    }

    companion object {
        private const val WORK_NAME = "scamurai_offline_shield_sync"

        fun schedulePeriodicSync(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            // Runs periodically (approximately hourly as permitted by Android OS)
            val syncRequest = PeriodicWorkRequestBuilder<OfflineSyncWorker>(1, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                syncRequest
            )
        }

        fun cancelPeriodicSync(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }
    }
}
