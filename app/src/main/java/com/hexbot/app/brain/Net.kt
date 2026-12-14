package com.hexbot.app.brain

import java.net.HttpURLConnection
import java.net.URL

/** Plain HTTPS GET helper. No keys, no cookies, nothing stored. */
object Net {
    /** Looks like a normal phone browser, because some sites refuse unknown clients. */
    const val BROWSER_UA = "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) " +
        "Chrome/124.0 Mobile Safari/537.36 HexBot/0.4"

    /** Honest identity for public APIs (Nominatim's policy requires one). */
    const val API_UA = "HexBot/0.4 (open-source Android assistant; https://github.com/aarush-soni/HexBot)"

    fun get(url: String, ua: String = API_UA): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 12_000
            setRequestProperty("User-Agent", ua)
            setRequestProperty("Accept-Language", "en")
        }
        try {
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    /** POSTs JSON and returns (status code, response text). Used only for the optional AI helper. */
    fun postJson(url: String, headers: Map<String, String>, body: String): Pair<Int, String> {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 15_000
            readTimeout = 45_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("User-Agent", API_UA)
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        try {
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code < 400) conn.inputStream else conn.errorStream
            return code to (stream?.bufferedReader()?.use { it.readText() }.orEmpty())
        } finally {
            conn.disconnect()
        }
    }
}
