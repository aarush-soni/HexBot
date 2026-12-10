package com.hexbot.app.brain

/**
 * Speech recognizers return spoken-form text ("set an alarm for seven thirty a m").
 * This turns it into something regexes can handle ("set an alarm for 7 30 am").
 */
object Normalizer {
    private val UNITS = mapOf(
        "zero" to 0, "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5,
        "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9, "ten" to 10, "eleven" to 11,
        "twelve" to 12, "thirteen" to 13, "fourteen" to 14, "fifteen" to 15, "sixteen" to 16,
        "seventeen" to 17, "eighteen" to 18, "nineteen" to 19,
    )
    private val TENS = mapOf(
        "twenty" to 20, "thirty" to 30, "forty" to 40, "fifty" to 50,
        "sixty" to 60, "seventy" to 70, "eighty" to 80, "ninety" to 90,
    )

    fun normalize(raw: String): String {
        var s = raw.lowercase().replace('’', '\'')
        s = s.replace(Regex("[^a-z0-9:',\\s-]"), " ").replace('-', ' ').replace(",", " , ")
        val tokens = s.split(Regex("\\s+")).filter { it.isNotEmpty() }

        val out = ArrayList<String>()
        var i = 0
        while (i < tokens.size) {
            val t = tokens[i]
            val tens = TENS[t]
            if (tens != null) {
                val next = tokens.getOrNull(i + 1)?.let { UNITS[it] }
                if (next != null && next in 1..9) {
                    out.add((tens + next).toString())
                    i += 2
                } else {
                    out.add(tens.toString())
                    i += 1
                }
                continue
            }
            val u = UNITS[t]
            out.add(u?.toString() ?: t)
            i += 1
        }

        var r = out.joinToString(" ")
        r = r.replace(Regex("\\b([ap]) m\\b"), "$1m")
        r = r.replace(Regex("\\bo'clock\\b|\\bo clock\\b"), " ")
        r = r.replace(Regex("\\bhalf past (\\d{1,2})\\b"), "at $1 30")
        r = r.replace(Regex("\\bquarter past (\\d{1,2})\\b"), "at $1 15")
        r = Regex("\\bquarter to (\\d{1,2})\\b").replace(r) { m ->
            val h = m.groupValues[1].toInt()
            "at ${if (h == 1) 12 else h - 1} 45"
        }
        return r.replace(Regex("\\s+"), " ").trim()
    }
}
