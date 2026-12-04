package com.nexustv.player.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.nexustv.player.NexusApp
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/** Periodic background refresh of all enabled playlist sources (conditional GET, so cheap when nothing changed). */
class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as? NexusApp ?: return Result.failure()
        val container = app.container
        return try {
            val summary = container.channelRepository.refresh(force = false)
            val prefs = container.settings.settings.first()
            if (prefs.autoHealthCheck) container.channelRepository.runHealthCheck(onlyUnchecked = true)
            if (summary.failed > 0 && summary.updated == 0 && summary.notModified == 0) Result.retry() else Result.success()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Result.retry()
        }
    }
}

class RefreshScheduler(private val context: Context) {
    fun apply(hours: Int) {
        val wm = WorkManager.getInstance(context)
        if (hours <= 0) {
            wm.cancelUniqueWork(WORK_NAME)
            return
        }
        val request = PeriodicWorkRequestBuilder<RefreshWorker>(hours.toLong(), TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInitialDelay(hours.toLong(), TimeUnit.HOURS)
            .build()
        wm.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    companion object {
        private const val WORK_NAME = "nexus_playlist_refresh"
    }
}
