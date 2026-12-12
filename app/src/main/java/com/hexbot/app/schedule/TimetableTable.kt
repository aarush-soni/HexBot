package com.hexbot.app.schedule

import android.content.Context
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** Turns the Plan-tab timetable into daily spoken reminders. */
object TimetableTable {
    fun nextOccurrence(minutes: Int, now: LocalDateTime = LocalDateTime.now()): Long {
        var t = LocalDateTime.of(LocalDate.now(), LocalTime.of(minutes / 60, minutes % 60))
        if (!t.isAfter(now)) t = t.plusDays(1)
        return t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }

    /** Replaces every earlier table reminder with the new ones. Returns a short summary to show. */
    fun apply(ctx: Context, rows: List<TableRow>): String {
        val store = Store(ctx)
        store.removeKind("table").forEach { Scheduler.cancel(ctx, it.id) }
        store.saveTableRows(rows)

        var count = 0
        for (row in rows) {
            val name = row.activity.trim().replaceFirstChar { it.uppercase() }
            val start = Reminder(store.nextId(), "Time for $name!", nextOccurrence(row.startMin), "table", daily = true)
            store.add(start)
            Scheduler.schedule(ctx, start)
            count++
            if (row.endMin != null) {
                val end = Reminder(store.nextId(), "$name is over. Nice work!", nextOccurrence(row.endMin), "table", daily = true)
                store.add(end)
                Scheduler.schedule(ctx, end)
                count++
            }
        }
        return if (rows.isEmpty()) "Timetable cleared." else "Saved. $count daily reminder${if (count == 1) "" else "s"} set."
    }
}
