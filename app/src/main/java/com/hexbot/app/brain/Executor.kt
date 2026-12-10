package com.hexbot.app.brain

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.hexbot.app.AppState
import com.hexbot.app.schedule.Reminder
import com.hexbot.app.schedule.Scheduler
import com.hexbot.app.schedule.Store
import com.hexbot.app.voice.NotificationReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Does the actual work for each [Command] and returns what HexBot should say back. */
class Executor(context: Context) {
    private val ctx = context.applicationContext
    private val store = Store(ctx)

    suspend fun handle(raw: String): String = run(resolveAliases(CommandParser.parse(raw)))

    private fun resolveAliases(c: Command): Command {
        val a = store.aliases()
        return when (c) {
            is Command.OpenApp -> Command.OpenApp(a[c.name.lowercase()] ?: c.name)
            is Command.CloseApp -> Command.CloseApp(a[c.name.lowercase()] ?: c.name)
            is Command.Call -> Command.Call(a[c.who.lowercase()] ?: c.who)
            else -> c
        }
    }

    suspend fun run(c: Command): String = when (c) {
        is Command.SetAlarm -> setAlarm(c)
        is Command.SetReminder -> setReminder(c)
        is Command.Timetable -> timetable(c)
        Command.CancelTimetable -> cancelTimetable()
        Command.TellTime -> "It's " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("h:mm a"))
        Command.TellDate -> "Today is " + LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy"))
        is Command.OpenApp -> openApp(c.name)
        is Command.CloseApp -> closeApp(c.name)
        is Command.Call -> call(c.who)
        is Command.Volume -> volume(c)
        is Command.Toggle -> toggle(c)
        is Command.Search -> search(c.query)
        Command.ReadNotifications -> readNotifications()
        is Command.Learn -> {
            store.putAlias(c.alias, c.target)
            "Got it. When you say ${c.alias}, I'll use ${c.target}."
        }
        Command.Help -> HELP
        is Command.NeedInfo -> c.question
        is Command.Unknown -> "Sorry, I didn't get that. Say help to hear what I can do."
    }

    // ------------------------------------------------------------------ alarms & reminders

    private fun schedule(text: String, atMillis: Long, kind: String) {
        val r = Reminder(store.nextId(), text, atMillis, kind)
        store.add(r)
        Scheduler.schedule(ctx, r)
    }

    private fun friendly(atMillis: Long): String {
        val t = Instant.ofEpochMilli(atMillis).atZone(ZoneId.systemDefault()).toLocalDateTime()
        val clock = t.format(DateTimeFormatter.ofPattern("h:mm a"))
        val today = LocalDate.now()
        return when (t.toLocalDate()) {
            today -> "today at $clock"
            today.plusDays(1) -> "tomorrow at $clock"
            else -> t.format(DateTimeFormatter.ofPattern("EEEE d MMMM")) + " at $clock"
        }
    }

    /**
     * Preferred: put the alarm in the phone's own Clock app, so it shows up there.
     * Android only lets us launch the Clock app if HexBot is on screen or has "Display over other apps".
     * Fallback (or if the alarm is more than 24 h away, which Clock can't take): a HexBot alarm, listed in the Plan tab.
     */
    private fun setAlarm(c: Command.SetAlarm): String {
        val at = Instant.ofEpochMilli(c.atMillis).atZone(ZoneId.systemDefault())
        val within24h = c.atMillis - System.currentTimeMillis() < 24 * 3_600_000L
        val canLaunch = AppState.visible || Settings.canDrawOverlays(ctx)

        if (within24h && canLaunch) {
            val intent = Intent(AlarmClock.ACTION_SET_ALARM)
                .putExtra(AlarmClock.EXTRA_HOUR, at.hour)
                .putExtra(AlarmClock.EXTRA_MINUTES, at.minute)
                .putExtra(AlarmClock.EXTRA_MESSAGE, "HexBot")
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            if (intent.resolveActivity(ctx.packageManager) != null) {
                try {
                    startNewTask(intent)
                    return "Alarm set for ${friendly(c.atMillis)}. You'll find it in your Clock app."
                } catch (e: Exception) {
                    // fall through to the HexBot alarm below
                }
            }
        }

        schedule(c.label, c.atMillis, "alarm")
        return "Alarm set for ${friendly(c.atMillis)}. It's a HexBot alarm, listed in the Plan tab."
    }

    private fun setReminder(c: Command.SetReminder): String {
        schedule(c.text, c.atMillis, "reminder")
        return "Okay, I'll remind you ${friendly(c.atMillis)}."
    }

    // ------------------------------------------------------------------ study timetable

    private fun timetable(c: Command.Timetable): String {
        store.removeKind("study").forEach { Scheduler.cancel(ctx, it.id) }

        var cursor = System.currentTimeMillis() + c.startDelayMs
        val parts = mutableListOf<String>()
        var warning = ""

        for ((i, item) in c.items.withIndex()) {
            val name = item.subject.replaceFirstChar { it.uppercase() }
            if (i > 0 || c.startDelayMs > 0) schedule("Time for $name!", cursor, "study")

            val minutes = item.minutes
            if (minutes == null) {
                parts += name
                if (i < c.items.lastIndex) {
                    warning = " I need to know how long $name takes before I can schedule what comes after it."
                }
                break
            }
            parts += "$name for $minutes minutes"
            cursor += minutes * 60_000L
            if (i == c.items.lastIndex) schedule("$name is finished. Nice work!", cursor, "study")
        }

        val start = if (c.startDelayMs > 0) "Starting ${friendly(System.currentTimeMillis() + c.startDelayMs)}." else "Starting now."
        return "Timetable set: ${parts.joinToString(", then ")}. $start I'll remind you when it's time to switch.$warning"
    }

    private fun cancelTimetable(): String {
        val gone = store.removeKind("study")
        gone.forEach { Scheduler.cancel(ctx, it.id) }
        return if (gone.isEmpty()) "You don't have a timetable running." else "Timetable cancelled."
    }

    // ------------------------------------------------------------------ apps

    private fun squash(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    private fun launchableApps(): List<Pair<String, String>> {
        val pm = ctx.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, 0)
            .map { it.loadLabel(pm).toString() to it.activityInfo.packageName }
    }

    private fun findApp(query: String): Pair<String, String>? {
        val q = squash(query.removeSuffix(" app"))
        if (q.isEmpty()) return null
        val apps = launchableApps()
        return apps.firstOrNull { squash(it.first) == q }
            ?: apps.firstOrNull { squash(it.first).contains(q) }
            ?: apps.firstOrNull { squash(it.first).length >= 3 && q.contains(squash(it.first)) }
    }

    private fun startNewTask(intent: Intent) {
        ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun overlayHint(): String =
        if (Settings.canDrawOverlays(ctx)) "" else " If nothing opens, turn on Display over other apps for HexBot."

    private fun openApp(name: String): String {
        val app = findApp(name) ?: return "I couldn't find an app called $name."
        val launch = ctx.packageManager.getLaunchIntentForPackage(app.second)
            ?: return "I can't open ${app.first}."
        startNewTask(launch)
        return "Opening ${app.first}." + overlayHint()
    }

    private fun closeApp(name: String): String {
        val app = findApp(name) ?: return "I couldn't find an app called $name."
        startNewTask(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.second}"))
        )
        return "Android doesn't let apps close other apps. I opened ${app.first}'s info page. Tap Force stop."
    }

    // ------------------------------------------------------------------ calls

    private fun findNumber(name: String): String? {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null
        val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        val numberColumn = ContactsContract.CommonDataKinds.Phone.NUMBER
        val nameColumn = ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME
        ctx.contentResolver.query(
            uri,
            arrayOf(numberColumn),
            "$nameColumn LIKE ?",
            arrayOf("%$name%"),
            null,
        )?.use { c ->
            if (c.moveToFirst()) return c.getString(0)
        }
        return null
    }

    private fun call(who: String): String {
        val isNumber = who.replace(" ", "").matches(Regex("\\+?\\d{3,}"))
        val number = if (isNumber) who.replace(" ", "") else findNumber(who)
        if (number == null) {
            val hasContacts = ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
            return if (hasContacts) "I couldn't find $who in your contacts." else "I need Contacts permission to find $who. You can grant it in the HexBot app."
        }
        val canCall = ContextCompat.checkSelfPermission(ctx, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        val action = if (canCall) Intent.ACTION_CALL else Intent.ACTION_DIAL
        startNewTask(Intent(action, Uri.parse("tel:" + Uri.encode(number))))
        return if (canCall) "Calling $who." else "Opening the dialer for $who. Allow Phone permission in HexBot to call directly."
    }

    // ------------------------------------------------------------------ phone controls

    private fun volume(c: Command.Volume): String {
        val am = ctx.getSystemService(AudioManager::class.java)
        val stream = when (c.stream) {
            AudioStream.MEDIA -> AudioManager.STREAM_MUSIC
            AudioStream.RING -> AudioManager.STREAM_RING
            AudioStream.ALARM -> AudioManager.STREAM_ALARM
            AudioStream.NOTIFICATION -> AudioManager.STREAM_NOTIFICATION
        }
        val name = when (c.stream) {
            AudioStream.MEDIA -> "Media"
            AudioStream.RING -> "Ring"
            AudioStream.ALARM -> "Alarm"
            AudioStream.NOTIFICATION -> "Notification"
        }
        val max = am.getStreamMaxVolume(stream)
        val ui = AudioManager.FLAG_SHOW_UI
        return try {
            when (c.action) {
                VolumeAction.UP -> am.adjustStreamVolume(stream, AudioManager.ADJUST_RAISE, ui)
                VolumeAction.DOWN -> am.adjustStreamVolume(stream, AudioManager.ADJUST_LOWER, ui)
                VolumeAction.MUTE -> am.adjustStreamVolume(stream, AudioManager.ADJUST_MUTE, ui)
                VolumeAction.UNMUTE -> am.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, ui)
                VolumeAction.MAX -> am.setStreamVolume(stream, max, ui)
                VolumeAction.SET -> am.setStreamVolume(stream, Math.round(max * (c.percent ?: 50) / 100f), ui)
            }
            // Report what Android actually did, not what we asked for.
            val now = if (max > 0) Math.round(100f * am.getStreamVolume(stream) / max) else 0
            when (c.action) {
                VolumeAction.MUTE ->
                    if (am.isStreamMute(stream)) "$name muted." else "I asked Android to mute $name, but it's still at $now percent."
                VolumeAction.SET -> {
                    val want = c.percent ?: 50
                    if (Math.abs(now - want) > 12) "I asked for $want percent, but Android kept $name volume at $now percent."
                    else "$name volume is now $now percent."
                }
                else -> "$name volume is now $now percent."
            }
        } catch (e: SecurityException) {
            "Android won't let me change $name volume. It may need Do Not Disturb access for HexBot in system settings."
        }
    }

    private fun toggle(c: Command.Toggle): String = when (c.what) {
        Toggleable.FLASHLIGHT -> flashlight(c.on)
        Toggleable.BLUETOOTH -> {
            startNewTask(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            "Android doesn't let apps switch Bluetooth. I opened Bluetooth settings for you." + overlayHint()
        }
        Toggleable.WIFI, Toggleable.INTERNET -> {
            startNewTask(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY))
            "Android doesn't let apps switch Wi-Fi or data. I opened the internet panel for you." + overlayHint()
        }
    }

    private fun flashlight(on: Boolean): String {
        return try {
            val cm = ctx.getSystemService(CameraManager::class.java)
            val id = cm.cameraIdList.firstOrNull {
                cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return "This phone has no flashlight."
            cm.setTorchMode(id, on)
            if (on) "Flashlight on." else "Flashlight off."
        } catch (e: Exception) {
            "I couldn't control the flashlight."
        }
    }

    // ------------------------------------------------------------------ notifications

    private fun readNotifications(): String {
        val list = NotificationReader.recent(ctx.packageName)
        if (list == null) {
            startNewTask(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            return "I need notification access first. I opened the settings. Switch on HexBot."
        }
        if (list.isEmpty()) return "You have no new notifications."
        val n = list.size
        return "You have $n recent notification${if (n == 1) "" else "s"}. " + list.joinToString(". ")
    }

    // ------------------------------------------------------------------ internet search (no API key)

    private fun http(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("User-Agent", "HexBot/0.1 (open-source Android assistant)")
        }
        return conn.inputStream.bufferedReader().use { it.readText() }
    }

    private suspend fun search(query: String): String = withContext(Dispatchers.IO) {
        try {
            val q = URLEncoder.encode(query, "UTF-8")
            val found = JSONObject(
                http("https://en.wikipedia.org/w/api.php?action=query&list=search&srsearch=$q&srlimit=1&format=json")
            ).getJSONObject("query").getJSONArray("search")
            if (found.length() == 0) return@withContext webFallback(query)

            val title = found.getJSONObject(0).getString("title")
            val slug = URLEncoder.encode(title.replace(' ', '_'), "UTF-8")
            val extract = JSONObject(http("https://en.wikipedia.org/api/rest_v1/page/summary/$slug"))
                .optString("extract")
            if (extract.isBlank()) return@withContext webFallback(query)

            val short = extract
                .replace(Regex("\\s*\\([^)]*\\)"), "")
                .split(Regex("(?<=[.!?])\\s+"))
                .take(2)
                .joinToString(" ")
            "Here's what I found about $title: $short"
        } catch (e: Exception) {
            webFallback(query)
        }
    }

    private fun webFallback(query: String): String {
        startNewTask(Intent(Intent.ACTION_VIEW, Uri.parse("https://duckduckgo.com/?q=" + Uri.encode(query))))
        return "I couldn't find a quick answer, so I opened a web search for $query."
    }

    companion object {
        const val HELP = "I can set alarms and reminders, run a study timetable, tell the time and date, " +
            "open apps, call contacts, change the volume, use the flashlight, read your notifications, " +
            "and look things up. Try: Hey Hex, remind me to drink water in ten minutes."
    }
}
