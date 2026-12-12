package com.hexbot.app.ui

import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hexbot.app.schedule.Store
import com.hexbot.app.schedule.TableRow
import com.hexbot.app.schedule.TimetableTable

private data class Draft(val activity: String, val startMin: Int?, val endMin: Int?)

private fun clock(min: Int): String {
    val h = min / 60
    val m = min % 60
    val h12 = if (h % 12 == 0) 12 else h % 12
    return "%d:%02d %s".format(h12, m, if (h < 12) "AM" else "PM")
}

/** Fill in a table once; HexBot says each item out loud every day at its start time. */
@Composable
fun TimetableEditor() {
    val ctx = LocalContext.current
    val store = remember { Store(ctx) }
    val rows = remember {
        mutableStateListOf<Draft>().apply {
            addAll(store.tableRows().map { Draft(it.activity, it.startMin, it.endMin) })
            if (isEmpty()) add(Draft("", null, null))
        }
    }
    var message by remember { mutableStateOf("") }

    fun pickTime(initial: Int?, onPick: (Int) -> Unit) {
        val start = initial ?: 8 * 60
        TimePickerDialog(ctx, { _, h, m -> onPick(h * 60 + m) }, start / 60, start % 60, false).show()
    }

    Panel {
        Text("Daily timetable", color = HexText, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(
            "Fill in what you do and when it starts. The end time is optional. HexBot will say it out loud every day.",
            color = HexMuted,
            fontSize = 13.sp,
        )

        rows.forEachIndexed { i, d ->
            val shape = RoundedCornerShape(14.dp)
            androidx.compose.foundation.layout.Column(
                Modifier.fillMaxWidth().clip(shape).background(HexSurface2).border(1.dp, HexLine, shape).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = d.activity,
                    onValueChange = { rows[i] = d.copy(activity = it) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("What? (e.g. Maths, Sleep)", color = HexMuted) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = HexRed,
                        unfocusedBorderColor = HexLine,
                        cursorColor = HexRed,
                        focusedTextColor = HexText,
                        unfocusedTextColor = HexText,
                    ),
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TimeChip(
                        label = d.startMin?.let { "Start " + clock(it) } ?: "Start time",
                        filled = d.startMin != null,
                    ) { pickTime(d.startMin) { rows[i] = d.copy(startMin = it) } }
                    TimeChip(
                        label = d.endMin?.let { "End " + clock(it) } ?: "End (optional)",
                        filled = d.endMin != null,
                    ) { pickTime(d.endMin ?: d.startMin) { rows[i] = d.copy(endMin = it) } }
                    if (d.endMin != null) {
                        Text(
                            "✕",
                            color = HexMuted,
                            modifier = Modifier.clickable { rows[i] = d.copy(endMin = null) }.padding(6.dp),
                        )
                    }
                    IconButton(onClick = { rows.removeAt(i) }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Remove row", tint = HexMuted)
                    }
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionPill("Add row") { rows.add(Draft("", null, null)) }
            ActionPill("Save timetable") {
                val filled = rows.filter { it.activity.isNotBlank() || it.startMin != null }
                val bad = filled.firstOrNull { it.activity.isBlank() || it.startMin == null }
                val badEnd = filled.firstOrNull { it.endMin != null && it.startMin != null && it.endMin <= it.startMin }
                message = when {
                    bad != null -> "Every row needs a name and a start time."
                    badEnd != null -> "“${badEnd.activity}” ends before it starts. Check the end time."
                    else -> TimetableTable.apply(ctx, filled.map { TableRow(it.activity.trim(), it.startMin!!, it.endMin) })
                }
            }
            ActionPill("Clear") {
                rows.clear()
                rows.add(Draft("", null, null))
                message = TimetableTable.apply(ctx, emptyList())
            }
        }
        if (message.isNotEmpty()) Text(message, color = HexAmber, fontSize = 13.sp)
    }
}

@Composable
private fun TimeChip(label: String, filled: Boolean, onClick: () -> Unit) {
    Text(
        text = label,
        color = if (filled) HexText else HexMuted,
        fontSize = 13.sp,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (filled) HexRedDeep else HexSurface)
            .border(1.dp, if (filled) HexRed else HexLine, RoundedCornerShape(50))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 8.dp),
    )
}
