package com.example.homepage.discover

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.homepage.data.HomepageDatabase
import java.util.concurrent.TimeUnit

/**
 * Battery-conscious WorkManager periodic background worker that refreshes VEYRA Discover
 * RSS/Atom caches on-device when network connectivity is available and prunes expired items.
 */
class DiscoverRefreshWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        return try {
            val db = HomepageDatabase.getInstance(applicationContext)
            val repository = DiscoverRepository(applicationContext, db.discoverDao())
            val outcome = repository.refreshIfStale(force = false)
            Log.d(
                TAG,
                "Background Discover refresh finished: fetched=${outcome.fetchedCount}, feeds=${outcome.succeededFeeds}/${outcome.attemptedFeeds}"
            )
            Result.success()
        } catch (t: Throwable) {
            Log.w(TAG, "Background Discover refresh failed: ${t.javaClass.simpleName}")
            if (runAttemptCount < 2) Result.retry() else Result.failure()
        }
    }

    companion object {
        private const val TAG = "VeyraDiscoverWorker"
        const val UNIQUE_WORK_NAME = "veyra_discover_periodic_refresh"
    }
}

object DiscoverWorkScheduler {
    fun schedulePeriodicRefresh(context: Context) {
        runCatching {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true)
                .build()

            val request = PeriodicWorkRequestBuilder<DiscoverRefreshWorker>(
                repeatInterval = 6,
                repeatIntervalTimeUnit = TimeUnit.HOURS
            )
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
                .build()

            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                DiscoverRefreshWorker.UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }
}
