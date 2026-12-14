package com.hexbot.app.voice

import kotlinx.coroutines.flow.MutableStateFlow

/** Live state of the listener, shown on the home screen. Kept in memory only. */
object VoiceState {
    val listening = MutableStateFlow(false)
    val status = MutableStateFlow("Not listening")

    /** 0..1 microphone loudness, drives the orb animation. */
    val level = MutableStateFlow(0f)

    /** The last thing the recognizer heard (live captions). */
    val caption = MutableStateFlow("")

    /** HexBot just asked a question (yes/no, "what should it say?") and should listen for the answer without "Hey Hex". */
    @Volatile var followUp = false
    @Volatile var followUpAt = 0L

    /** While true, the microphone is released (during a phone call, so HexBot never gets in the way). */
    val paused = MutableStateFlow(false)

    /** Briefly true while HexBot changes the volume: the microphone is let go for a moment (some phones lock volume while it's in use). */
    @Volatile var micHold = false

    /** When you last spoke to HexBot or HexBot last answered. Used to decide whether to greet you with "Yes, sir". */
    @Volatile var lastInteractionAt = 0L
}
