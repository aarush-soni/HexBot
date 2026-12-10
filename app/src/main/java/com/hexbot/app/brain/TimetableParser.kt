package com.hexbot.app.brain

/**
 * Turns speech like
 *   "I'm starting to study mathematics now, and then chemistry after 45 minutes"
 * into [maths 45 min, chemistry].
 *
 * Rules:
 *  - "for N minutes" belongs to the same subject.
 *  - "after N minutes" belongs to the PREVIOUS subject (the next one starts after N).
 *  - "after N minutes" on the very first subject means "start in N minutes".
 */
object TimetableParser {
    data class Result(val items: List<StudyItem>, val startDelayMs: Long)

    private val SPLIT = Regex(",|\\band then\\b|\\bthen\\b|\\bafter that\\b|\\bafterwards\\b|\\bnext\\b")
    private val AFTER_RE = Regex("\\bafter\\s+${TimeParser.DURS_SRC}")
    private val FOR_RE = Regex("\\bfor\\s+${TimeParser.DURS_SRC}")
    private val BARE_RE = Regex(TimeParser.DURS_SRC)

    // Longer phrases first so "starting to" wins over "starting".
    private val FILLER = Regex(
        "\\b(?:timetable|study plan|study schedule|schedule|set|make|create|my|please|" +
            "i'm|im|i am|i|am|going to|gonna|starting to|start to|starting|start|begin|beginning|" +
            "to study|studying|study|revising|revise|right now|now|rn|for|after|about|around|" +
            "and|the|will|then|next|today|tomorrow|first|it|takes|take|taking|a|an)\\b"
    )

    fun parse(text: String): Result {
        val items = ArrayList<StudyItem>()
        var startDelay = 0L

        for (segment in text.split(SPLIT)) {
            var rest = segment
            var afterMs: Long? = null
            var forMs: Long? = null

            AFTER_RE.find(rest)?.let {
                afterMs = TimeParser.durationMillis(it.value)
                rest = rest.removeRange(it.range)
            }
            if (afterMs == null) {
                FOR_RE.find(rest)?.let {
                    forMs = TimeParser.durationMillis(it.value)
                    rest = rest.removeRange(it.range)
                }
            }
            if (afterMs == null && forMs == null) {
                BARE_RE.find(rest)?.let {
                    forMs = TimeParser.durationMillis(it.value)
                    rest = rest.removeRange(it.range)
                }
            }

            val subject = FILLER.replace(rest, " ")
                .replace(Regex("[^a-z0-9 ]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()

            val after = afterMs
            if (after != null) {
                if (items.isEmpty()) {
                    startDelay = after
                } else if (items.last().minutes == null) {
                    items[items.lastIndex] = items.last().copy(minutes = toMinutes(after))
                }
            }
            if (subject.isNotEmpty()) {
                items.add(StudyItem(subject, forMs?.let { toMinutes(it) }))
            }
        }
        return Result(items, startDelay)
    }

    private fun toMinutes(ms: Long): Int = maxOf(1, ((ms + 59_999) / 60_000).toInt())
}
