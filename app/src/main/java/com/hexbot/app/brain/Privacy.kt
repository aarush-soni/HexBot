package com.hexbot.app.brain

/** Strips the most sensitive things from words before they could ever be sent to the AI helper. */
object Privacy {
    private val EMAIL = Regex("[\\w.+-]+@[\\w-]+(\\.[\\w-]+)+")
    private val LONG_NUMBER = Regex("(?:\\d[\\s-]?){6,}")
    private val SECRET_WORDS = Regex("\\b(password|passcode|otp|pin|cvv|api key|secret key)\\b[^.?!]*", RegexOption.IGNORE_CASE)

    fun scrub(text: String): String =
        text.replace(EMAIL, "[email]")
            .replace(LONG_NUMBER, "[number] ")
            .replace(SECRET_WORDS) { it.groupValues[1] + " [hidden]" }
            .replace(Regex("\\s+"), " ")
            .trim()
}
