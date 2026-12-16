package com.hexbot.app.phone

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.service.notification.StatusBarNotification
import com.hexbot.app.HexLog
import com.hexbot.app.brain.AiBrain
import com.hexbot.app.brain.Conversation
import com.hexbot.app.schedule.Store
import com.hexbot.app.voice.CommandRecognizer
import com.hexbot.app.voice.Heard
import com.hexbot.app.voice.Speaker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume

/**
 * Busy mode (experimental): picks up, puts the call on speaker, tells the caller it is an AI assistant,
 * takes a message and hangs up. Android gives apps no direct way into a phone call's audio, so HexBot
 * talks through the speaker and listens through the microphone. How well that works depends on the phone.
 * Nothing is recorded or saved except a one-line summary on this phone.
 */
object BusyCall {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile private var active = false

    fun start(ctx: Context, sbn: StatusBarNotification, name: String) {
        if (active) return
        active = true
        val app = ctx.applicationContext
        scope.launch {
            try {
                session(app, sbn, name)
            } catch (e: Exception) {
                HexLog.add("hex", "(debug) busy call error: ${e.javaClass.simpleName}: ${e.message}")
            } finally {
                setSpeaker(app, false)
                Speaker.setCallMode(false)
                active = false
            }
        }
    }

    private suspend fun say(ctx: Context, text: String) {
        suspendCancellableCoroutine<Unit> { c -> Speaker.sayThen(ctx, text) { if (c.isActive) c.resume(Unit) } }
        var waited = 0
        while (Speaker.isBusy() && waited < 15_000) {
            delay(200)
            waited += 200
        }
        delay(300)
    }

    private fun setSpeaker(ctx: Context, on: Boolean) {
        val am = ctx.getSystemService(AudioManager::class.java) ?: return
        try {
            if (Build.VERSION.SDK_INT >= 31) {
                if (on) {
                    am.availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                        ?.let { am.setCommunicationDevice(it) }
                } else {
                    am.clearCommunicationDevice()
                }
            }
        } catch (e: Exception) {
            // fall through to the older way
        }
        try {
            @Suppress("DEPRECATION")
            am.isSpeakerphoneOn = on
        } catch (e: Exception) {
            // not allowed on this phone
        }
    }

    private suspend fun session(ctx: Context, sbn: StatusBarNotification, name: String) {
        val store = Store(ctx)
        val key = store.aiKey ?: return
        val owner = store.busyName.ifBlank { "my owner" }
        HexLog.add("hex", "Busy mode: answering the call from $name.")

        val r = CallAssistant.respond(
            ctx,
            Conversation.IncomingCall(sbn.key, sbn.packageName, System.currentTimeMillis() + 25_000L),
            true,
        )
        if (!CallAssistant.isConnected(ctx)) {
            HexLog.add("hex", "Busy mode couldn't pick up the call: ${r.text}")
            return
        }

        Speaker.init(ctx)
        Speaker.setCallMode(true)
        setSpeaker(ctx, true)
        delay(1500)

        val lines = ArrayList<String>()
        val greet = "Hello, this is HexBot, an AI assistant answering for $owner. " +
            "$owner can't take the call right now. Who is calling, and what would you like me to pass on?"
        say(ctx, greet)
        lines += "HexBot: $greet"

        var summary = ""
        var silent = 0
        var turns = 0
        val began = System.currentTimeMillis()
        while (turns < 8 && System.currentTimeMillis() - began < 4 * 60_000L && CallAssistant.isConnected(ctx)) {
            val heard = CommandRecognizer.listen(ctx) {}
            if (!CallAssistant.isConnected(ctx)) break
            if (heard is Heard.Text) {
                silent = 0
                lines += "Caller: ${heard.text}"
                val t = withContext(Dispatchers.IO) { AiBrain.busyTurn(key, store.aiModel, owner, lines.joinToString("\n")) }
                if (t == null) {
                    say(ctx, "Sorry, I'm having trouble. $owner will get back to you. Goodbye.")
                    break
                }
                lines += "HexBot: ${t.say}"
                if (t.summary.isNotBlank()) summary = t.summary
                say(ctx, t.say)
                if (t.end) break
            } else {
                silent++
                if (silent >= 2) {
                    say(ctx, "I can't hear you clearly. $owner will get back to you. Goodbye.")
                    break
                }
                say(ctx, "Sorry, I didn't catch that. Could you say it again?")
            }
            turns++
        }

        if (CallAssistant.isConnected(ctx)) {
            delay(500)
            CallAssistant.hangUp(ctx, sbn.key, sbn.packageName)
        }
        val stamp = SimpleDateFormat("d MMM, h:mm a", Locale.getDefault()).format(Date())
        val result = summary.ifBlank { "no message left" }
        store.addBusyLog("$stamp · $name: $result")
        HexLog.add("hex", "Busy mode: call from $name. $result")
    }
}
