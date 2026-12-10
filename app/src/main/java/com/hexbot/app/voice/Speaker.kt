package com.hexbot.app.voice

import android.content.Context
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/** HexBot's voice (Android's built-in text-to-speech, works offline). */
object Speaker {
    private var tts: TextToSpeech? = null

    @Volatile private var ready = false
    @Volatile private var speaking = false
    @Volatile private var speakingSince = 0L
    @Volatile private var quietUntil = 0L
    private val pending = ArrayList<String>()

    /**
     * True while talking, and for a moment after, so HexBot doesn't hear itself.
     * Safety valve: if the TTS engine never reports "done", stop waiting after 25 seconds
     * so the microphone can never get stuck muted.
     */
    fun isBusy(): Boolean {
        val now = System.currentTimeMillis()
        val stillSpeaking = speaking && now - speakingSince < 25_000
        return stillSpeaking || now < quietUntil
    }

    @Synchronized
    fun init(ctx: Context) {
        if (tts != null) return
        tts = TextToSpeech(ctx.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val t = tts ?: return@TextToSpeech
                val r = t.setLanguage(Locale.getDefault())
                if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
                    t.setLanguage(Locale.ENGLISH)
                }
                t.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        speaking = true
                        speakingSince = System.currentTimeMillis()
                    }

                    override fun onDone(utteranceId: String?) {
                        speaking = false
                        quietUntil = System.currentTimeMillis() + 800
                    }

                    override fun onStop(utteranceId: String?, interrupted: Boolean) {
                        speaking = false
                        quietUntil = System.currentTimeMillis() + 800
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        speaking = false
                        quietUntil = System.currentTimeMillis() + 800
                    }
                })
                synchronized(this) {
                    ready = true
                    pending.forEach { speakNow(it) }
                    pending.clear()
                }
            }
        }
    }

    @Synchronized
    fun say(text: String) {
        if (text.isBlank()) return
        if (!ready) {
            pending.add(text)
            return
        }
        speakNow(text)
    }

    private fun speakNow(text: String) {
        tts?.speak(text.take(3500), TextToSpeech.QUEUE_ADD, null, "hex-${System.nanoTime()}")
    }
}
