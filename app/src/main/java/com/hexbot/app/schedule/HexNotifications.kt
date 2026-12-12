package com.hexbot.app.schedule

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.hexbot.app.R
import com.hexbot.app.ui.MainActivity
import com.hexbot.app.voice.WakeWordService

object HexNotifications {
    const val CH_SERVICE = "hexbot_service"
    const val CH_REMINDERS = "hexbot_reminders"
    const val CH_ALARMS = "hexbot_alarms"
    const val ID_SERVICE = 1

    fun ensureChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)

        nm.createNotificationChannel(
            NotificationChannel(CH_SERVICE, "HexBot listening", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shown while HexBot is listening for \"Hey Hex\""
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_REMINDERS, "Reminders & study timetable", NotificationManager.IMPORTANCE_HIGH)
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_ALARMS, "Alarms", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(
                    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                enableVibration(true)
            }
        )
    }

    private fun openApp(ctx: Context): PendingIntent = PendingIntent.getActivity(
        ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    /** The persistent notification required while the microphone service is running. */
    fun foreground(ctx: Context, text: String): Notification {
        val stop = PendingIntent.getService(
            ctx, 1,
            Intent(ctx, WakeWordService::class.java).setAction(WakeWordService.ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return Notification.Builder(ctx, CH_SERVICE)
            .setSmallIcon(R.drawable.ic_stat_hex)
            .setContentTitle("HexBot")
            .setContentText(text)
            .setContentIntent(openApp(ctx))
            .addAction(Notification.Action.Builder(null, "Stop", stop).build())
            .setOngoing(true)
            .build()
    }

    fun updateForeground(ctx: Context, text: String) {
        ctx.getSystemService(NotificationManager::class.java).notify(ID_SERVICE, foreground(ctx, text))
    }

    /** Fires an alarm / reminder / study-timetable notification. */
    fun alert(ctx: Context, id: Int, text: String, kind: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        ensureChannels(ctx)
        val isAlarm = kind == "alarm"
        val n = Notification.Builder(ctx, if (isAlarm) CH_ALARMS else CH_REMINDERS)
            .setSmallIcon(R.drawable.ic_stat_hex)
            .setContentTitle(
                when (kind) {
                    "alarm" -> "HexBot alarm"
                    "study" -> "HexBot study timetable"
                    "table" -> "HexBot timetable"
                    else -> "HexBot reminder"
                }
            )
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setCategory(if (isAlarm) Notification.CATEGORY_ALARM else Notification.CATEGORY_REMINDER)
            .setContentIntent(openApp(ctx))
            .setAutoCancel(true)
            .build()

        // An alarm keeps ringing until you tap or dismiss it.
        if (isAlarm) n.flags = n.flags or Notification.FLAG_INSISTENT

        ctx.getSystemService(NotificationManager::class.java).notify(id, n)
    }
}
