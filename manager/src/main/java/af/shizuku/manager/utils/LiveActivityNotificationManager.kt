package af.shizuku.manager.utils

import af.shizuku.manager.MainActivity
import af.shizuku.manager.R
import af.shizuku.manager.ShizukuSettings
import af.shizuku.manager.service.WatchdogService
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.PendingIntentCompat

object LiveActivityNotificationManager {
    private const val CHANNEL_ID = "live_activity_channel"
    const val NOTIFICATION_ID = 9999
    const val NOTIFICATION_ID_WARNING = 9998

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channel =
                NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.sk_misc_live_channel_name),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = context.getString(R.string.sk_misc_live_channel_description)
                    setShowBadge(false)
                }
            manager.createNotificationChannel(channel)
        }
    }

    fun buildNotification(
        context: Context,
        status: String,
    ): android.app.Notification {
        ensureChannel(context)
        val pendingIntent =
            PendingIntentCompat.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java),
                0,
                false,
            )
        return NotificationCompat
            .Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_server_ok_24)
            .setContentTitle(context.getString(R.string.sk_misc_live_active))
            .setContentText(status.removePrefix(":").trim())
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()
    }

    fun show(
        context: Context,
        status: String,
    ) {
        if (ShizukuSettings.getWatchdog() || WatchdogService.isRunning()) {
            WatchdogService.updateLiveStatus(context, status)
        }
    }

    fun showWarning(
        context: Context,
        title: String,
        message: String,
    ) {
        if (!ShizukuSettings.isNotificationSystemEnabled()) return
        ensureChannel(context)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val pendingIntent =
            PendingIntentCompat.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java),
                0,
                false,
            )
        val notification =
            NotificationCompat
                .Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_icon)
                .setContentTitle(title)
                .setContentText(message)
                .setStyle(NotificationCompat.BigTextStyle().bigText(message))
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build()
        manager.notify(NOTIFICATION_ID_WARNING, notification)
    }

    fun dismiss(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        manager.cancel(NOTIFICATION_ID)
        if (WatchdogService.isRunning()) {
            WatchdogService.updateLiveStatus(context, null)
        }
    }
}
