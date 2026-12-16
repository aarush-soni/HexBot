package com.hexbot.app.brain

/** "Which name looks most like what I heard?" Used to pick the closest song when speech recognition mis-hears. */
object Fuzzy {
    private fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    private fun squash(s: String): String {
        val sb = StringBuilder()
        for (c in s) if (sb.isEmpty() || sb.last() != c) sb.append(c)
        return sb.toString()
    }

    private fun lev(a: String, b: String): Int {
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1)
            cur[0] = i
            for (j in 1..b.length) {
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            }
            prev = cur
        }
        return prev[b.length]
    }

    private fun sim(a: String, b: String): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        return 1.0 - lev(a, b).toDouble() / maxOf(a.length, b.length)
    }

    /** 0.0 (nothing alike) .. 1.0 (same). Also tries "squashed" doubled letters (uulgaar ~ ulgar) and word containment. */
    fun similarity(heard: String, candidate: String): Double {
        val a = norm(heard)
        val b = norm(candidate)
        if (a.isEmpty() || b.isEmpty()) return 0.0
        var best = maxOf(sim(a, b), sim(squash(a), squash(b)))
        if (b.contains(a) || a.contains(b)) best = maxOf(best, 0.9)
        // compare against each word of the candidate too (a row may read "Yalgaar  Song • Artist")
        for (w in candidate.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length > 2 }) {
            best = maxOf(best, sim(a, w) * 0.97, sim(squash(a), squash(w)) * 0.97)
        }
        return best
    }

    /** The index of the most similar candidate, or -1 if none is even slightly alike. */
    fun best(heard: String, candidates: List<String>, minScore: Double = 0.34): Int {
        var bi = -1
        var bs = minScore
        candidates.forEachIndexed { i, c ->
            val s = similarity(heard, c)
            if (s > bs) {
                bs = s
                bi = i
            }
        }
        return bi
    }
}
