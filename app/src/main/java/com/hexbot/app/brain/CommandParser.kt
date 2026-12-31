package com.hexbot.app.brain

import java.time.LocalDateTime

/** Turns what you said into a [Command]. Pure Kotlin, so it is easy to test. */
object CommandParser {
    private fun re(p: String) = Regex(p)

    private val GREETINGS = setOf("hey", "hay", "hi", "hello", "okay", "ok")
    private val JUNK = setOf("the", "a", "uh", "um", "so", "and", "oh")
    private val VOLUME_WORD = re("\\bvolume\\b")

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
    private val CALL = re("^(?:please )?(?:(video|voice) )?(?:call|phone|dial)\\s+(.+)$")
    private val WA_CALL = re("^(?:please )?(?:(?:make|place|give|start)(?: a| an)? )?whatsapp (video |voice )?call(?: to| for)?\\s+(.+)$")
    private val CALL_TRAIL_WA = re("\\s+(?:on|via|using|through|over|in|with)\\s+whatsapp$")
    private val YT_A = re("^(?:please )?(search|find|look up|look for|watch|play|show me)\\s+(?:for\\s+)?(.+?)\\s+(?:on|in|at|from)\\s+youtube\\b.*$")
    private val YT_B = re("^(?:please )?(?:open youtube and |youtube )?(search|find|play|look up)(?: on)?(?: youtube)?(?: for)?\\s+(.+)$")
    private val YT_B_OK = re("^(?:please )?(?:(?:search|find|play|look up)(?: on)? youtube\\b|open youtube and |youtube (?:search|play)\\b)")
    private val VOLUME = re("\\b(?:volume|mute|unmute|louder|quieter)\\b")
    private val TOGGLE_NOUN = re("\\b(?:wifi|bluetooth|internet|mobile data|cellular data|data|airplane mode|aeroplane mode|flight mode|flashlight|torch)\\b")
    private val ON_OFF = re("\\b(?:on|off|enable|disable|disabled|stop)\\b")
    private val OFF_WORD = re("\\b(?:off|disable|disabled|stop)\\b")
    private val NOTIF = re("\\bnotifications?\\b")
    private val NOTIF_ASK = re("\\b(?:read|check|show|any|what|tell|my)\\b")
    private val SEARCH = re(
        "^(?:find out(?: about)?|tell me about|who is|who was|what is|what are|what was|define|explain)\\s+(.+)$"
    )
    private val WEB = re(
        "^(?:please )?(?:(?:web )?search(?: the)?(?: web| internet| online)?(?: for| about)?|google|look up|lookup|" +
            "(?:latest )?news (?:about|on|of)|search news (?:about|on|for))\\s+(.+)$"
    )
    private val NEWS = re("^(?:what(?:'s| is) the |tell me the |read the |give me the )?(?:latest |today's |todays )?news(?: today)?$")

    private val WEATHER = re(
        "\\b(?:weather|forecast|temperature)\\b|\\bis it (?:going to |gonna )?(?:rain|raining|snow|snowing|hot|cold|sunny|cloudy)\\b|" +
            "\\bwill it (?:rain|snow)\\b|\\bhow (?:hot|cold|warm)\\b"
    )
    private val WEATHER_PLACE_IN = re(".*\\b(?:in|at|near|around)\\s+(.+)$")
    private val WEATHER_PLACE_FOR = re(".*\\b(?:for|of)\\s+(.+)$")
    private val TRAIL_TIME = re("\\s+(?:today|tomorrow|tonight|now|right now|currently|please|this (?:morning|evening|afternoon)|outside)$")
    private val HERE = setOf("", "here", "my location", "my current location", "current location", "my city", "my place", "outside",
        "there", "today", "tomorrow", "tonight", "now", "the", "me", "my area", "this place")
    private val WHERE_AM_I = re(
        "\\bwhere (?:am i|are we|i am|we are)\\b|\\b(?:my|current) (?:current )?(?:location|address)\\b|" +
            "\\bwhere is this(?: place)?\\b|\\b(?:which|what) (?:city|place|area|town) (?:am i|is this|are we)\\b|" +
            "\\bwhat(?:'s| is) this place\\b"
    )

    private val ABOUT_CREATOR = re("\\bwho (?:made|created|built|developed|programmed|designed|coded) you\\b|\\bwho(?:'s| is) your (?:creator|developer|maker|owner|author|builder)\\b|\\bwho owns you\\b")
    private val ABOUT_VERSION = re("\\b(?:what|which)(?:'s| is)? (?:is )?(?:your |the )?(?:latest |current |newest )?version\\b|\\byour (?:latest |current )?version\\b|\\b(?:latest|newest) version\\b|\\bare you up to date\\b|\\bcheck for (?:an )?updates?\\b|\\bis there an update\\b")
    private val ABOUT_WHO = re("\\bwhat(?:'s| is) your name\\b|\\bwho are you\\b|\\bwhat are you\\b|\\bintroduce yourself\\b|\\btell me about yourself\\b|\\bwhat should i call you\\b")

    private val MEDIA_PAUSE = re("^(?:pause|pause (?:the )?(?:music|song|playback|video)|stop (?:the )?(?:music|song|playback))$")
    private val MEDIA_NEXT = re("^(?:next|skip|next (?:song|track)|skip (?:this )?(?:song|track))$")
    private val MEDIA_PREV = re("^(?:previous|previous (?:song|track)|go back(?: a song)?|last song)$")
    private val MEDIA_PLAY = re("^(?:resume|resume (?:the )?(?:music|song|playback)|continue (?:the )?music|unpause)$")
    private const val NUMW = "(?:\\d{1,2}|one|two|three|four|five|six|seven|eight|nine|ten)"
    private const val ORDW = "(?:first|second|third|fourth|fifth|sixth|seventh|eighth|ninth|tenth|1st|2nd|3rd|4th|5th|6th|7th|8th|9th|10th)"
    private val SHOT = re("^(?:please )?(?:take (?:a )?|capture (?:a )?)?screenshot$|^(?:please )?(?:take|capture) a screen shot$")
    private val LOCK = re("^(?:please )?lock (?:the |my )?(?:screen|phone)$|^lock$|^turn off (?:the |my )?screen$")
    private val NOTIF_SHADE = re("^(?:please )?(?:open|pull down|show) (?:the |my )?notifications? (?:panel|shade|bar|tray)$|^(?:please )?(?:open|pull down) (?:the |my )?notifications?$")
    private val QUICK_SET = re("^(?:please )?(?:open|show|pull down) (?:the )?quick settings$")
    private val SCROLL_DOWN = re("^(?:please )?(?:scroll|swipe|page|go|move) down(?: a (?:bit|little|lot))?$|^next page$")
    private val SCROLL_UP = re("^(?:please )?(?:scroll|swipe|page|go|move) up(?: a (?:bit|little|lot))?$|^previous page$")
    private val ZOOM_IN = re("^(?:please )?zoom in(?: a (?:bit|little|lot)| more)?$")
    private val ZOOM_OUT = re("^(?:please )?zoom out(?: a (?:bit|little|lot)| more)?$")
    private val GO_BACK = re("^(?:please )?(?:go back|back)$")
    private val GO_HOME = re("^(?:please )?(?:go home|home screen|go to (?:the )?home screen)$")
    private val GO_RECENTS = re("^(?:please )?(?:recent apps|recents|show recent apps|show recents)$")
    private val SEARCH_APP1 = re("^(?:please )?search (?:for )?(.+?) (?:in|on|inside) (?:this|the|current|the current) app$")
    private val SEARCH_APP2 = re("^(?:please )?search (?:in )?(?:this|the|current|the current) app (?:for )?(.+)$")
    private val SEARCH_HERE = re("^(?:please )?search (?:for )?(.+?) here$")
    private val SEARCH_BARE = re("^(?:please )?search (?:this|here|in (?:this|the) app|in app)$")
    private val RESULT_NUM = re("^(?:please )?(?:play|open|select|tap|click|choose|watch) (?:the )?(?:result|video|song|item|link|number|no)\\s*(?:number|no)?\\s*($NUMW)$")
    private val RESULT_ORD = re("^(?:please )?(?:play|open|select|tap|click|choose|watch) (?:the )?($ORDW)(?: (?:result|video|song|item|link|one|1))?$")
    private val DIAL_APP = re("^(?:please )?(?:open|launch|start) (?:the )?(.+?) (?:and|then) (?:dial|call|type|enter) (.+)$")
    private val DIAL_ONLY = re("^(?:please )?dial (.+)$")
    private val SPOTIFY_ANY = re("^(?:please )?(?:play spotify|resume spotify|spotify|play (?:some |my )?(?:music|songs?)|play something|play a song)$")
    private val SPOTIFY_ON = re("^(?:please )?(?:play|put on|start playing)\\s+(.+?)\\s+(?:on|in|using|with|from)\\s+spotify$")
    private val SPOTIFY_SEARCH = re("^(?:please )?(?:search|find|look up|look for)(?: for)?\\s+(.+?)\\s+(?:on|in|using|with) spotify$")
    private val SPOTIFY_SEARCH_PRE = re("^(?:please )?spotify\\s+(?:search|find)(?: for)?\\s+(.+)$")
    private val SPOTIFY_PRE = re("^(?:please )?spotify\\s+play\\s+(.+)$")
    private val PLAY_BARE = re("^(?:please )?(?:play|put on)\\s+(.+)$")
    private val LIKED = re("\\b(?:liked|favou?rite) (?:songs|music|tracks)\\b|\\bmy likes\\b")

    private val YES = setOf("yes", "yeah", "yep", "yup", "sure", "ok", "okay", "confirm", "send it", "go ahead", "do it",
        "correct", "yes please", "yes send it", "please do", "sounds good", "absolutely", "affirmative", "right")
    private val NO = setOf("no", "nope", "nah", "cancel", "don't", "dont", "don't send", "do not send", "stop", "never mind",
        "nevermind", "no thanks", "negative", "cancel it", "cancel that", "no don't", "no dont")

    private val MSG_START = re("^(?:please )?(whatsapp|sms|text|message|msg|send|email|mail|drop)\\b\\s*(.*)$")
    private val TRAIL_APP = re("\\s+(?:on|via|through|using|by)\\s+(whatsapp|sms|text|email|mail|gmail)$")
    private val LEAD_FILLER = re("^(?:(?:a|an|the|new)\\s+|(whatsapp|sms|text|email|mail|gmail|message|msg)\\s+)+")
    private val MSG_SEP = re(
        "\\s+(?:saying that|saying|says|say that|say|that|telling (?:him|her|them)|tell (?:him|her|them)|that says|" +
            "with the message|with message|and say|and tell (?:him|her|them))\\s+"
    )
    private val RECIPIENT_TAIL = re("\\s+(?:a |an )?(?:message|text|msg|mail|email|whatsapp|sms)$|\\s+please$")

    private val EMAIL_RE = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
    private val URL_RE = Regex(
        "(?i)(?<![@\\w.-])(?:https?://)?(?:[a-z0-9-]+\\.)+(?:com|org|net|in|io|co|edu|gov|info|dev|app|ai|me|tv|uk|us)(?:/\\S*)?"
    )
    private val SUMMARIZE_VERB = re("^(?:please )?(?:summari[sz]e|summary of|read|scrape|tell me what(?:'s| is) on|what does)\\b")
    private val OPEN_VERB = re("^(?:please )?(?:open|go to|visit|browse|launch)\\b")

    /**
     * Speech recognizers often hear "hex" as "hacks", "hecks", "hex's"... so compare by sound-alike:
     * every "ks/cks/cs/x" becomes "x" and every vowel run becomes "e". "hex", "hacks", "hecks", "hax", "ex" all match.
     */
    fun isWakeToken(token: String): Boolean {
        val t = token.removeSuffix("'s")
        val key = t.replace(Regex("c?ks|cs|x"), "x").replace(Regex("[aeiou]+"), "e")
        return key == "hex" || key == "ex"
    }

    /** Returns (heardWakeWord, text with the wake word removed). */
    fun splitWake(raw: String): Pair<Boolean, String> {
        val n = Normalizer.normalize(raw)
        val tokens = n.split(" ").filter { it.isNotEmpty() }
        var i = 0
        if (i < tokens.size && tokens[i] in JUNK) i++
        if (i < tokens.size && tokens[i] in GREETINGS) i++
        if (i < tokens.size && (isWakeToken(tokens[i]) || tokens[i] == "hexbot")) {
            i++
            if (i < tokens.size && tokens[i] == "bot") i++
            while (i < tokens.size && tokens[i] == ",") i++
            return true to tokens.drop(i).joinToString(" ").trim()
        }
        return false to n
    }

    fun parse(raw: String, now: LocalDateTime = LocalDateTime.now()): Command {
        val t = splitWake(raw).second
        if (t.isEmpty()) return Command.NeedInfo("Yes?")

        if (t in YES) return Command.Confirm(true)
        if (t in NO) return Command.Confirm(false)

        LEARN.find(t)?.let { return Command.Learn(it.groupValues[1].trim(), it.groupValues[2].trim()) }
        if (CANCEL_TT.containsMatchIn(t)) return Command.CancelTimetable
        if (HELP.containsMatchIn(t)) return Command.Help
        if (ABOUT_CREATOR.containsMatchIn(t)) return Command.About(AboutTopic.CREATOR)
        if (ABOUT_VERSION.containsMatchIn(t)) return Command.About(AboutTopic.VERSION)
        if (ABOUT_WHO.containsMatchIn(t)) return Command.About(AboutTopic.WHO)

        extras(raw, t)?.let { return it }

        if (WA_CALL.containsMatchIn(t)) callCommand(t)?.let { return it }
        message(t.replace("whats app", "whatsapp").replace("e mail", "email"))?.let { return withRawEmail(it, raw) }

        if (ALARM.containsMatchIn(t) && !VOLUME_WORD.containsMatchIn(t)) return alarm(t, now)
        if (TIMER.containsMatchIn(t)) return timer(t, now)
        if (REMIND.containsMatchIn(t)) return reminder(t, now)

        if (WEATHER.containsMatchIn(t)) return weather(t)
        if (WHERE_AM_I.containsMatchIn(t)) return Command.WhereAmI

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

        urlCommand(raw, t)?.let { return it }
        screen(t)?.let { return it }
        media(t)?.let { return it }
        youtube(t.replace("you tube", "youtube"))?.let { return it }
        spotify(t)?.let { return it }

        OPEN.find(t)?.let { return Command.OpenApp(it.groupValues[1].trim()) }
        CLOSE.find(t)?.let { return Command.CloseApp(it.groupValues[1].trim()) }
        callCommand(t)?.let { return it }

        val tt = t.replace("wi fi", "wifi")
        if (TOGGLE_NOUN.containsMatchIn(tt) && ON_OFF.containsMatchIn(tt)) return toggle(tt)
        if (VOLUME.containsMatchIn(t)) return volume(t)
        if (NOTIF.containsMatchIn(t) && NOTIF_ASK.containsMatchIn(t)) return Command.ReadNotifications

        if (NEWS.matches(t)) return Command.WebSearch("latest news today")
        WEB.find(t)?.let { return Command.WebSearch(it.groupValues[1].trim()) }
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
        val stream = when {
            Regex("\\b(?:ring|ringtone|ringer)\\b").containsMatchIn(t) -> AudioStream.RING
            Regex("\\balarm\\b").containsMatchIn(t) -> AudioStream.ALARM
            Regex("\\bnotification\\b").containsMatchIn(t) -> AudioStream.NOTIFICATION
            else -> AudioStream.MEDIA
        }
        return when {
            Regex("\\bunmute\\b").containsMatchIn(t) -> Command.Volume(VolumeAction.UNMUTE, null, stream)
            Regex("\\bmute\\b").containsMatchIn(t) -> Command.Volume(VolumeAction.MUTE, null, stream)
            pct != null -> Command.Volume(VolumeAction.SET, pct.coerceIn(0, 100), stream)
            Regex("\\b(?:max|maximum|full)\\b").containsMatchIn(t) -> Command.Volume(VolumeAction.MAX, null, stream)
            Regex("\\b(?:up|increase|raise|louder|higher|more)\\b").containsMatchIn(t) -> Command.Volume(VolumeAction.UP, null, stream)
            Regex("\\b(?:down|decrease|lower|reduce|quieter|softer|less)\\b").containsMatchIn(t) -> Command.Volume(VolumeAction.DOWN, null, stream)
            else -> Command.NeedInfo("Volume up, down, mute, or a percentage?")
        }
    }

    private fun toggle(t: String): Command {
        val data = Regex("\\b(?:mobile|cellular) data\\b|\\bdata\\b").containsMatchIn(t)
        val what = when {
            t.contains("bluetooth") -> Toggleable.BLUETOOTH
            t.contains("flashlight") || t.contains("torch") -> Toggleable.FLASHLIGHT
            Regex("\\b(?:airplane|aeroplane|flight) mode\\b").containsMatchIn(t) -> Toggleable.AIRPLANE
            t.contains("wifi") && data -> Toggleable.INTERNET
            t.contains("wifi") -> Toggleable.WIFI
            data -> Toggleable.DATA
            else -> Toggleable.INTERNET
        }
        return Command.Toggle(what, on = !OFF_WORD.containsMatchIn(t))
    }

    // ------------------------------------------------------------------ weather, URLs, messages

    private fun weather(t: String): Command {
        val tomorrow = t.contains("tomorrow")
        var place = (WEATHER_PLACE_IN.find(t) ?: WEATHER_PLACE_FOR.find(t))?.groupValues?.get(1)?.trim() ?: ""
        while (TRAIL_TIME.containsMatchIn(place)) place = place.replace(TRAIL_TIME, "").trim()
        place = place.removePrefix("the ").trim()
        // "weather for tomorrow in paris" -> the greedy "in" match already handled it; "forecast for tomorrow" -> blank
        place = place.replace(Regex("^(?:today|tomorrow|tonight)\\s+"), "").trim()
        return Command.Weather(if (place in HERE) null else place, tomorrow)
    }

    private fun urlCommand(raw: String, t: String): Command? {
        val spoken = raw.replace(Regex("(?i)\\s+dot\\s+"), ".")
        val m = URL_RE.find(spoken) ?: return null
        val url = m.value.trimEnd('.', ',', '!', '?')
        val full = if (url.startsWith("http", ignoreCase = true)) url else "https://$url"
        val tt = Normalizer.normalize(spoken)
        return when {
            SUMMARIZE_VERB.containsMatchIn(tt) -> Command.Summarize(full)
            OPEN_VERB.containsMatchIn(tt) -> Command.OpenUrl(full)
            else -> null
        }
    }

    /** "send hello to mom on whatsapp", "text dad saying I'm late", "email priya", "message to mom"... */
    private fun message(t: String): Command? {
        val m = MSG_START.find(t) ?: return null
        val verb = m.groupValues[1]
        var rest = m.groupValues[2].trim()
        var app = when (verb) {
            "whatsapp" -> MessageApp.WHATSAPP
            "sms", "text" -> MessageApp.SMS
            "email", "mail" -> MessageApp.EMAIL
            else -> MessageApp.ANY
        }
        fun appOf(w: String) = when (w) {
            "whatsapp" -> MessageApp.WHATSAPP
            "sms", "text" -> MessageApp.SMS
            "email", "mail", "gmail" -> MessageApp.EMAIL
            else -> MessageApp.ANY
        }

        TRAIL_APP.find(rest)?.let {
            app = appOf(it.groupValues[1])
            rest = rest.removeRange(it.range).trim()
        }
        LEAD_FILLER.find(rest)?.let { f ->
            val w = Regex("\\b(whatsapp|sms|text|email|mail|gmail)\\b").find(f.value)?.groupValues?.get(1)
            if (w != null && app == MessageApp.ANY) app = appOf(w)
            rest = rest.removeRange(f.range).trim()
        }
        // "send" on its own (or "send a message") is not enough to be a messaging command.
        if (verb == "send" && rest.isEmpty()) return null

        var head = rest
        var body: String? = null
        val sep = MSG_SEP.find(rest)
        if (sep != null) {
            head = rest.substring(0, sep.range.first).trim()
            body = rest.substring(sep.range.last + 1).trim()
            // "message mom on whatsapp that ..." -> the app name sits before the separator
            TRAIL_APP.find(head)?.let {
                app = appOf(it.groupValues[1])
                head = head.removeRange(it.range).trim()
            }
        } else if (rest.contains(":")) {
            head = rest.substringBefore(":").trim()
            body = rest.substringAfter(":").trim()
        } else if (!rest.startsWith("to ") && rest.contains(" to ")) {
            body = rest.substring(0, rest.lastIndexOf(" to ")).trim()
            head = rest.substring(rest.lastIndexOf(" to ") + 4).trim()
        }
        if (body != null && sep == null && !rest.contains(":") && verb == "send" && body.isEmpty()) body = null

        var who = head.removePrefix("to ").trim()
        while (RECIPIENT_TAIL.containsMatchIn(who)) who = who.replace(RECIPIENT_TAIL, "").trim()
        if (who.isEmpty()) return Command.NeedInfo("Who should I message?")

        val text = body?.takeIf { it.isNotBlank() }?.replaceFirstChar { it.uppercase() }
        return Command.SendMessage(app, who, text)
    }

    private fun withRawEmail(c: Command, raw: String): Command {
        if (c !is Command.SendMessage) return c
        val email = EMAIL_RE.find(raw)?.value ?: return c
        val n = Normalizer.normalize(email)
        return if (c.to.contains(n)) c.copy(app = MessageApp.EMAIL, to = email) else c
    }

    // ------------------------------------------------------------------ calls and YouTube

    private fun callCommand(t: String): Command? {
        WA_CALL.find(t)?.let {
            return Command.Call(it.groupValues[2].trim(), CallVia.WHATSAPP, it.groupValues[1].trim() == "video")
        }
        val m = CALL.find(t) ?: return null
        var who = m.groupValues[2].trim()
        var via = CallVia.PHONE
        CALL_TRAIL_WA.find(who)?.let {
            via = CallVia.WHATSAPP
            who = who.removeRange(it.range).trim()
        }
        if (who.isEmpty()) return Command.NeedInfo("Who should I call?")
        return Command.Call(who, via, m.groupValues[1] == "video")
    }

    private fun youtube(t: String): Command? {
        if (!t.contains("youtube")) return null
        YT_A.find(t)?.let {
            val q = it.groupValues[2].trim()
            if (q.isNotEmpty()) return Command.YouTube(q, it.groupValues[1] in setOf("play", "watch"))
        }
        if (YT_B_OK.containsMatchIn(t)) {
            YT_B.find(t)?.let {
                val q = it.groupValues[2].trim()
                if (q.isNotEmpty()) return Command.YouTube(q, it.groupValues[1] == "play")
            }
        }
        return null
    }

    // ------------------------------------------------------------------ music

    private fun media(t: String): Command? = when {
        MEDIA_PAUSE.matches(t) -> Command.Media(MediaAction.PAUSE)
        MEDIA_NEXT.matches(t) -> Command.Media(MediaAction.NEXT)
        MEDIA_PREV.matches(t) -> Command.Media(MediaAction.PREVIOUS)
        MEDIA_PLAY.matches(t) -> Command.Media(MediaAction.PLAY)
        else -> null
    }

    private val NUM_WORDS = mapOf(
        "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9, "ten" to 10,
        "first" to 1, "second" to 2, "third" to 3, "fourth" to 4, "fifth" to 5, "sixth" to 6, "seventh" to 7, "eighth" to 8, "ninth" to 9, "tenth" to 10,
    )
    private val DIGIT_WORDS = mapOf("zero" to "0", "oh" to "0", "one" to "1", "two" to "2", "three" to "3", "four" to "4", "five" to "5", "six" to "6", "seven" to "7", "eight" to "8", "nine" to "9")

    private fun numberOf(w: String): Int? = w.toIntOrNull() ?: NUM_WORDS[w] ?: w.filter { it.isDigit() }.toIntOrNull()

    /** "nine eight 7 6 5" or "98765 43210" -> "9876 5..." digits only; null if fewer than 3 digits. */
    fun digitsFrom(text: String): String? {
        val sb = StringBuilder()
        for (tok in text.trim().split(Regex("\\s+"))) {
            val d = DIGIT_WORDS[tok] ?: tok.takeIf { it.all { c -> c.isDigit() } }
            if (d != null) sb.append(d)
            else if (tok == "double" || tok == "triple") continue
        }
        return sb.toString().takeIf { it.length >= 3 }
    }

    private val WAKE_PREFIX = Regex("^\\s*(?:(?:hey|ok|okay|hi|hello)\\s+)?hex(?:\\s*bot)?\\s*[,:]?\\s*", RegexOption.IGNORE_CASE)
    private val MATH_PREFIX = Regex("^(?:please\\s+)?(?:calculate|compute|solve|evaluate|work out|what is|what's|whats|how much is)\\s+(.+)$", RegexOption.IGNORE_CASE)
    private val CONV_A = Regex("^(?:convert|change)\\s+([\\d.]+)\\s*([a-z°/ ]+?)\\s+(?:to|into|in)\\s+([a-z° ]+)$", RegexOption.IGNORE_CASE)
    private val CONV_B = Regex("^how (?:many|much)\\s+([a-z° ]+?)\\s+(?:are |is )?(?:in|there in)\\s+([\\d.]+)\\s*([a-z° ]+)$", RegexOption.IGNORE_CASE)
    private val CONV_C = Regex("^([\\d.]+)\\s*([a-z°]+(?: [a-z]+)?)\\s+(?:to|in|into)\\s+([a-z° ]+)$", RegexOption.IGNORE_CASE)
    private val NOTE_ADD = listOf(
        Regex("^(?:please\\s+)?(?:take|make|write|add|save) (?:a )?note(?: that| saying| to self)?[:,]?\\s+(.+)$", RegexOption.IGNORE_CASE),
        Regex("^(?:please\\s+)?note (?:down |that )?(.+)$", RegexOption.IGNORE_CASE),
        Regex("^(?:please\\s+)?add (.+) to (?:my )?notes$", RegexOption.IGNORE_CASE),
    )
    private val NOTE_READ = re("^(?:please )?(?:read|show|open|what are|whats in) (?:me )?(?:my )?notes$")
    private val NOTE_CLEAR = re("^(?:please )?(?:clear|delete|erase|remove) (?:all )?(?:of )?(?:my )?notes$")
    private val BATTERY = re("^(?:please )?(?:what ?s |what is |whats |how is |check )?(?:my |the |phone )?(?:phone )?battery(?: level| percentage| percent| status| life)?(?: is it| do i have| left| is left)?$|^how much battery(?: do i have| is left| left)?$|^is (?:my phone|it) charging$")
    private val COIN = re("^(?:please )?(?:flip|toss) a coin$|^heads or tails$")
    private val DICE = re("^(?:please )?roll (?:a |an )?(?:die|dice)$|^(?:please )?roll (\\d) dice$")
    private val JOKE = re("^(?:please )?(?:tell me |say |crack )?(?:a )?joke$|^make me laugh$")
    private val RANDOM = re("^(?:please )?(?:give me |pick )?(?:a )?random number(?: between (\\d+) and (\\d+))?$|^pick a number between (\\d+) and (\\d+)$")

    /** Everyday helpers that need no phone permissions: maths, units, notes, battery, coin/dice/jokes. */
    private fun extras(raw: String, t: String): Command? {
        val body = raw.replace(WAKE_PREFIX, "").trim().trimEnd('.', '!', '?', ' ')
        // notes (keep the user's own capitalisation)
        for (re in NOTE_ADD) re.find(body)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { return Command.Note(NoteAction.ADD, it.replaceFirstChar { c -> c.uppercase() }) }
        if (NOTE_READ.matches(t)) return Command.Note(NoteAction.READ)
        if (NOTE_CLEAR.matches(t)) return Command.Note(NoteAction.CLEAR)
        if (BATTERY.matches(t)) return Command.Battery
        if (COIN.matches(t)) return Command.Fun(FunKind.COIN)
        DICE.find(t)?.let { return Command.Fun(FunKind.DICE, it.groupValues[1].toIntOrNull() ?: 1) }
        if (JOKE.matches(t)) return Command.Fun(FunKind.JOKE)
        RANDOM.find(t)?.let { m ->
            val g = m.groupValues
            val lo = (g[1].ifEmpty { g[3] }).toIntOrNull() ?: 1
            val hi = (g[2].ifEmpty { g[4] }).toIntOrNull() ?: 100
            return Command.Fun(FunKind.RANDOM, minOf(lo, hi), maxOf(lo, hi))
        }
        // unit conversion
        CONV_A.find(body)?.let { m -> m.groupValues[1].toDoubleOrNull()?.let { v -> Calc.convert(v, m.groupValues[2], m.groupValues[3]) }?.let { return Command.Calc(it) } }
        CONV_B.find(body)?.let { m -> m.groupValues[2].toDoubleOrNull()?.let { v -> Calc.convert(v, m.groupValues[3], m.groupValues[1]) }?.let { return Command.Calc(it) } }
        CONV_C.find(body)?.let { m -> m.groupValues[1].toDoubleOrNull()?.let { v -> Calc.convert(v, m.groupValues[2], m.groupValues[3]) }?.let { return Command.Calc(it) } }
        // maths
        val expr = MATH_PREFIX.find(body)?.groupValues?.get(1) ?: body
        Calc.eval(expr)?.let { v -> return Command.Calc("${expr.trim().trimEnd('?')} is ${Calc.format(v)}") }
        return null
    }

    private fun screen(t: String): Command? {
        when {
            SHOT.matches(t) -> return Command.Screen(ScreenAction.SCREENSHOT)
            LOCK.matches(t) -> return Command.Screen(ScreenAction.LOCK)
            NOTIF_SHADE.matches(t) -> return Command.Screen(ScreenAction.NOTIFICATIONS)
            QUICK_SET.matches(t) -> return Command.Screen(ScreenAction.QUICK_SETTINGS)
            SCROLL_DOWN.matches(t) -> return Command.Screen(ScreenAction.SCROLL_DOWN)
            SCROLL_UP.matches(t) -> return Command.Screen(ScreenAction.SCROLL_UP)
            ZOOM_IN.matches(t) -> return Command.Screen(ScreenAction.ZOOM_IN)
            ZOOM_OUT.matches(t) -> return Command.Screen(ScreenAction.ZOOM_OUT)
            GO_BACK.matches(t) -> return Command.Screen(ScreenAction.BACK)
            GO_HOME.matches(t) -> return Command.Screen(ScreenAction.HOME)
            GO_RECENTS.matches(t) -> return Command.Screen(ScreenAction.RECENTS)
            SEARCH_BARE.matches(t) -> return Command.Screen(ScreenAction.SEARCH_IN_APP)
        }
        (SEARCH_APP1.find(t) ?: SEARCH_APP2.find(t) ?: SEARCH_HERE.find(t))?.groupValues?.get(1)?.trim()
            ?.takeIf { it.isNotEmpty() }?.let { return Command.Screen(ScreenAction.SEARCH_IN_APP, text = it) }
        (RESULT_NUM.find(t) ?: RESULT_ORD.find(t))?.groupValues?.get(1)?.let { w ->
            numberOf(w)?.takeIf { it in 1..10 }?.let { return Command.Screen(ScreenAction.PLAY_RESULT, n = it) }
        }
        DIAL_APP.find(t)?.let { m ->
            digitsFrom(m.groupValues[2])?.let { return Command.Dial(it, m.groupValues[1].trim()) }
        }
        DIAL_ONLY.find(t)?.let { m ->
            digitsFrom(m.groupValues[1])?.let { return Command.Dial(it, null) }
        }
        return null
    }

    private fun spotify(t: String): Command? {
        if (SPOTIFY_ANY.matches(t)) return Command.Spotify(null, SpotifyKind.ANY)
        (SPOTIFY_SEARCH.find(t) ?: SPOTIFY_SEARCH_PRE.find(t))?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }?.let { return Command.Spotify(it, SpotifyKind.SEARCH) }
        val q = (SPOTIFY_ON.find(t) ?: SPOTIFY_PRE.find(t) ?: PLAY_BARE.find(t))?.groupValues?.get(1)?.trim() ?: return null
        if (q.isEmpty()) return null
        return when {
            LIKED.containsMatchIn(q) -> Command.Spotify(null, SpotifyKind.LIKED)
            q.contains("playlist") -> Command.Spotify(q.replace("playlist", "").replace(Regex("\\s+"), " ").trim().ifEmpty { null }, SpotifyKind.PLAYLIST)
            else -> Command.Spotify(q, SpotifyKind.ANY)
        }
    }
}
