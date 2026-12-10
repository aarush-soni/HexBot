package com.hexbot.app

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class LogLine(val who: String, val text: String, val time: Long = System.currentTimeMillis())

/** In-memory conversation log shown on the main screen. Nothing is written to disk or sent anywhere. */
object HexLog {
    private val _lines = MutableStateFlow<List<LogLine>>(emptyList())
    val lines: StateFlow<List<LogLine>> = _lines.asStateFlow()

    fun add(who: String, text: String) {
        _lines.update { (it + LogLine(who, text)).takeLast(60) }
    }
}
