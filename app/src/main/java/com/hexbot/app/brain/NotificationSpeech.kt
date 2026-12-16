package com.hexbot.app.brain

/**
 * Turns a raw notification into one short, natural sentence:
 * "You got a message from Riya on Instagram saying hi".
 * Pure Kotlin (no Android) so it can be tested.
 */
object NotificationSpeech {
    private val CHAT_APPS = Regex(
        "whatsapp|instagram|messenger|telegram|signal|messages|sms|snapchat|discord|slack|teams|chat|hike|line|viber|wechat|threads|sharechat|truecaller",
        RegexOption.IGNORE_CASE,
    )
    private val MAIL_APPS = Regex("gmail|mail|outlook|proton", RegexOption.IGNORE_CASE)
    private val COUNT_TITLE = Regex("""\s*\(\s*\d+\s+(?:new\s+)?messages?\s*\)\s*$""", RegexOption.IGNORE_CASE)
    private val ONLY_COUNT = Regex("""^\d+\s+(?:new\s+)?(?:messages?|chats?)(?:\s+from\s+\d+\s+chats?)?$""", RegexOption.IGNORE_CASE)
    private val SENDER_PREFIX = Regex("""^([^:]{1,40}):\s+(.+)$""", RegexOption.DOT_MATCHES_ALL)
    private val URL = Regex("""https?://\S+|www\.\S+""", RegexOption.IGNORE_CASE)
    private val MISSED = Regex("missed call", RegexOption.IGNORE_CASE)

    private fun clean(s: String, max: Int = 160): String {
        var t = s.replace(URL, "a link").replace(Regex("\\s+"), " ").trim()
        if (t.length > max) t = t.take(max).substringBeforeLast(' ', t.take(max)).trim() + "…"
        return t
    }

    fun describe(app: String, title: String, text: String, category: String? = null): String {
        val a = app.ifBlank { "an app" }
        val ti = clean(title, 60)
        val tx = clean(text)
        val appIsChat = CHAT_APPS.containsMatchIn(a) || category == "msg"
        val appIsMail = MAIL_APPS.containsMatchIn(a) || category == "email"

        if (MISSED.containsMatchIn(ti) || MISSED.containsMatchIn(tx) || category == "missed_call") {
            val who = listOf(ti, tx).firstOrNull { it.isNotBlank() && !MISSED.containsMatchIn(it) }
            return if (who != null) "Missed call from $who." else "You have a missed call."
        }
        if (appIsChat) {
            if (ONLY_COUNT.matches(tx)) return "You got $tx on $a."
            if (ti.isBlank() && tx.isBlank()) return "You have a new message on $a."
            // "Sender: message" in the text with the app name (or nothing) as the title
            val m = SENDER_PREFIX.find(tx)
            if (m != null && (ti.isBlank() || ti.equals(a, true))) {
                return "You got a message from ${m.groupValues[1].trim()} on $a saying ${m.groupValues[2].trim()}."
            }
            if (m != null && COUNT_TITLE.containsMatchIn(title) || m != null && ti.isNotBlank()) {
                // group chat: title is the group, the text starts with who spoke
                val group = ti.replace(COUNT_TITLE, "").trim()
                return "You got a message from ${m!!.groupValues[1].trim()} in $group on $a saying ${m.groupValues[2].trim()}."
            }
            val sender = ti.replace(COUNT_TITLE, "").trim().ifBlank { "someone" }
            val sm = SENDER_PREFIX.find(ti)
            if (tx.isBlank()) return "You got a message from $sender on $a."
            if (sm != null && ti.length > 0 && tx.isNotBlank() && ti.equals(a, true)) return "You got a message on $a saying $tx."
            return "You got a message from $sender on $a saying $tx."
        }
        if (appIsMail) {
            return when {
                ti.isNotBlank() && tx.isNotBlank() -> "You got an email on $a: $ti. $tx."
                ti.isNotBlank() -> "You got an email on $a: $ti."
                else -> "You got a new email on $a."
            }
        }
        return when {
            ti.isNotBlank() && tx.isNotBlank() && !ti.equals(tx, true) -> "$a says $ti. $tx."
            ti.isNotBlank() -> "$a says $ti."
            tx.isNotBlank() -> "$a says $tx."
            else -> "A notification from $a."
        }
    }
}
