package com.hexbot.app.brain

import java.time.LocalDateTime

/** Turns what you said into a [Command]. Pure Kotlin, so it is easy to test. */
object CommandParser {
    private fun re(p: String) = Regex(p)

    private val WAKE_RE = re("^(?:(?:hey|hay|hi|okay|ok)\\s+)?(?:hex\\s?bot|hex|hecks|hacks)\\b[ ,]*")

    private val HELP = re("^(?:help|what can you do|what do you do|your commands)\\b")
    private val LEARN = re("^(?:remember|learn)(?: that)? (.+?) (?:means|is|as) (.+)$")
    private val CANCEL_TT = re("\\b(?:cancel|stop|clear|delete|end|forget)\\b.*\\b(?:timetable|study plan|study schedule)\\b")
    private val TT_WORD = re("\\b(?:timetable|study plan|study schedule)\\b")
    private val THEN = re("\\b(?:then|after that|afterwards)\\b")
    private val STUDY = re("\\b(?:study|studying|starting|start|revise|revising|begin|beginning)\\b")
    private val CANCEL = re("\\b(?:cancel|delete|remove|clear|stop)\\b")
    private val ALARM = re("\\balarms?\\b")
    private val TIMER = re("\\btimer\\b")
    private val REMIND = re("\\bremind(?:er|ers)?\\b")
    private val TIME_WORD = re("\\btime\\b")
    private val ASKING = re("\\b(?:what|tell|current|now)\\b")
    private val DATE_WORD = re("\\b(?:date|day)\\b")
    private val DATE_ASK = re("\\b(?:what|tell|today|current)\\b")
    private val OPEN = re("^(?:please )?(?:open|launch)\\s+(?:the )?(?:app )?(.+)$")
    private val CLOSE = re("^(?:please )?(?:close|kill|quit|exit|force stop)\\s+(?:the )?(?:app )?(.+)$")
    private val CALL = re("^(?:please )?(?:call|phone|dial)\\s+(.+)$")
    private val VOLUME = re("\\b(?:volume|mute|unmute|louder|quieter)\\b")
    private val TOGGLE_NOUN = re("\\b(?:wifi|bluetooth|internet|mobile data|flashlight|torch)\\b")
    private val ON_OFF = re("\\b(?:on|off|enable|disable|disabled|stop)\\b")
    private val OFF_WORD = re("\\b(?:off|disable|disabled|stop)\\b")
    private val NOTIF = re("\\bnotifications?\\b")
    private val NOTIF_ASK = re("\\b(?:read|check|show|any|what|tell|my)\\b")
    private val SEARCH = re(
        "^(?:search(?: the web)?(?: for| about)?|google|look up|find out|tell me about|" +
            "who is|who was|what is|what are|what was|define|explain)\\s+(.+)$"
    )

    /** Returns (heardWakeWord, text with the wake word removed). */
    fun splitWake(raw: String): Pair<Boolean, String> {
        val n = Normalizer.normalize(raw)
        val m = WAKE_RE.find(n) ?: return false to n
        return true to n.substring(m.range.last + 1).trim()
    }

    fun parse(raw: String, now: LocalDateTime = LocalDateTime.now()): Command {
        val t = splitWake(raw).second
        if (t.isEmpty()) return Command.NeedInfo("Yes?")

        LEARN.find(t)?.let { return Command.Learn(it.groupValues[1].trim(), it.groupValues[2].trim()) }
        if (CANCEL_TT.containsMatchIn(t)) return Command.CancelTimetable
        if (HELP.containsMatchIn(t)) return Command.Help

        if (ALARM.containsMatchIn(t)) return alarm(t, now)
        if (TIMER.containsMatchIn(t)) return timer(t, now)
        if (REMIND.containsMatchIn(t)) return reminder(t, now)

        if (TT_WORD.containsMatchIn(t) || (THEN.containsMatchIn(t) && STUDY.containsMatchIn(t))) {
            val r = TimetableParser.parse(t)
            return if (r.items.isEmpty()) {
                Command.NeedInfo("Tell me the subjects and how long each takes, like: maths 45 minutes then chemistry 30 minutes.")
            } else {
                Command.Timetable(r.items, r.startDelayMs)
            }
        }

        if (TIME_WORD.containsMatchIn(t) && ASKING.containsMatchIn(t)) return Command.TellTime
        if (DATE_WORD.containsMatchIn(t) && DATE_ASK.containsMatchIn(t)) return Command.TellDate

        OPEN.find(t)?.let { return Command.OpenApp(it.groupValues[1].trim()) }
        CLOSE.find(t)?.let { return Command.CloseApp(it.groupValues[1].trim()) }
        CALL.find(t)?.let { return Command.Call(it.groupValues[1].trim()) }

        val tt = t.replace("wi fi", "wifi")
        if (TOGGLE_NOUN.containsMatchIn(tt) && ON_OFF.containsMatchIn(tt)) return toggle(tt)
        if (VOLUME.containsMatchIn(t)) return volume(t)
        if (NOTIF.containsMatchIn(t) && NOTIF_ASK.containsMatchIn(t)) return Command.ReadNotifications

        SEARCH.find(t)?.let { return Command.Search(it.groupValues[1].trim()) }

        return Command.Unknown(t)
    }

    private fun alarm(t: String, now: LocalDateTime): Command {
        if (CANCEL.containsMatchIn(t)) {
            return Command.NeedInfo("I can't cancel single alarms by voice yet. You can remove it from the notification or the HexBot app.")
        }
        val hit = TimeParser.extractDelay(t, now)
            ?: TimeParser.extractClock(t, now)
            ?: TimeParser.extractBareDuration(t, now)
            ?: return Command.NeedInfo("What time should I set the alarm for?")
        return Command.SetAlarm(TimeParser.toMillis(hit.at), "Alarm")
    }

    private fun timer(t: String, now: LocalDateTime): Command {
        val hit = TimeParser.extractDelay(t, now)
            ?: TimeParser.extractBareDuration(t, now)
            ?: return Command.NeedInfo("How long should the timer run?")
        return Command.SetReminder("Your timer is up", TimeParser.toMillis(hit.at))
    }

    private fun reminder(t: String, now: LocalDateTime): Command {
        val hit = TimeParser.extractDelay(t, now) ?: TimeParser.extractClock(t, now)
            ?: return Command.NeedInfo("When should I remind you?")

        var body = t.removeRange(hit.range)
        body = body.replace(Regex("\\b(?:tomorrow|today|tonight)\\b"), " ")
        body = body.replace(Regex("^.*?\\bremind(?:er|ers)?\\b(?: me)?"), " ")
        body = body.replace(Regex("\\s+"), " ").trim()

        val lead = Regex("^(?:to|about|that|for|at|on|in)\\b\\s*")
        while (lead.containsMatchIn(body)) body = body.replace(lead, "")
        body = body.replace(Regex("\\s+(?:at|in|on|for|to)$"), "").trim()

        if (body.isEmpty()) return Command.NeedInfo("What should I remind you about?")
        return Command.SetReminder(body, TimeParser.toMillis(hit.at))
    }

    private fun volume(t: String): Command {
        val pct = Regex("\\b(\\d{1,3})\\b").find(t)?.groupValues?.get(1)?.toIntOrNull()
        return when {
            Regex("\\bunmute\\b").containsMatchIn(t) -> Command.Volume(VolumeAction.UNMUTE)
            Regex("\\bmute\\b").containsMatchIn(t) -> Command.Volume(VolumeAction.MUTE)
            pct != null -> Command.Volume(VolumeAction.SET, pct.coerceIn(0, 100))
            Regex("\\b(?:max|maximum|full)\\b").containsMatchIn(t) -> Command.Volume(VolumeAction.MAX)
            Regex("\\b(?:up|increase|raise|louder|higher|more)\\b").containsMatchIn(t) -> Command.Volume(VolumeAction.UP)
            Regex("\\b(?:down|decrease|lower|reduce|quieter|softer|less)\\b").containsMatchIn(t) -> Command.Volume(VolumeAction.DOWN)
            else -> Command.NeedInfo("Volume up, down, mute, or a percentage?")
        }
    }

    private fun toggle(t: String): Command {
        val what = when {
            t.contains("bluetooth") -> Toggleable.BLUETOOTH
            t.contains("flashlight") || t.contains("torch") -> Toggleable.FLASHLIGHT
            t.contains("wifi") -> Toggleable.WIFI
            else -> Toggleable.INTERNET
        }
        return Command.Toggle(what, on = !OFF_WORD.containsMatchIn(t))
    }
}
