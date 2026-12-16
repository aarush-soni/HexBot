package com.hexbot.app.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

/** What came back from one "listen for a command" attempt. */
sealed interface Heard {
    data class Text(val text: String) : Heard
    data object Silence : Heard
    data class Failed(val code: Int) : Heard
}

/**
 * Understands the command you say after "Hey Hex" using the phone's own speech service
 * (on most phones that is Google's). It is far more accurate than the small offline model.
 * No API key is involved: it is a normal Android feature.
 */
object CommandRecognizer {
    fun available(ctx: Context): Boolean = SpeechRecognizer.isRecognitionAvailable(ctx)

    suspend fun listen(ctx: Context, onPartial: (String) -> Unit): Heard =
        withContext(Dispatchers.Main) {
            withTimeoutOrNull(12_000L) {
                suspendCancellableCoroutine<Heard> { cont ->
                    val recognizer = SpeechRecognizer.createSpeechRecognizer(ctx)
                    var finished = false

                    fun finish(result: Heard) {
                        if (finished) return
                        finished = true
                        try {
                            recognizer.destroy()
                        } catch (e: Exception) {
                            // already gone
                        }
                        if (cont.isActive) cont.resume(result)
                    }

                    recognizer.setRecognitionListener(object : RecognitionListener {
                        override fun onReadyForSpeech(params: Bundle?) {}
                        override fun onBeginningOfSpeech() {}
                        override fun onRmsChanged(rmsdB: Float) {}
                        override fun onBufferReceived(buffer: ByteArray?) {}
                        override fun onEndOfSpeech() {}
                        override fun onEvent(eventType: Int, params: Bundle?) {}

                        override fun onError(error: Int) {
                            val quiet = error == SpeechRecognizer.ERROR_NO_MATCH ||
                                error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                            finish(if (quiet) Heard.Silence else Heard.Failed(error))
                        }

                        override fun onResults(results: Bundle?) {
                            val text = results
                                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                                ?.firstOrNull()
                            finish(if (text.isNullOrBlank()) Heard.Silence else Heard.Text(text))
                        }

                        override fun onPartialResults(partialResults: Bundle?) {
                            val text = partialResults
                                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                                ?.firstOrNull()
                            if (!text.isNullOrBlank()) onPartial(text)
                        }
                    })

                    cont.invokeOnCancellation {
                        try {
                            recognizer.destroy()
                        } catch (e: Exception) {
                            // already gone
                        }
                    }

                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                        .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                        .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                        // Stop listening sooner after you finish speaking (the default waits a long time).
                        .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1100L)
                        .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 900L)
                        .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, ctx.packageName)
                    recognizer.startListening(intent)
                }
            } ?: Heard.Silence
        }
}
