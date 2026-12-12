package com.hexbot.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hexbot.app.schedule.Reminder
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private fun countdown(ms: Long): String {
    val s = maxOf(ms / 1000, 0L)
    return when {
        s < 60 -> "in $s sec"
        s < 3600 -> "in ${s / 60} min"
        s < 86400 -> "in ${s / 3600} h ${(s % 3600) / 60} min"
        else -> "in ${s / 86400} days"
    }
}

private fun whenText(atMillis: Long): String {
    val t = Instant.ofEpochMilli(atMillis).atZone(ZoneId.systemDefault())
    val clock = t.format(DateTimeFormatter.ofPattern("h:mm a"))
    val today = LocalDate.now()
    return when (t.toLocalDate()) {
        today -> "Today $clock"
        today.plusDays(1) -> "Tomorrow $clock"
        else -> t.format(DateTimeFormatter.ofPattern("EEE d MMM")) + " $clock"
    }
}

@Composable
fun PlanScreen(entries: List<Reminder>, onDelete: (Reminder) -> Unit, onTest: () -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { ScreenTitle("Plan", "Reminders, timers and your study timetable") }
        item { TimetableEditor() }

        if (entries.isEmpty()) {
            item {
                Panel {
                    Text(
                        "Nothing scheduled",
                        color = HexText,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        "Try: “Hey Hex, remind me to drink water in 10 minutes” or “timetable maths 45 minutes then chemistry 30 minutes”.",
                        color = HexMuted,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        } else {
            items(entries, key = { it.id }) { r -> PlanRow(r, onDelete) }
        }

        item {
            Panel {
                Text("Check that alarms work", color = HexText, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "Rings a HexBot alarm in 10 seconds. Lock your screen first to see how it behaves.",
                    color = HexMuted,
                    fontSize = 13.sp,
                )
                Row(Modifier.fillMaxWidth()) { ActionPill("Test alarm in 10 s", onTest) }
            }
        }
        item {
            Text(
                "Alarms you set by voice go to your phone's Clock app when Android allows it. Everything else lives here.",
                color = HexMuted,
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun PlanRow(r: Reminder, onDelete: (Reminder) -> Unit) {
    val (label, color) = when (r.kind) {
        "alarm" -> "ALARM" to HexRed
        "study" -> "STUDY" to HexAmber
        "table" -> "DAILY" to HexAmber
        else -> "REMINDER" to HexGreen
    }
    Panel {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(label, color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                Text(r.text, color = HexText, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    whenText(r.at) + "  ·  " + countdown(r.at - System.currentTimeMillis()),
                    color = HexMuted,
                    fontSize = 13.sp,
                )
            }
            IconButton(onClick = { onDelete(r) }) {
                Icon(Icons.Filled.Delete, contentDescription = "Delete", tint = HexMuted)
            }
        }
    }
}
