package com.vozlive.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.vozlive.MainActivity
import com.vozlive.R

/** Construye el canal y la notificación persistente del servicio de transmisión. */
object RelayNotification {
    const val CHANNEL_ID = "voz_live_relay"
    const val NOTIFICATION_ID = 1001

    const val ACTION_TOGGLE_MUTE = "com.vozlive.action.TOGGLE_MUTE"
    const val ACTION_STOP = "com.vozlive.action.STOP"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply { setShowBadge(false) }
        manager.createNotificationChannel(channel)
    }

    fun build(context: Context, isMuted: Boolean, routeLabel: String?): Notification {
        val contentTitle = context.getString(
            if (isMuted) R.string.notification_title_muted else R.string.notification_title_live,
        )

        val openAppIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val muteAction = NotificationCompat.Action.Builder(
            0,
            context.getString(
                if (isMuted) R.string.notification_action_unmute else R.string.notification_action_mute,
            ),
            actionPendingIntent(context, ACTION_TOGGLE_MUTE, 1),
        ).build()

        val stopAction = NotificationCompat.Action.Builder(
            0,
            context.getString(R.string.notification_action_stop),
            actionPendingIntent(context, ACTION_STOP, 2),
        ).build()

        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_mic)
            .setContentTitle(contentTitle)
            .setContentText(routeLabel ?: context.getString(R.string.output_device_choose))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openAppIntent)
            .addAction(muteAction)
            .addAction(stopAction)
            .build()
    }

    private fun actionPendingIntent(context: Context, action: String, requestCode: Int): PendingIntent {
        val intent = Intent(context, VoiceRelayService::class.java).setAction(action)
        return PendingIntent.getService(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
