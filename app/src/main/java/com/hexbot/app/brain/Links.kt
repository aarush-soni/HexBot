package com.hexbot.app.brain

import java.net.URLDecoder

/** Small pure helpers for web links. */
object Links {
    /** DuckDuckGo wraps results as //duckduckgo.com/l/?uddg=<real url>&rut=... — this unwraps them. */
    fun realUrl(href: String): String? {
        if (href.isBlank()) return null
        val u = if (href.contains("uddg=")) {
            try {
                URLDecoder.decode(href.substringAfter("uddg=").substringBefore("&"), "UTF-8")
            } catch (e: Exception) {
                return null
            }
        } else if (href.startsWith("//")) "https:$href" else href
        return if (u.startsWith("http://") || u.startsWith("https://")) u else null
    }

    fun host(url: String): String =
        url.substringAfter("://").substringBefore("/").substringBefore("?").removePrefix("www.")

    fun skippable(url: String): Boolean {
        val l = url.lowercase().substringBefore("?")
        return l.endsWith(".pdf") || l.endsWith(".doc") || l.endsWith(".docx") || l.endsWith(".ppt") ||
            l.endsWith(".xls") || l.endsWith(".zip") || host(l).let { it.endsWith("youtube.com") || it == "youtu.be" }
    }
}
