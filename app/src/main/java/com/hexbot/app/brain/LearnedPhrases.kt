package com.hexbot.app.brain

/**
 * Lets HexBot remember what the AI helper worked out, so the same kind of sentence never needs the AI again.
 *
 * A rule is "what you said" -> "the plain command it means". If one changing part (a name, a song, a time)
 * can be found in both, the rule becomes a pattern: "ring {0} please" -> "call {0}" works for any name.
 * Pure Kotlin, no Android, no network. Everything stays on the phone.
 */
object LearnedPhrases {
    data class Rule(val pattern: String, val command: String)

    const val SEP = " || "
    private const val SLOT = "{0}"
    private val STOP = setOf("a", "an", "the", "to", "for", "me", "my", "please", "can", "could", "you", "hey", "hex", "i", "it", "of", "and", "now", "just", "some")

    private fun raw(text: String) = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    private fun key(token: String) = token.lowercase().filter { it.isLetterOrDigit() || it == '\'' }

    /** Makes a rule from one AI result. Returns null when it isn't worth keeping. */
    fun makeRule(utterance: String, commands: List<String>): Rule? {
        val u = raw(utterance)
        val uk = u.map(::key).filter { it.isNotEmpty() }
        if (uk.isEmpty() || commands.isEmpty()) return null
        val clean = commands.map { it.replace('\t', ' ').replace('\n', ' ').trim() }.filter { it.isNotEmpty() }
        if (clean.isEmpty()) return null
        val joined = clean.joinToString(SEP)
        val exact = Rule(uk.joinToString(" "), joined)
        if (clean.size != 1) return exact

        val c = raw(clean[0])
        val ck = c.map(::key)
        var best: Triple<Int, Int, Int>? = null // command start, utterance start, length
        for (i in 1 until c.size) {
            for (len in (c.size - i) downTo 1) {
                if (ck.subList(i, i + len).any { it.isEmpty() }) continue
                val run = ck.subList(i, i + len)
                val j = indexOfRun(uk, run)
                if (j >= 0 && uk.size - len >= 1 && (best == null || len > best.third)) best = Triple(i, j, len)
            }
        }
        val b = best ?: return exact
        val (ci, uj, len) = b
        val patternTokens = uk.subList(0, uj) + SLOT + uk.subList(uj + len, uk.size)
        val literals = uk.subList(0, uj) + uk.subList(uj + len, uk.size)
        if (literals.all { it in STOP }) return exact
        val cmdTemplate = (c.subList(0, ci) + SLOT + c.subList(ci + len, c.size)).joinToString(" ")
        val rule = Rule(patternTokens.joinToString(" "), cmdTemplate)
        // Prove it: the rule must turn the original sentence back into the original command.
        return if (match(listOf(rule), utterance)?.equals(clean[0], true) == true) rule else exact
    }

    private fun indexOfRun(hay: List<String>, run: List<String>): Int {
        if (run.isEmpty() || run.size > hay.size) return -1
        for (s in 0..hay.size - run.size) if (hay.subList(s, s + run.size) == run) return s
        return -1
    }

    /** The command(s) joined by [SEP] that this sentence means, or null if no rule fits. */
    fun match(rules: List<Rule>, utterance: String): String? {
        val u = raw(utterance).filter { key(it).isNotEmpty() }
        val uk = u.map(::key)
        if (uk.isEmpty()) return null
        val flat = uk.joinToString(" ")
        rules.firstOrNull { !it.pattern.contains(SLOT) && it.pattern == flat }?.let { return it.command }
        var best: Pair<Int, String>? = null
        for (r in rules) {
            if (!r.pattern.contains(SLOT)) continue
            val p = r.pattern.split(" ")
            val at = p.indexOf(SLOT)
            val pre = p.subList(0, at)
            val post = p.subList(at + 1, p.size)
            if (uk.size < pre.size + post.size + 1) continue
            if (uk.subList(0, pre.size) != pre) continue
            if (uk.subList(uk.size - post.size, uk.size) != post) continue
            val slot = u.subList(pre.size, u.size - post.size).joinToString(" ")
            val score = pre.size + post.size
            if (best == null || score > best.first) best = score to r.command.replace(SLOT, slot)
        }
        return best?.second
    }

    fun serialize(rules: List<Rule>): String = rules.joinToString("\n") { it.pattern + "\t" + it.command }

    fun deserialize(text: String): List<Rule> = text.lines().mapNotNull { line ->
        val p = line.split("\t")
        if (p.size == 2 && p[0].isNotBlank() && p[1].isNotBlank()) Rule(p[0], p[1]) else null
    }
}
