package com.hexbot.app.schedule

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.hexbot.app.ui.MainActivity

object Scheduler {
    private fun fireIntent(ctx: Context, id: Int): Intent =
        Intent(ctx, AlarmReceiver::class.java).setAction("com.hexbot.app.FIRE.$id")

    /**
     * Uses setAlarmClock: it is exact, survives Doze, and needs no special permission.
     * (Android shows a small alarm icon in the status bar while one is pending.)
     */
    fun schedule(ctx: Context, r: Reminder) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val intent = fireIntent(ctx, r.id)
            .putExtra("id", r.id)
            .putExtra("text", r.text)
            .putExtra("kind", r.kind)
            .putExtra("at", r.at)
            .putExtra("daily", r.daily)
        val fire = PendingIntent.getBroadcast(
            ctx, r.id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val show = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        am.setAlarmClock(AlarmManager.AlarmClockInfo(r.at, show), fire)
    }

    fun cancel(ctx: Context, id: Int) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        PendingIntent.getBroadcast(
            ctx, id, fireIntent(ctx, id), PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )?.let {
            am.cancel(it)
            it.cancel()
        }
    }
}
