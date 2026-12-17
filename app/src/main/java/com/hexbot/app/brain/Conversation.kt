package com.hexbot.app.brain

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What HexBot is waiting for you to answer (kept in memory only, expires after a minute). */
object Conversation {
    sealed interface Pending { val expiresAt: Long }

    /** "Send 'x' to Mom on WhatsApp?" — waiting for yes or no. */
    data class ConfirmSend(
        val app: MessageApp,
        val name: String,
        val address: String,
        val text: String,
        override val expiresAt: Long,
    ) : Pending

    /** "What should it say?" — the next thing you say is the message. */
    data class AwaitingBody(
        val app: MessageApp,
        val recipient: String,
        override val expiresAt: Long,
    ) : Pending

    /** "Incoming call from Mom. Pick it up?" — waiting for yes or no. */
    data class IncomingCall(
        val key: String,
        val pkg: String,
        override val expiresAt: Long,
    ) : Pending

    /** "Search this": the search box is open and the next thing you say is what to search for. */
    data class AwaitingSearch(override val expiresAt: Long) : Pending

    private val _state = MutableStateFlow<Pending?>(null)
    val state: StateFlow<Pending?> = _state.asStateFlow()

    fun expiry() = System.currentTimeMillis() + 60_000L

    fun set(p: Pending) {
        _state.value = p
    }

    /** Returns the pending question (if still fresh) and clears it. */
    fun take(): Pending? {
        val p = _state.value
        _state.value = null
        return p?.takeIf { it.expiresAt > System.currentTimeMillis() }
    }
}
