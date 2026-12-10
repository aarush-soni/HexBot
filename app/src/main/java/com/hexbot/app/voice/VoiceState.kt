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
}
