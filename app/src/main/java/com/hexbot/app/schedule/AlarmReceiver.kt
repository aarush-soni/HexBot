package com.hexbot.app.schedule

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra("id", -1)
        if (id < 0) return
        val text = intent.getStringExtra("text") ?: "Reminder"
        val kind = intent.getStringExtra("kind") ?: "reminder"
        Store(context).remove(id)
        HexNotifications.alert(context, id, text, kind)
    }
}
