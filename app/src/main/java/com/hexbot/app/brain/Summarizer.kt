package com.hexbot.app.brain

/**
 * Tiny extractive summarizer: no AI model, no network. It scores each sentence by how many
 * of the page's frequent words it contains, then returns the best few in their original order.
 */
object Summarizer {
    private val STOP = setOf(
        "the", "a", "an", "and", "or", "but", "of", "to", "in", "on", "at", "for", "with", "by", "from",
        "is", "are", "was", "were", "be", "been", "it", "its", "this", "that", "these", "those", "as",
        "he", "she", "they", "we", "you", "i", "his", "her", "their", "our", "your", "not", "no", "so",
        "if", "then", "than", "also", "can", "will", "has", "have", "had", "do", "does", "did", "about",
        "which", "who", "what", "when", "where", "how", "all", "more", "most", "such", "into", "over",
    )
    private val SPLIT = Regex("(?<=[.!?])\\s+(?=[A-Z0-9\"'(])")
    private val JUNK = Regex(
        "cookie|subscribe|sign up|sign in|log in|privacy policy|terms of|all rights reserved|" +
            "advertisement|click here|newsletter|javascript|copyright|follow us|share this",
        RegexOption.IGNORE_CASE,
    )

    fun sentences(text: String): List<String> =
        text.replace(Regex("\\s+"), " ").trim()
            .split(SPLIT)
            .map { it.trim() }
            .filter { it.length in 40..320 && !JUNK.containsMatchIn(it) && it.count { c -> c.isLetter() } > 25 }

    fun summarize(text: String, maxSentences: Int = 3): String {
        val sents = sentences(text).distinct()
        if (sents.isEmpty()) return ""
        if (sents.size <= maxSentences) return sents.joinToString(" ")

        fun words(s: String) = Regex("[a-z']{3,}").findAll(s.lowercase()).map { it.value }.filter { it !in STOP }.toList()

        val freq = HashMap<String, Int>()
        sents.forEach { s -> words(s).forEach { freq[it] = (freq[it] ?: 0) + 1 }}

        val scored = sents.mapIndexed { i, s ->
            val w = words(s)
            val base = if (w.isEmpty()) 0.0 else w.sumOf { (freq[it] ?: 0).toDouble() } / Math.sqrt(w.size.toDouble())
            // Opening sentences of an article usually carry the point.
            val early = if (i < 3) 1.25 else 1.0
            Triple(i, s, base * early)
        }
        return scored.sortedByDescending { it.third }
            .take(maxSentences)
            .sortedBy { it.first }
            .joinToString(" ") { it.second }
    }
}
