package com.hexbot.app.schedule

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import com.hexbot.app.voice.Speaker

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra("id", -1)
        if (id < 0) return
        val text = intent.getStringExtra("text") ?: "Reminder"
        val kind = intent.getStringExtra("kind") ?: "reminder"
        val daily = intent.getBooleanExtra("daily", false)
        val firedAt = intent.getLongExtra("at", System.currentTimeMillis())

        val store = Store(context)
        store.remove(id)
        if (daily) {
            // Repeat tomorrow at the same time.
            var next = firedAt + DAY_MS
            while (next <= System.currentTimeMillis()) next += DAY_MS
            val r = Reminder(id, text, next, kind, daily = true)
            store.add(r)
            Scheduler.schedule(context, r)
        }

        HexNotifications.alert(context, id, text, kind)

        // Alarms ring. Reminders, timers and timetable items are also spoken aloud.
        if (kind != "alarm") {
            val pending = goAsync()
            val handler = Handler(Looper.getMainLooper())
            var finished = false
            fun finish() {
                if (finished) return
                finished = true
                pending.finish()
            }
            handler.postDelayed({ finish() }, 9_000L)
            Speaker.sayThen(context, speakable(text)) { handler.post { finish() } }
        }
    }

    private fun speakable(text: String): String =
        if (text.startsWith("Time for") || text.startsWith("Your timer") || text.endsWith("Nice work!")) text
        else "Reminder: $text"

    companion object {
        private const val DAY_MS = 24 * 3_600_000L
    }
}
