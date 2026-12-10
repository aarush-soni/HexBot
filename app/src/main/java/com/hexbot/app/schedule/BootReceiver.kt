package com.hexbot.app.schedule

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Alarms are cleared when the phone restarts or the app updates, so put them back. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val store = Store(context)
        val now = System.currentTimeMillis()
        for (r in store.reminders()) {
            if (r.at > now) Scheduler.schedule(context, r) else store.remove(r.id)
        }
    }
}
