package com.shellrs.android.app

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.compose.runtime.snapshotFlow
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.shellrs.android.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Keeps the app alive while a terminal is connected, as a foreground service with its
 * notification: without it the system stops the process soon after the app leaves the screen,
 * and the connections with it. File transfers run on a terminal's connection, so they are kept
 * by the same service, its notification saying one runs.
 */
class ConnectionService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val model = (application as ShellRSApplication).model
        if (intent?.action == ACTION_DISCONNECT_ALL) {
            model?.disconnectAll()
            return START_NOT_STICKY
        }
        val notification = notification(this, model?.liveSessions ?: 0, model?.transferring == true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        // Started again by the system after it stopped the app, there is nothing to keep.
        return START_NOT_STICKY
    }

    companion object {
        private const val CHANNEL = "connections"
        private const val NOTIFICATION_ID = 1
        private const val ACTION_DISCONNECT_ALL = "com.shellrs.android.DISCONNECT_ALL"

        /** What the notification says: how many terminals are connected, whether a transfer runs, and 全部断开. */
        fun notification(context: Context, live: Int, transferring: Boolean): Notification {
            createChannel(context)
            val open = PendingIntent.getActivity(
                context, 0,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE,
            )
            val disconnect = PendingIntent.getService(
                context, 1,
                Intent(context, ConnectionService::class.java).setAction(ACTION_DISCONNECT_ALL),
                PendingIntent.FLAG_IMMUTABLE,
            )
            return NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title(context, live, transferring))
                .setContentIntent(open)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .addAction(0, context.getString(R.string.keepalive_disconnect_all), disconnect)
                .build()
        }

        private fun title(context: Context, live: Int, transferring: Boolean): String {
            val terminals = context.resources.getQuantityString(R.plurals.keepalive_terminals, live, live)
            return if (transferring) context.getString(R.string.keepalive_transferring, terminals) else terminals
        }

        /** Shows how many are connected now, and whether a transfer runs, while the service runs. */
        fun update(context: Context, live: Int, transferring: Boolean) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                return
            }
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification(context, live, transferring))
        }

        private fun createChannel(context: Context) {
            val channel = NotificationChannel(
                CHANNEL,
                context.getString(R.string.keepalive_channel),
                NotificationManager.IMPORTANCE_LOW,
            )
            channel.description = context.getString(R.string.keepalive_channel_description)
            channel.setShowBadge(false)
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }
}

/**
 * Runs [ConnectionService] while a terminal is connected or connecting. It starts when the first
 * connects, which the user does with the app on screen, as the system asks of a foreground
 * service; while it runs, the notification follows the count and the transfers, and it stops with
 * none left.
 */
class Keepalive(private val context: Context, model: AppModel, scope: CoroutineScope) {
    private var running = false

    init {
        scope.launch {
            snapshotFlow { model.liveSessions to model.transferring }.collect { (live, transferring) -> follow(live, transferring) }
        }
    }

    private fun follow(live: Int, transferring: Boolean) {
        val service = Intent(context, ConnectionService::class.java)
        when {
            live > 0 && !running -> running = runCatching {
                ContextCompat.startForegroundService(context, service)
            }.isSuccess
            live > 0 -> ConnectionService.update(context, live, transferring)
            running -> {
                context.stopService(service)
                running = false
            }
        }
    }
}
