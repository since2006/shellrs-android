package com.shellrs.android.sync

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.shellrs.android.R
import com.shellrs.android.app.Launch
import com.shellrs.android.app.ShellRSApplication
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Keeps the app running in the background for sync's last round, as iOS's background task does:
 * an app off the screen is soon frozen, its round with it. A terminal connected keeps the app
 * running already; with none, this expedited job does until the round has ended, or for the few
 * minutes the system gives it.
 *
 * Started again after the system stopped the app, it opens the core and runs the round that was
 * due: what changed is still marked as not synced.
 */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.Main) {
        val app = applicationContext as ShellRSApplication
        // Polled: with no screen, nothing sends the snapshot's changes on for a flow to see.
        withTimeoutOrNull(OPENING) {
            while (app.launch is Launch.Opening) {
                delay(POLL)
            }
        }
        val sync = app.model?.sync ?: return@withContext Result.success()
        // Not goingToBackground: that asks for a hold, which is this job, and another would follow it.
        sync.holdStarted()
        withTimeoutOrNull(HOLDING) {
            while (sync.holding) {
                delay(POLL)
            }
        }
        Result.success()
    }

    /** Before Android 12 an expedited job runs as a foreground service, with a notification. */
    override suspend fun getForegroundInfo(): ForegroundInfo {
        val context = applicationContext
        val channel = NotificationChannel(
            CHANNEL,
            context.getString(R.string.sync_worker_channel),
            NotificationManager.IMPORTANCE_MIN,
        )
        channel.description = context.getString(R.string.sync_worker_channel_description)
        channel.setShowBadge(false)
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.sync_syncing))
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .build()
        return ForegroundInfo(NOTIFICATION_ID, notification)
    }

    companion object {
        private const val NAME = "sync-before-background"
        private const val CHANNEL = "sync"
        private const val NOTIFICATION_ID = 2
        private val OPENING = 30.seconds
        private val HOLDING = 3.minutes
        private val POLL = 250.milliseconds

        /**
         * Keeps the app running until the round going on has ended. One asked for while a job
         * still runs, about to end or asking itself, runs after it.
         */
        fun hold(context: Context) {
            val request = OneTimeWorkRequestBuilder<SyncWorker>()
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }
    }
}
