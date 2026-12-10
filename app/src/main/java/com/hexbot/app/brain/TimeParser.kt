package com.hexbot.app.brain

import java.time.LocalDateTime
import java.time.ZoneId

/** Finds times ("7 am", "in 20 minutes", "tomorrow at 6") inside normalized text. */
object TimeParser {
    private const val AMOUNT = "(?:\\d+(?:\\.\\d+)?|half an?|an?)"
    private const val UNIT = "(?:hours?|hrs?|minutes?|mins?|seconds?|secs?)"
    const val PART_SRC = "\\b$AMOUNT\\s*$UNIT\\b"
    const val DURS_SRC = "(?:$PART_SRC\\s*(?:and\\s*)?)+"

    private val PART_RE = Regex("\\b($AMOUNT)\\s*($UNIT)\\b")
    private val DELAY_RE = Regex("\\b(?:in|after)\\s+$DURS_SRC")
    private val BARE_RE = Regex(DURS_SRC)

    private val AMPM_RE = Regex("\\b(\\d{1,2})(?:\\s*[: ]\\s*(\\d{2}))?\\s*(am|pm)\\b")
    private val H24_RE = Regex("\\b([01]?\\d|2[0-3]):([0-5]\\d)\\b")
    private val AT_RE = Regex(
        "\\b(?:at|for)\\s+(\\d{1,2})(?:\\s+(\\d{2}))?\\b(?!\\s*(?:am|pm|hours?|hrs?|minutes?|mins?|seconds?|secs?|:))"
    )
    private val TOMORROW_RE = Regex("\\btomorrow\\b")

    /** A time found in the text, plus where in the text it was (so callers can remove it). */
    data class Hit(val at: LocalDateTime, val range: IntRange)

    fun toMillis(t: LocalDateTime): Long =
        t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    /** Sum of every "<amount> <unit>" found in the text, in milliseconds. */
    fun durationMillis(text: String): Long {
        var total = 0.0
        for (m in PART_RE.findAll(text)) {
            val amountText = m.groupValues[1]
            val unit = m.groupValues[2]
            val amount = when {
                amountText.startsWith("half") -> 0.5
                amountText == "a" || amountText == "an" -> 1.0
                else -> amountText.toDouble()
            }
            val unitMs = when {
                unit.startsWith("h") -> 3_600_000.0
                unit.startsWith("m") -> 60_000.0
                else -> 1_000.0
            }
            total += amount * unitMs
        }
        return total.toLong()
    }

    /** "in 20 minutes", "after an hour", "in 1 hour 30 minutes" */
    fun extractDelay(text: String, now: LocalDateTime): Hit? {
        val m = DELAY_RE.find(text) ?: return null
        val ms = durationMillis(m.value)
        if (ms <= 0) return null
        return Hit(now.plusNanos(ms * 1_000_000), m.range)
    }

    /** A duration with no "in": "timer for 10 minutes". */
    fun extractBareDuration(text: String, now: LocalDateTime): Hit? {
        val m = BARE_RE.find(text) ?: return null
        val ms = durationMillis(m.value)
        if (ms <= 0) return null
        return Hit(now.plusNanos(ms * 1_000_000), m.range)
    }

    /** "7 am", "7:30 pm", "19:45", "at 6" (picks the next 6 o'clock), with optional "tomorrow". */
    fun extractClock(text: String, now: LocalDateTime): Hit? {
        val tomorrow = TOMORROW_RE.containsMatchIn(text)

        AMPM_RE.find(text)?.let { m ->
            val h = m.groupValues[1].toInt()
            val mi = m.groupValues[2].ifEmpty { "0" }.toInt()
            if (h !in 1..12 || mi > 59) return null
            val hh = h % 12 + if (m.groupValues[3] == "pm") 12 else 0
            return Hit(resolve(now, hh, mi, tomorrow), m.range)
        }

        H24_RE.find(text)?.let { m ->
            return Hit(resolve(now, m.groupValues[1].toInt(), m.groupValues[2].toInt(), tomorrow), m.range)
        }

        AT_RE.find(text)?.let { m ->
            val h = m.groupValues[1].toInt()
            val mi = m.groupValues[2].ifEmpty { "0" }.toInt()
            if (h > 23 || mi > 59) return null
            if (h in 1..11) {
                val am = resolve(now, h, mi, tomorrow)
                val pm = resolve(now, h + 12, mi, tomorrow)
                return Hit(if (am.isBefore(pm)) am else pm, m.range)
            }
            return Hit(resolve(now, h, mi, tomorrow), m.range)
        }
        return null
    }

    private fun resolve(now: LocalDateTime, hour: Int, minute: Int, tomorrow: Boolean): LocalDateTime {
        var t = now.toLocalDate().atTime(hour, minute)
        if (tomorrow) t = t.plusDays(1) else if (!t.isAfter(now)) t = t.plusDays(1)
        return t
    }
}
