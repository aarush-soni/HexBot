package com.hexbot.app.voice

import android.content.Context
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.hexbot.app.schedule.Store
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

/** HexBot's voice (Android's built-in text-to-speech, works offline). */
object Speaker {
    private var tts: TextToSpeech? = null

    @Volatile private var ready = false
    @Volatile private var speaking = false
    @Volatile private var speakingSince = 0L
    @Volatile private var quietUntil = 0L
    @Volatile private var startedCount = 0
    @Volatile private var callMode = false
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
        val app = ctx.applicationContext
        tts = TextToSpeech(app) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val t = tts ?: return@TextToSpeech
                val r = t.setLanguage(Locale.getDefault())
                if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
                    t.setLanguage(Locale.ENGLISH)
                }
                t.setAudioAttributes(attrs())
                t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        speaking = true
                        speakingSince = System.currentTimeMillis()
                        startedCount++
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
                val store = Store(app)
                applyVoice(store.voiceName)
                t.setPitch(store.voicePitch)
                synchronized(this) {
                    ready = true
                    pending.forEach { speakNow(it) }
                    pending.clear()
                }
            }
        }
    }

    private fun attrs() = AudioAttributes.Builder()
        .setUsage(if (callMode) AudioAttributes.USAGE_VOICE_COMMUNICATION else AudioAttributes.USAGE_ASSISTANT)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    /** While HexBot talks to a caller for you, its voice goes out like a call's audio instead of like media. */
    fun setCallMode(on: Boolean) {
        callMode = on
        try {
            tts?.setAudioAttributes(attrs())
        } catch (e: Exception) {
            // not ready yet: it will be applied when the engine starts
        }
    }

    // ------------------------------------------------------------------ voices

    /** English voices installed on this phone, best first (offline ones before ones that need internet). */
    fun voices(): List<Voice> {
        if (!ready) return emptyList()
        return try {
            tts?.voices.orEmpty()
                .filter { it.locale.language == "en" && !it.features.contains("notInstalled") }
                .sortedWith(
                    compareBy<Voice> { it.isNetworkConnectionRequired }
                        .thenBy { listOf("IN", "US", "GB", "AU").indexOf(it.locale.country).let { i -> if (i < 0) 9 else i } }
                        .thenBy { it.name }
                )
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun currentVoiceName(): String? = try { tts?.voice?.name } catch (e: Exception) { null }

    /** null = the phone's default voice. */
    fun applyVoice(name: String?) {
        val t = tts ?: return
        try {
            val v = if (name == null) t.defaultVoice else t.voices?.firstOrNull { it.name == name }
            if (v != null) t.voice = v
        } catch (e: Exception) {
            // keep the current voice
        }
    }

    fun setPitch(pitch: Float) {
        tts?.setPitch(pitch)
    }

    /** Speaks right now, cutting off anything already being said. */
    fun preview(text: String) {
        if (!ready) return
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "hex-preview-${System.nanoTime()}")
    }

    // ------------------------------------------------------------------ speaking

    @Synchronized
    fun say(text: String) {
        if (text.isBlank()) return
        if (!ready) {
            pending.add(text)
            return
        }
        speakNow(text)
    }

    /** Speaks [text], then calls [onDone] (also called after 12 s at most, so callers never wait forever). */
    fun sayThen(ctx: Context, text: String, onDone: () -> Unit) {
        init(ctx)
        val before = startedCount
        say(text)
        CoroutineScope(Dispatchers.Default).launch {
            val start = System.currentTimeMillis()
            while (System.currentTimeMillis() - start < 12_000L) {
                delay(200)
                if (startedCount > before && !isBusy()) break
            }
            onDone()
        }
    }

    private fun speakNow(text: String) {
        tts?.speak(text.take(3500), TextToSpeech.QUEUE_ADD, null, "hex-${System.nanoTime()}")
    }
}
