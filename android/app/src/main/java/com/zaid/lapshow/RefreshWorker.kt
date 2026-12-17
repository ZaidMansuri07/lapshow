package com.zaid.lapshow

import android.content.Context
import androidx.glance.appwidget.updateAll
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * Keeps the widget current. Fifteen minutes is the floor Android allows for periodic work,
 * so that is what we ask for; opening the app refreshes immediately regardless.
 */
class RefreshWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result {
        if (StatusStore.gistId(applicationContext) == null) return Result.success()
        val fetched = StatusStore.fetch(applicationContext)
        LapWidget.all.forEach { runCatching { it.updateAll(applicationContext) } }
        return if (fetched.isSuccess) Result.success() else Result.retry()
    }

    companion object {
        private const val NAME = "lapshow-refresh"

        fun schedule(ctx: Context) {
            val work = PeriodicWorkRequestBuilder<RefreshWorker>(15, TimeUnit.MINUTES)
                .setConstraints(
                    Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build(),
                )
                .build()
            WorkManager.getInstance(ctx)
                .enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, work)
        }
    }
}
