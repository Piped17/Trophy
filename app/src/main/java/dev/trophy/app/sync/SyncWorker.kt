package dev.trophy.app.sync

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.trophy.app.TrophyApplication
import java.util.concurrent.TimeUnit

class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as TrophyApplication).container
        return when (val outcome = container.syncRepository.sync()) {
            is SyncOutcome.Synced, SyncOutcome.NotSignedIn -> Result.success()
            SyncOutcome.SessionExpired -> {
                Log.w(TAG, "Sync token rejected; user signed out")
                Result.success()
            }
            is SyncOutcome.Failed -> {
                Log.w(TAG, "Sync failed, will retry: ${outcome.message}")
                Result.retry()
            }
        }
    }

    private companion object {
        const val TAG = "SyncWorker"
    }
}

/** Schedules background sync. Only runs when there is a network connection. */
class SyncScheduler(private val context: Context) {
    private val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun schedulePeriodic() {
        val request = PeriodicWorkRequestBuilder<SyncWorker>(6, TimeUnit.HOURS)
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    fun syncSoon() {
        val request = OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(constraints).build()
        WorkManager.getInstance(context).enqueueUniqueWork(ONE_OFF, ExistingWorkPolicy.REPLACE, request)
    }

    private companion object {
        const val PERIODIC = "periodic-sync"
        const val ONE_OFF = "sync-now"
    }
}
