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
import com.hexbot.app.HexLog
import com.hexbot.app.phone.CallAssistant
import com.hexbot.app.phone.LocationHelper
import com.hexbot.app.phone.PhoneControl
import com.hexbot.app.schedule.Reminder
import com.hexbot.app.schedule.Scheduler
import com.hexbot.app.schedule.Store
import com.hexbot.app.voice.NotificationReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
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

    private val messenger = Messenger(ctx)

    suspend fun handle(raw: String): Reply {
        val pending = Conversation.take()
        if (pending != null) {
            val parsed = CommandParser.parse(raw)
            when (pending) {
                is Conversation.ConfirmSend -> {
                    if (parsed is Command.Confirm) {
                        return if (parsed.yes) messenger.send(pending) else Reply("Okay, I won't send it.")
                    }
                    // Something else was said: forget the message and carry out the new command.
                }
                is Conversation.IncomingCall -> {
                    if (parsed is Command.Confirm) return CallAssistant.respond(ctx, pending, parsed.yes)
                }
                is Conversation.AwaitingSearch -> {
                    if (parsed is Command.Confirm && !parsed.yes) return Reply("Okay, cancelled.")
                    val q = CommandParser.splitWake(raw).second.ifBlank { raw }
                    return screenSearch(q)
                }
                is Conversation.AwaitingBody -> {
                    if (parsed is Command.Confirm && !parsed.yes) return Reply("Okay, cancelled.")
                    val body = CommandParser.splitWake(raw).second
                    if (body.isBlank()) {
                        Conversation.set(pending.copy(expiresAt = Conversation.expiry()))
                        return Reply("What should it say?", expectReply = true)
                    }
                    return messenger.confirm(pending.app, pending.recipient, body.replaceFirstChar { it.uppercase() })
                }
            }
            return runOrAsk(raw, parsed)
        }
        return runOrAsk(raw, CommandParser.parse(raw))
    }

    /** HexBot's own understanding first. Only if it has no idea does the optional AI helper get a go. */
    private suspend fun runOrAsk(raw: String, parsed: Command): Reply {
        if (parsed is Command.Unknown) {
            val said = CommandParser.splitWake(raw).second.ifBlank { raw }
            // 1) something the AI taught me before: no AI needed
            LearnedPhrases.match(store.learnedRules(), said)?.let { learned ->
                runAll(learned.split(LearnedPhrases.SEP))?.let { return it }
            }
            // 2) ask the AI helper (if the user set it up)
            askAi(said)?.let { return it }
        }
        return run(resolveAliases(parsed))
    }

    private suspend fun runAll(items: List<String>): Reply? {
        val replies = ArrayList<Reply>()
        for (item in items) {
            val c = resolveAliases(CommandParser.parse(item))
            if (c is Command.Unknown) continue
            replies += run(c)
        }
        if (replies.isEmpty()) return null
        return Reply(
            text = replies.joinToString("\n") { it.text },
            speech = replies.joinToString(" ") { it.speech },
            expectReply = replies.last().expectReply,
        )
    }

    private suspend fun askAi(said: String): Reply? {
        val key = store.aiKey ?: return null
        if (!store.aiEnabled) return null
        return when (val r = withContext(Dispatchers.IO) { AiBrain.ask(key, store.aiModel, said, store.honorific) }) {
            is AiBrain.Result.Answer -> Reply(r.text)
            is AiBrain.Result.Failed -> {
                HexLog.add("hex", "(debug) AI ${r.reason}: ${r.detail}")
                Reply(AiBrain.explain(r.reason))
            }
            is AiBrain.Result.Commands -> {
                val ok = r.items.all { CommandParser.parse(it) !is Command.Unknown }
                val reply = runAll(r.items)
                // Learn it, so next time (and for similar sentences) the AI isn't needed.
                if (ok && reply != null) {
                    LearnedPhrases.makeRule(said, r.items)?.let { store.addLearned(it) }
                }
                reply
            }
        }
    }

    private fun resolveAliases(c: Command): Command {
        val a = store.aliases()
        return when (c) {
            is Command.OpenApp -> Command.OpenApp(a[c.name.lowercase()] ?: c.name)
            is Command.CloseApp -> Command.CloseApp(a[c.name.lowercase()] ?: c.name)
            is Command.Call -> c.copy(who = a[c.who.lowercase()] ?: c.who)
            is Command.SendMessage -> c.copy(to = a[c.to.lowercase()] ?: c.to)
            else -> c
        }
    }

    suspend fun run(c: Command): Reply = when (c) {
        is Command.SetAlarm -> Reply(setAlarm(c))
        is Command.SetReminder -> Reply(setReminder(c))
        is Command.Timetable -> Reply(timetable(c))
        Command.CancelTimetable -> Reply(cancelTimetable())
        Command.TellTime -> Reply("It's " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("h:mm a")))
        Command.TellDate -> Reply("Today is " + LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy")))
        is Command.OpenApp -> Reply(openApp(c.name))
        is Command.CloseApp -> Reply(closeApp(c.name))
        is Command.Call -> if (c.via == CallVia.WHATSAPP) messenger.whatsappCall(c.who, c.video) else Reply(call(c.who))
        is Command.YouTube -> youtube(c)
        is Command.Volume -> volume(c).let { out ->
            // Anything after "[debug" is shown on screen but not spoken.
            val i = out.indexOf(" [debug")
            if (i < 0) Reply(out) else Reply(out, out.substring(0, i))
        }
        is Command.Toggle -> Reply(toggle(c))
        is Command.Search -> search(c.query)
        is Command.WebSearch -> webSearch(c.query)
        is Command.Summarize -> summarize(c.url)
        is Command.OpenUrl -> {
            startNewTask(Intent(Intent.ACTION_VIEW, Uri.parse(c.url)))
            Reply("Opening ${Links.host(c.url)}." + overlayHint())
        }
        is Command.Weather -> weather(c)
        Command.WhereAmI -> whereAmI()
        is Command.About -> about(c.topic)
        is Command.Spotify -> spotify(c)
        is Command.Media -> media(c.action)
        is Command.Screen -> screen(c)
        is Command.Calc -> Reply(c.answer + ".")
        is Command.Note -> note(c)
        is Command.Battery -> battery()
        is Command.Fun -> funStuff(c)
        is Command.Dial -> dial(c)
        is Command.SendMessage -> messenger.prepare(c)
        is Command.Confirm -> Reply(if (c.yes) "Yes to what? I'm not waiting on anything." else "Okay.")
        Command.ReadNotifications -> Reply(readNotifications())
        is Command.Learn -> {
            store.putAlias(c.alias, c.target)
            Reply("Got it. When you say ${c.alias}, I'll use ${c.target}.")
        }
        Command.Help -> Reply(HELP)
        is Command.NeedInfo -> Reply(c.question)
        is Command.Unknown -> Reply("Sorry, I didn't get that. Say help to hear what I can do.")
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

    /** The app list is slow to build (every app's name is loaded), so keep it for a while instead of rebuilding per command. */
    private fun launchableApps(force: Boolean = false): List<Pair<String, String>> {
        val cached = appCache
        val now = System.currentTimeMillis()
        if (!force && cached != null && now - appCacheAt < 10 * 60_000L) return cached
        val pm = ctx.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val fresh = pm.queryIntentActivities(intent, 0)
            .map { it.loadLabel(pm).toString() to it.activityInfo.packageName }
        appCache = fresh
        appCacheAt = now
        return fresh
    }

    private fun findApp(query: String): Pair<String, String>? {
        val q = squash(query.removeSuffix(" app"))
        if (q.isEmpty()) return null
        fun look(apps: List<Pair<String, String>>) =
            apps.firstOrNull { squash(it.first) == q }
                ?: apps.firstOrNull { squash(it.first).contains(q) }
                ?: apps.firstOrNull { squash(it.first).length >= 3 && q.contains(squash(it.first)) }
        // Not in the saved list? An app may have just been installed: look once more with a fresh list.
        return look(launchableApps()) ?: look(launchableApps(force = true))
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

    private suspend fun closeApp(name: String): String {
        val app = findApp(name) ?: return "I couldn't find an app called $name."
        if (app.second == ctx.packageName) return "I'd rather not close myself. Use the Stop button on the home screen."
        return PhoneControl.forceStop(ctx, app.second, app.first)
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

    private suspend fun volume(c: Command.Volume): String {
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
        val target = Math.round(max * (c.percent ?: 50) / 100f)
        return try {
            // After you speak, the phone's speech service can still be restoring its own volume for a moment,
            // which undoes our change. Wait a beat, then apply, check, and re-apply if Android didn't keep it.
            delay(300)
            val before = am.getStreamVolume(stream)
            fun apply() {
                when (c.action) {
                    VolumeAction.UP -> am.adjustStreamVolume(stream, AudioManager.ADJUST_RAISE, ui)
                    VolumeAction.DOWN -> am.adjustStreamVolume(stream, AudioManager.ADJUST_LOWER, ui)
                    VolumeAction.MUTE -> am.adjustStreamVolume(stream, AudioManager.ADJUST_MUTE, ui)
                    VolumeAction.UNMUTE -> am.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, ui)
                    VolumeAction.MAX -> am.setStreamVolume(stream, max, ui)
                    VolumeAction.SET -> am.setStreamVolume(stream, target, ui)
                }
            }
            fun satisfied(): Boolean {
                val cur = am.getStreamVolume(stream)
                return when (c.action) {
                    VolumeAction.UP -> cur > before || cur == max
                    VolumeAction.DOWN -> cur < before || cur == 0
                    VolumeAction.MUTE -> am.isStreamMute(stream)
                    VolumeAction.UNMUTE -> !am.isStreamMute(stream)
                    VolumeAction.MAX -> cur == max
                    VolumeAction.SET -> cur == target
                }
            }
            apply()
            var tries = 0
            while (tries < 3) {
                delay(400)
                if (satisfied()) break
                apply()
                tries++
            }
            // Still not right? Try pressing "volume up/down" step by step instead of jumping.
            if (c.action == VolumeAction.SET && !satisfied()) {
                var guard = 0
                while (am.getStreamVolume(stream) != target && guard < max + 2) {
                    val cur = am.getStreamVolume(stream)
                    am.adjustStreamVolume(stream, if (cur < target) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, 0)
                    delay(150)
                    if (am.getStreamVolume(stream) == cur) break
                    guard++
                }
            }
            var via = "app"
            if (!satisfied()) {
                // Some phones only obey volume changes from the Accessibility service: try through it.
                val svc = com.hexbot.app.phone.HexAccessibilityService.instance
                val am2 = svc?.getSystemService(AudioManager::class.java)
                if (am2 != null) {
                    try {
                        repeat(2) {
                            when (c.action) {
                                VolumeAction.SET -> am2.setStreamVolume(stream, target, ui)
                                VolumeAction.MAX -> am2.setStreamVolume(stream, max, ui)
                                VolumeAction.UP -> am2.adjustStreamVolume(stream, AudioManager.ADJUST_RAISE, ui)
                                VolumeAction.DOWN -> am2.adjustStreamVolume(stream, AudioManager.ADJUST_LOWER, ui)
                                VolumeAction.MUTE -> am2.adjustStreamVolume(stream, AudioManager.ADJUST_MUTE, ui)
                                VolumeAction.UNMUTE -> am2.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, ui)
                            }
                            delay(500)
                        }
                        if (satisfied()) via = "accessibility"
                    } catch (e: Exception) {
                        via = "accessibility-failed"
                    }
                }
            }
            // Bluetooth earbuds/speakers (or the phone's own volume panel) can swallow app-made volume changes.
            // Try the same route the physical volume buttons use, then the playing app's media controller.
            var trail = "set"
            fun dirFor(cur: Int) = when (c.action) {
                VolumeAction.SET -> if (cur < target) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
                VolumeAction.UP, VolumeAction.MAX -> AudioManager.ADJUST_RAISE
                else -> AudioManager.ADJUST_LOWER
            }
            suspend fun stepWith(step: (Int) -> Unit) {
                if (c.action == VolumeAction.MUTE || c.action == VolumeAction.UNMUTE) {
                    step(if (c.action == VolumeAction.MUTE) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE)
                    delay(400)
                    return
                }
                var guard = 0
                while (!satisfied() && guard < max + 2) {
                    val cur = am.getStreamVolume(stream)
                    step(dirFor(cur))
                    delay(300)
                    if (am.getStreamVolume(stream) == cur) break
                    guard++
                }
            }
            if (!satisfied()) {
                trail += ">keys"
                try { stepWith { d -> am.adjustSuggestedStreamVolume(d, stream, ui) } } catch (e: Exception) { trail += "(err)" }
                if (satisfied()) via = "keys"
            }
            if (!satisfied()) {
                trail += ">controller"
                try {
                    val msm = ctx.getSystemService(android.media.session.MediaSessionManager::class.java)
                    val ctl = msm.getActiveSessions(android.content.ComponentName(ctx, NotificationReader::class.java)).firstOrNull()
                    if (ctl != null) stepWith { d -> ctl.adjustVolume(d, ui) } else trail += "(no session)"
                } catch (e: Exception) { trail += "(err)" }
                if (satisfied()) via = "controller"
            }
            var diag = ""
            if (!satisfied()) {
                diag = " [debug: trail=$trail before=$before target=$target now=${am.getStreamVolume(stream)} max=$max mode=${am.mode} " +
                    "fixed=${am.isVolumeFixed} appVisible=${AppState.visible} output=${am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).joinToString(",") { it.type.toString() }}]"
                HexLog.add(
                    "hex",
                    "(debug) volume stream=${c.stream} before=$before target=$target now=${am.getStreamVolume(stream)} max=$max " +
                        "audioMode=${am.mode} fixed=${am.isVolumeFixed} ringer=${am.ringerMode} appVisible=${AppState.visible}",
                )
            }
            // Report what Android actually did, not what we asked for.
            val now = if (max > 0) Math.round(100f * am.getStreamVolume(stream) / max) else 0
            when (c.action) {
                VolumeAction.MUTE ->
                    if (am.isStreamMute(stream)) "$name muted." else "I asked Android to mute $name, but it's still at $now percent."
                VolumeAction.SET -> {
                    val want = c.percent ?: 50
                    if (Math.abs(now - want) > 12) "I asked for $want percent, but Android kept $name volume at $now percent.$diag"
                    else "$name volume is now $now percent."
                }
                else -> "$name volume is now $now percent."
            }
        } catch (e: SecurityException) {
            "Android won't let me change $name volume. It may need Do Not Disturb access for HexBot in system settings."
        }
    }

    private suspend fun toggle(c: Command.Toggle): String =
        if (c.what == Toggleable.FLASHLIGHT) flashlight(c.on) else PhoneControl.toggle(ctx, c.what, c.on)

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
        return (if (n == 1) "You have one new notification. " else "You have $n new notifications. ") + list.joinToString(" ")
    }

    // ------------------------------------------------------------------ internet (no API keys)

    private fun short(text: String, sentences: Int) = text
        .replace(Regex("\\s*\\([^)]*\\)"), "")
        .split(Regex("(?<=[.!?])\\s+"))
        .take(sentences)
        .joinToString(" ")

    /** "Who is / what is …": Wikipedia first, then a real web search. */
    private suspend fun search(query: String): Reply = withContext(Dispatchers.IO) {
        try {
            val q = URLEncoder.encode(query, "UTF-8")
            val found = JSONObject(
                Net.get("https://en.wikipedia.org/w/api.php?action=query&list=search&srsearch=$q&srlimit=1&format=json")
            ).getJSONObject("query").getJSONArray("search")
            if (found.length() == 0) return@withContext webSearch(query)

            val title = found.getJSONObject(0).getString("title")
            val slug = URLEncoder.encode(title.replace(' ', '_'), "UTF-8")
            val extract = JSONObject(Net.get("https://en.wikipedia.org/api/rest_v1/page/summary/$slug")).optString("extract")
            if (extract.isBlank()) return@withContext webSearch(query)
            Reply("Here's what I found about $title: ${short(extract, 2)}")
        } catch (e: Exception) {
            webSearch(query)
        }
    }

    /** Searches the web, opens the best pages, and tells you the gist. */
    private suspend fun webSearch(query: String): Reply = withContext(Dispatchers.IO) {
        val hits = try { WebScraper.search(query) } catch (e: Exception) { emptyList() }
        if (hits.isEmpty()) return@withContext webFallback(query)

        for (hit in hits.filter { !Links.skippable(it.url) }.take(3)) {
            val page = try { WebScraper.read(hit.url) } catch (e: Exception) { null } ?: continue
            val gist = Summarizer.summarize(page.text, 3)
            if (gist.length < 120) continue
            val host = Links.host(hit.url)
            val others = hits.filter { it.url != hit.url }.take(2).joinToString("\n") { "• ${it.title} (${Links.host(it.url)})" }
            return@withContext Reply(
                text = "From $host: $gist\n\nSource: ${hit.url}" + if (others.isNotEmpty()) "\n\nAlso:\n$others" else "",
                speech = "According to $host: $gist",
            )
        }
        val snippets = hits.take(3).map { it.snippet }.filter { it.isNotBlank() }
        if (snippets.isEmpty()) return@withContext webFallback(query)
        Reply(
            text = snippets.joinToString(" ") + "\n\nSource: ${hits.first().url}",
            speech = "Here's what the web says: " + snippets.first(),
        )
    }

    private suspend fun summarize(url: String): Reply = withContext(Dispatchers.IO) {
        try {
            val page = WebScraper.read(url)
            val gist = Summarizer.summarize(page.text, 4)
            if (gist.isBlank()) return@withContext Reply("I opened ${Links.host(url)} but couldn't find readable text on it.")
            val title = page.title.ifBlank { Links.host(url) }
            Reply(text = "$title\n\n$gist", speech = "Here's the gist of $title: $gist")
        } catch (e: Exception) {
            Reply("I couldn't read that page.")
        }
    }

    private fun webFallback(query: String): Reply {
        startNewTask(Intent(Intent.ACTION_VIEW, Uri.parse("https://duckduckgo.com/?q=" + Uri.encode(query))))
        return Reply("I couldn't read results myself, so I opened a web search for $query.")
    }

    // ------------------------------------------------------------------ YouTube

    private fun firstVideoId(query: String): String? {
        val q = URLEncoder.encode(query, "UTF-8")
        // sp=EgIQAQ== limits results to videos (no channels or playlists)
        val html = Net.get("https://www.youtube.com/results?search_query=$q&sp=EgIQAQ%253D%253D", Net.BROWSER_UA)
        return Regex("\"videoId\":\"([A-Za-z0-9_-]{11})\"").find(html)?.groupValues?.get(1)
    }

    private suspend fun youtube(c: Command.YouTube): Reply = withContext(Dispatchers.IO) {
        if (c.play) {
            val id = try { firstVideoId(c.query) } catch (e: Exception) { null }
            if (id != null) {
                try {
                    startNewTask(Intent(Intent.ACTION_VIEW, Uri.parse("vnd.youtube:$id")))
                } catch (e: Exception) {
                    startNewTask(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=$id")))
                }
                return@withContext Reply("Playing ${c.query} on YouTube." + overlayHint())
            }
        }
        try {
            startNewTask(
                Intent(Intent.ACTION_SEARCH).setPackage("com.google.android.youtube").putExtra("query", c.query)
            )
        } catch (e: Exception) {
            startNewTask(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(c.query))))
        }
        Reply(
            (if (c.play) "I couldn't pick a video myself, so here are the YouTube results for ${c.query}."
            else "Showing YouTube results for ${c.query}.") + overlayHint()
        )
    }

    // ------------------------------------------------------------------ music (Spotify & media keys)

    private val spotifyPkg = "com.spotify.music"

    private fun mediaKey(code: Int) {
        val am = ctx.getSystemService(AudioManager::class.java)
        am.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, code))
        am.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, code))
    }

    // ------------------------------------------------------------------ fast screen controls

    private val needPhoneControl = "Turn on Phone control in Setup first. After updating HexBot, switch it off and on once."

    /** Quick controls answer silently (no talking) and keep listening, so you can chain "scroll down", "scroll down", "zoom in". */
    private fun quick(ok: Boolean, text: String, fail: String = "I couldn't do that here."): Reply =
        if (ok) Reply(text, speech = "", expectReply = true) else Reply(fail)

    private suspend fun screenSearch(q: String): Reply {
        val svc = com.hexbot.app.phone.HexAccessibilityService.instance ?: return Reply(needPhoneControl)
        val why = svc.searchInApp(q)
        return if (why.isEmpty()) quick(true, "Searched for $q.") else Reply(why)
    }

    private suspend fun screen(c: Command.Screen): Reply {
        val svc = com.hexbot.app.phone.HexAccessibilityService.instance ?: return Reply(needPhoneControl)
        return when (c.action) {
            ScreenAction.SCREENSHOT -> quick(svc.globalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT), "Screenshot taken.", "This phone won't let me take a screenshot.")
            ScreenAction.LOCK -> if (svc.globalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)) Reply("Locked.", speech = "") else Reply("This phone won't let me lock the screen.")
            ScreenAction.NOTIFICATIONS -> quick(svc.globalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS), "Notifications.")
            ScreenAction.QUICK_SETTINGS -> quick(svc.globalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS), "Quick settings.")
            ScreenAction.SCROLL_DOWN -> quick(svc.scroll(true), "Scrolled down.")
            ScreenAction.SCROLL_UP -> quick(svc.scroll(false), "Scrolled up.")
            ScreenAction.ZOOM_IN -> quick(svc.zoom(true), "Zoomed in.")
            ScreenAction.ZOOM_OUT -> quick(svc.zoom(false), "Zoomed out.")
            ScreenAction.BACK -> quick(svc.globalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK), "Back.")
            ScreenAction.HOME -> quick(svc.globalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME), "Home.")
            ScreenAction.RECENTS -> quick(svc.globalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_RECENTS), "Recent apps.")
            ScreenAction.PLAY_RESULT -> quick(svc.tapResult(c.n ?: 1), "Opened result ${c.n ?: 1}.", "I couldn't find result ${c.n ?: 1} on this screen.")
            ScreenAction.SEARCH_IN_APP -> {
                val q = c.text
                if (q == null) {
                    val why = svc.searchInApp(null)
                    if (why.isNotEmpty()) Reply(why)
                    else {
                        Conversation.set(Conversation.AwaitingSearch(Conversation.expiry()))
                        Reply("What should I search for?", expectReply = true)
                    }
                } else screenSearch(q)
            }
        }
    }

    // ------------------------------------------------------------------ everyday helpers

    private fun note(c: Command.Note): Reply = when (c.action) {
        NoteAction.ADD -> {
            store.addNote(c.text.orEmpty())
            Reply("Noted: ${c.text}")
        }
        NoteAction.CLEAR -> {
            store.clearNotes()
            Reply("All notes cleared.")
        }
        NoteAction.READ -> {
            val all = store.notes()
            if (all.isEmpty()) Reply("You have no notes.")
            else {
                val last = all.takeLast(5).reversed()
                Reply(
                    (if (all.size == 1) "You have one note. " else "You have ${all.size} notes. Latest first. ") +
                        last.mapIndexed { i, n -> "${i + 1}: $n." }.joinToString(" ")
                )
            }
        }
    }

    private fun battery(): Reply {
        val bm = ctx.getSystemService(android.os.BatteryManager::class.java)
        val level = bm.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
        if (level <= 0) return Reply("I couldn't read the battery.")
        val charging = bm.isCharging
        return Reply("Battery is at $level percent" + (if (charging) " and charging." else ".") +
            if (!charging && level <= 15) " That's low, maybe plug in." else "")
    }

    private val jokes = listOf(
        "Why don't programmers like nature? It has too many bugs.",
        "I told my phone I needed space. Now it won't stop showing me storage warnings.",
        "Why did the scarecrow win an award? He was outstanding in his field.",
        "I would tell you a UDP joke, but you might not get it.",
        "Why did the developer go broke? He used up all his cache.",
        "What do you call a fake noodle? An impasta.",
        "Why was the computer cold? It left its Windows open.",
        "I asked my assistant for a joke about time. It said, give me a second.",
        "Why do Java developers wear glasses? Because they don't C sharp.",
        "What's a robot's favourite snack? Microchips.",
    )

    private fun funStuff(c: Command.Fun): Reply {
        val r = java.util.Random()
        return when (c.kind) {
            FunKind.COIN -> Reply(if (r.nextBoolean()) "Heads." else "Tails.")
            FunKind.DICE -> {
                val n = (c.a ?: 1).coerceIn(1, 6)
                val rolls = List(n) { r.nextInt(6) + 1 }
                Reply(if (n == 1) "You rolled a ${rolls[0]}." else "You rolled ${rolls.joinToString(", ")}. Total ${rolls.sum()}.")
            }
            FunKind.JOKE -> Reply(jokes[r.nextInt(jokes.size)])
            FunKind.RANDOM -> {
                val lo = c.a ?: 1
                val hi = c.b ?: 100
                Reply("${lo + r.nextInt(hi - lo + 1)}.")
            }
        }
    }

    private fun dial(c: Command.Dial): Reply {
        val tel = Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + c.number))
        val generic = c.app == null || Regex("phone|dialer|dialler|calling|call app|keypad|contacts", RegexOption.IGNORE_CASE).containsMatchIn(c.app)
        if (generic) {
            startNewTask(tel)
            return Reply("Dialing ${c.number}.", speech = "Dialing.")
        }
        val app = findApp(c.app!!) ?: return Reply("I couldn't find an app called ${c.app}.")
        tel.setPackage(app.second)
        if (tel.resolveActivity(ctx.packageManager) != null) {
            startNewTask(tel)
            return Reply("Dialing ${c.number} in ${app.first}.", speech = "Dialing.")
        }
        val launch = ctx.packageManager.getLaunchIntentForPackage(app.second) ?: return Reply("I can't open ${app.first}.")
        startNewTask(launch)
        return Reply("Opened ${app.first}, but it can't take a number from me. Dial ${c.number} yourself.")
    }

    private fun media(a: MediaAction): Reply {
        when (a) {
            MediaAction.PLAY -> mediaKey(android.view.KeyEvent.KEYCODE_MEDIA_PLAY)
            MediaAction.PAUSE -> mediaKey(android.view.KeyEvent.KEYCODE_MEDIA_PAUSE)
            MediaAction.NEXT -> mediaKey(android.view.KeyEvent.KEYCODE_MEDIA_NEXT)
            MediaAction.PREVIOUS -> mediaKey(android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS)
        }
        return Reply(
            when (a) {
                MediaAction.PLAY -> "Resuming."
                MediaAction.PAUSE -> "Paused."
                MediaAction.NEXT -> "Next song."
                MediaAction.PREVIOUS -> "Previous song."
            }
        )
    }

    /** What [pkg] is playing right now: ("title artist album", isPlaying). Needs notification access; null if unknown. */
    private fun nowPlaying(pkg: String): Pair<String, Boolean>? = try {
        val msm = ctx.getSystemService(android.media.session.MediaSessionManager::class.java)
        val cn = android.content.ComponentName(ctx, NotificationReader::class.java)
        msm.getActiveSessions(cn).firstOrNull { it.packageName == pkg }?.let { sess ->
            val m = sess.metadata
            val text = listOfNotNull(
                m?.getString(android.media.MediaMetadata.METADATA_KEY_TITLE),
                m?.getString(android.media.MediaMetadata.METADATA_KEY_ARTIST),
                m?.getString(android.media.MediaMetadata.METADATA_KEY_ALBUM),
            ).joinToString(" ")
            text to (sess.playbackState?.state == android.media.session.PlaybackState.STATE_PLAYING)
        }
    } catch (e: Exception) {
        null
    }

    private fun spotifyInstalled() = try {
        ctx.packageManager.getPackageInfo(spotifyPkg, 0)
        true
    } catch (e: Exception) {
        false
    }

    private fun openLikedSongs(): Reply {
        val svc = com.hexbot.app.phone.HexAccessibilityService.instance
        svc?.armPlay(spotifyPkg)
        startNewTask(Intent(Intent.ACTION_VIEW, Uri.parse("spotify:collection:tracks")).setPackage(spotifyPkg))
        return Reply(
            if (svc != null) "Opening your Liked Songs on Spotify." + overlayHint()
            else "Opened your Liked Songs on Spotify. Tap play. (Phone control in Setup can press it for you.)" + overlayHint()
        )
    }

    private suspend fun spotify(c: Command.Spotify): Reply {
        if (!spotifyInstalled()) return Reply("Spotify isn't installed on this phone.")
        if (c.kind == SpotifyKind.LIKED) return openLikedSongs()
        val am = ctx.getSystemService(AudioManager::class.java)

        val q = c.query
        if (q != null && c.kind == SpotifyKind.SEARCH) {
            // Only when asked to search: show the results, don't play.
            startNewTask(Intent(Intent.ACTION_VIEW, Uri.parse("spotify:search:" + Uri.encode(q))).setPackage(spotifyPkg))
            return Reply("Searching Spotify for $q.")
        }
        if (q != null) {
            val before = nowPlaying(spotifyPkg)
            val canVerify = before != null || nowPlaying(spotifyPkg) != null
            // Plain search (no album/artist filter), then pick the closest-named result and play it.
            startNewTask(Intent(Intent.ACTION_VIEW, Uri.parse("spotify:search:" + Uri.encode(q))).setPackage(spotifyPkg))
            val svc = com.hexbot.app.phone.HexAccessibilityService.instance
                ?: return Reply("Spotify is showing results for $q. Turn on Phone control in Setup so I can play it for you." + overlayHint())

            fun started(): Boolean {
                val now = nowPlaying(spotifyPkg) ?: return false
                return now.second && now.first != before?.first
            }
            val seen = svc.playBestMatch(q, canVerify) { started() }
            if (!canVerify) return Reply("Asked Spotify to play $q.")
            if (started()) return Reply("Playing $q on Spotify.")
            HexLog.add("hex", "(debug) Spotify screen: $seen | before=${before?.first} now=${nowPlaying(spotifyPkg)?.first}")
            return Reply("Spotify is showing $q but I couldn't start it. Tap it once." + overlayHint())
        }

        // No song named: carry on with whatever was playing last, else Liked Songs.
        val launch = ctx.packageManager.getLaunchIntentForPackage(spotifyPkg)
            ?: return Reply("I couldn't open Spotify.")
        startNewTask(launch)
        delay(2500)
        mediaKey(android.view.KeyEvent.KEYCODE_MEDIA_PLAY)
        delay(1800)
        return if (am.isMusicActive) Reply("Resuming Spotify.") else openLikedSongs()
    }

    // ------------------------------------------------------------------ who HexBot is

    private fun myVersion(): String = try {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "unknown"
    } catch (e: Exception) {
        "unknown"
    }

    private suspend fun about(topic: AboutTopic): Reply = withContext(Dispatchers.IO) {
        val mine = myVersion()
        when (topic) {
            AboutTopic.CREATOR -> Reply(
                "I was created by Aarush. I'm open source: github.com/aarush-soni/HexBot.",
                "I was created by Aarush. I'm open source on GitHub.",
            )
            AboutTopic.WHO -> Reply(
                "I'm HexBot, a free, open-source voice assistant for Android. Say “Hey Hex” and then a command. " +
                    "I was created by Aarush. I'm version $mine."
            )
            AboutTopic.VERSION -> {
                val latest = try {
                    JSONObject(Net.get("https://api.github.com/repos/aarush-soni/HexBot/releases/latest")).getString("tag_name")
                } catch (e: Exception) {
                    null
                }
                val clean = latest?.removePrefix("v")
                Reply(
                    when {
                        clean == null -> "I'm HexBot version $mine. I couldn't check GitHub for a newer one right now."
                        clean == mine -> "I'm HexBot version $mine, and that's the latest release."
                        else -> "I'm HexBot version $mine. The latest release on GitHub is $clean, so there may be an update at github.com/aarush-soni/HexBot/releases."
                    }
                )
            }
        }
    }

    // ------------------------------------------------------------------ weather & location

    private suspend fun weather(c: Command.Weather): Reply = withContext(Dispatchers.IO) {
        try {
            val spot: WeatherService.Spot = if (c.place != null) {
                WeatherService.geocode(c.place) ?: return@withContext Reply("I couldn't find a place called ${c.place}.")
            } else {
                val loc = LocationHelper.current(ctx) ?: return@withContext Reply(LocationHelper.problem(ctx))
                val name = LocationHelper.describe(ctx, loc.latitude, loc.longitude)?.city ?: "your location"
                WeatherService.Spot(name, loc.latitude, loc.longitude)
            }
            Reply(WeatherService.forecast(spot, c.tomorrow))
        } catch (e: Exception) {
            Reply("I couldn't get the weather. Check your internet connection and try again.")
        }
    }

    private suspend fun whereAmI(): Reply = withContext(Dispatchers.IO) {
        val loc = LocationHelper.current(ctx) ?: return@withContext Reply(LocationHelper.problem(ctx))
        val place = LocationHelper.describe(ctx, loc.latitude, loc.longitude)
        val coords = String.format(java.util.Locale.US, "%.5f, %.5f", loc.latitude, loc.longitude)
        val accuracy = if (loc.hasAccuracy()) " Accuracy is about ${Math.round(loc.accuracy)} metres." else ""
        if (place == null) {
            Reply("I know your coordinates ($coords) but couldn't turn them into an address. Check your internet connection.")
        } else {
            Reply(text = "You're near ${place.line}.$accuracy\n($coords)", speech = "You're near ${place.line}.$accuracy")
        }
    }

    companion object {
        @Volatile private var appCache: List<Pair<String, String>>? = null
        @Volatile private var appCacheAt = 0L

        const val HELP = "I can set alarms and reminders, run a study timetable, tell the time and date, " +
            "open and close apps, call contacts, send WhatsApp, SMS and email, switch Wi-Fi, Bluetooth, mobile data and airplane mode, " +
            "change the volume, use the flashlight, read your notifications, tell you the weather, tell you where you are, " +
            "search the web and summarize pages. Try: Hey Hex, what's the weather."
    }
}
