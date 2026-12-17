package com.hexbot.app.voice

import android.Manifest
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.content.ContextCompat
import com.hexbot.app.HexLog
import com.hexbot.app.brain.Command
import com.hexbot.app.brain.CommandParser
import com.hexbot.app.brain.Executor
import com.hexbot.app.brain.Reply
import com.hexbot.app.phone.LocationHelper
import com.hexbot.app.schedule.HexNotifications
import com.hexbot.app.schedule.Store
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer

/**
 * Always-on listener, in two parts that share one microphone stream:
 *
 *  1. A "wake" recognizer that can ONLY hear a few phrases ("hey hex" and sound-alikes). Because its
 *     vocabulary is tiny, it is far more reliable than a general recognizer for this one job.
 *  2. A normal offline recognizer, used for commands said in the same breath ("Hey Hex, set an alarm")
 *     and as the offline fallback.
 *
 * When you say "Hey Hex" and then pause, HexBot hands the microphone to the phone's speech service
 * for the command (more accurate). All audio from the always-on part is processed on the phone and discarded.
 */
class WakeWordService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var loop: Job? = null

    private class WakeHit(val wakeWords: Int, val hasCommand: Boolean)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        HexNotifications.ensureChannels(this)
        val n = HexNotifications.foreground(this, "Starting…")
        if (Build.VERSION.SDK_INT >= 30) {
            var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            // The location type lets "what's the weather here" work while the screen is off.
            // Android 14 refuses it unless location permission is already granted, so only add it then.
            if (LocationHelper.hasPermission(this)) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            startForeground(HexNotifications.ID_SERVICE, n, type)
        } else {
            startForeground(HexNotifications.ID_SERVICE, n)
        }
        VoiceState.status.value = "Starting…"
        if (loop?.isActive != true) loop = scope.launch { listen() }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        VoiceState.listening.value = false
        VoiceState.level.value = 0f
        if (VoiceState.status.value == LISTENING || VoiceState.status.value.startsWith("Starting")) {
            VoiceState.status.value = "Not listening"
        }
        super.onDestroy()
    }

    private fun idle() {
        VoiceState.status.value = LISTENING
    }

    private fun buzz() {
        try {
            getSystemService(Vibrator::class.java)
                ?.vibrate(VibrationEffect.createOneShot(60, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (e: Exception) {
            // no vibrator: no problem
        }
    }

    private fun textOf(json: String): String = JSONObject(json).optString("text").trim()

    /** Reads what the wake recognizer heard, e.g. "hey hex" or "hey hex [unk] [unk]". */
    private fun parseWakeHit(text: String): WakeHit? {
        val tokens = text.split(" ").filter { it.isNotEmpty() }
        val start = if (tokens.firstOrNull() == "[unk]") 1 else 0
        val wakeTokens = tokens.drop(start).takeWhile { it != "[unk]" }
        if (wakeTokens.isEmpty()) return null
        if (!CommandParser.splitWake(wakeTokens.joinToString(" ")).first) return null
        val hasCommand = tokens.drop(start + wakeTokens.size).any { it == "[unk]" }
        return WakeHit(wakeTokens.size, hasCommand)
    }

    /** The command part of "hey hex set an alarm", even if the wake word itself was misheard. */
    private fun commandFrom(heard: String, hit: WakeHit): String {
        val (woke, rest) = CommandParser.splitWake(heard)
        if (woke) return rest
        return heard.split(" ").filter { it.isNotEmpty() }.drop(hit.wakeWords).joinToString(" ")
    }

    private suspend fun listen() {
        val ctx = applicationContext
        Speaker.init(ctx)

        if (!ModelManager.isInstalled(ctx)) {
            VoiceState.status.value = "Voice model missing. Download it in the app."
            stopSelf()
            return
        }

        var model: Model? = null
        var fullRec: Recognizer? = null
        var wakeRec: Recognizer? = null
        var audio: AudioRecord? = null
        var failure: String? = null
        try {
            VoiceState.status.value = "Loading voice model…"
            LibVosk.setLogLevel(LogLevel.WARNINGS)
            val m = Model(ModelManager.dir(ctx).absolutePath)
            model = m
            val full = Recognizer(m, SAMPLE_RATE.toFloat())
            fullRec = full
            val wake = Recognizer(m, SAMPLE_RATE.toFloat(), WAKE_GRAMMAR)
            wakeRec = wake

            val minBuf = AudioRecord.getMinBufferSize(
                SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
            )
            val a = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuf, 8192) * 2,
            )
            audio = a
            if (a.state != AudioRecord.STATE_INITIALIZED) {
                failure = "Couldn't open the microphone. Is another app using it?"
                return
            }
            a.startRecording()
            VoiceState.listening.value = true
            idle()
            HexNotifications.updateForeground(ctx, "Listening for “Hey Hex”")
            HexLog.add("hex", "I'm listening. Say “Hey Hex”, wait for the buzz, then say your command.")

            val buf = ShortArray(1600) // 100 ms of audio
            var armedUntil = 0L        // offline two-step: next sentence is the command
            var wasBusy = false
            var lastTrigger = 0L
            var fText: String? = null  // latest sentence from the open-vocabulary recognizer
            var fAt = 0L
            var gHit: WakeHit? = null  // latest wake phrase from the wake recognizer
            var gAt = 0L

            /** "Hey Hex" was said on its own. Get the command with the accurate recognizer, or offline. */
            suspend fun twoStep(isFollowUp: Boolean = false) {
                lastTrigger = System.currentTimeMillis()
                val store = Store(ctx)
                val greeting = when (store.honorific) {
                    "sir" -> "Yes, sir"
                    "maam" -> "Yes, ma'am"
                    else -> null
                }
                // Greet by voice only if the last interaction was at least 2 minutes ago; otherwise the usual buzz.
                val greet = !isFollowUp && greeting != null &&
                    lastTrigger - VoiceState.lastInteractionAt >= GREET_GAP_MS
                VoiceState.lastInteractionAt = lastTrigger
                val useGoogle = store.engine == "google" && CommandRecognizer.available(ctx)
                if (useGoogle) {
                    if (greet) {
                        Speaker.say(greeting!!)
                        delay(300)
                        var waited = 0
                        while (Speaker.isBusy() && waited < 3000) {
                            delay(100)
                            waited += 100
                        }
                    } else if (!isFollowUp) {
                        buzz()
                    }
                    VoiceState.status.value = "Listening for your command…"
                    VoiceState.caption.value = ""
                    VoiceState.level.value = 0f
                    a.stop() // free the microphone for the phone's speech service
                    val heard = CommandRecognizer.listen(ctx) { VoiceState.caption.value = it }
                    a.startRecording()
                    full.reset()
                    wake.reset()
                    lastTrigger = System.currentTimeMillis()
                    when (heard) {
                        is Heard.Text -> {
                            VoiceState.caption.value = heard.text
                            dispatch(heard.text)
                        }
                        Heard.Silence -> {
                            if (!isFollowUp) HexLog.add("hex", "I didn't catch that.")
                            idle()
                        }
                        is Heard.Failed -> {
                            VoiceState.status.value = "Phone speech service unavailable. Using offline mode."
                            armedUntil = lastTrigger + ARMED_MS
                            if (!isFollowUp) Speaker.say("Yes?")
                        }
                    }
                } else {
                    armedUntil = lastTrigger + ARMED_MS
                    VoiceState.status.value = "Yes? I'm listening…"
                    if (!isFollowUp) Speaker.say(if (greet) greeting!! else "Yes?")
                }
            }

            /** During a phone call: let go of the microphone, and take it back when the call is over. */
            suspend fun pauseForCall() {
                a.stop()
                VoiceState.level.value = 0f
                VoiceState.status.value = "Paused during your call"
                val am = getSystemService(AudioManager::class.java)
                val begin = System.currentTimeMillis()
                var normalSince = 0L
                while (currentCoroutineContext().isActive && VoiceState.paused.value) {
                    delay(500)
                    val t = System.currentTimeMillis()
                    if (am.mode != AudioManager.MODE_NORMAL) normalSince = 0L
                    else if (normalSince == 0L) normalSince = t
                    // Back to normal audio for 3 seconds (after at least 8) means the call has ended.
                    if (t - begin > 8_000 && normalSince != 0L && t - normalSince > 3_000) VoiceState.paused.value = false
                    if (t - begin > 4 * 3_600_000L) VoiceState.paused.value = false
                }
                a.startRecording()
                full.reset()
                wake.reset()
                fText = null
                gHit = null
                idle()
            }

            while (currentCoroutineContext().isActive) {
                if (VoiceState.paused.value) {
                    pauseForCall()
                    continue
                }
                if (VoiceState.micHold) {
                    // Volume change in progress: let go of the microphone for a moment, then take it back.
                    a.stop()
                    VoiceState.level.value = 0f
                    val began = System.currentTimeMillis()
                    while (currentCoroutineContext().isActive && VoiceState.micHold && System.currentTimeMillis() - began < 8_000) delay(100)
                    VoiceState.micHold = false
                    a.startRecording()
                    full.reset()
                    wake.reset()
                    fText = null
                    gHit = null
                    continue
                }
                val n = a.read(buf, 0, buf.size)
                if (n <= 0) continue

                // Don't listen while HexBot is talking, so it can't hear itself.
                if (Speaker.isBusy()) {
                    wasBusy = true
                    VoiceState.level.value = 0f
                    continue
                }
                if (wasBusy) {
                    full.reset()
                    wake.reset()
                    fText = null
                    gHit = null
                    wasBusy = false
                    if (VoiceState.followUp) {
                        VoiceState.followUp = false
                        twoStep(isFollowUp = true) // answer to HexBot's question: no "Hey Hex" needed
                    }
                    continue
                }

                // Safety net: if the "I asked a question" speech was too short to notice, still listen for the answer.
                if (VoiceState.followUp && System.currentTimeMillis() - VoiceState.followUpAt > 3500) {
                    VoiceState.followUp = false
                    full.reset()
                    wake.reset()
                    twoStep(isFollowUp = true)
                    continue
                }

                // Mic loudness for the orb animation
                var sum = 0.0
                for (k in 0 until n) {
                    val v = buf[k].toDouble()
                    sum += v * v
                }
                val rms = Math.sqrt(sum / n) / 32768.0
                VoiceState.level.value = (rms * 7.0).coerceIn(0.0, 1.0).toFloat()

                val now = System.currentTimeMillis()
                if (armedUntil != 0L && now > armedUntil) {
                    armedUntil = 0L
                    idle()
                }

                val fFinal = full.acceptWaveForm(buf, n)
                val gFinal = wake.acceptWaveForm(buf, n)

                if (fFinal) {
                    val t = textOf(full.result)
                    if (t.isNotEmpty()) {
                        fText = t
                        fAt = now
                        VoiceState.caption.value = t
                    }
                } else {
                    val p = JSONObject(full.partialResult).optString("partial").trim()
                    if (p.isNotEmpty()) VoiceState.caption.value = p
                }
                if (gFinal) {
                    val hit = parseWakeHit(textOf(wake.result))
                    if (hit != null) {
                        gHit = hit
                        gAt = now
                    }
                }
                if (fText != null && now - fAt > 3000) fText = null
                if (gHit != null && now - gAt > 3000) gHit = null

                val f = fText
                val g = gHit

                // 1) Offline two-step: the sentence after "Yes?" is the command.
                if (armedUntil != 0L && f != null && fAt > lastTrigger) {
                    val (woke, rest) = CommandParser.splitWake(f)
                    fText = null
                    gHit = null
                    if (!(woke && rest.isEmpty())) {
                        armedUntil = 0L
                        idle()
                        dispatch(if (woke) rest else f)
                    }
                    continue
                }

                // Right after a trigger, ignore repeats of the same sentence.
                if (now - lastTrigger < COOLDOWN_MS) {
                    gHit = null
                    if (armedUntil == 0L) fText = null
                    continue
                }

                // 2) A wake phrase was heard.
                if (g != null) {
                    if (!g.hasCommand) {
                        // just "Hey Hex"
                        fText = null
                        gHit = null
                        twoStep()
                        continue
                    }
                    // "Hey Hex, <command>" in one breath: use the transcript of that same sentence.
                    if (f != null && Math.abs(fAt - gAt) < 1500) {
                        fText = null
                        gHit = null
                        lastTrigger = now
                        val cmd = commandFrom(f, g)
                        if (cmd.isEmpty() || CommandParser.parse(cmd) is Command.Unknown) {
                            twoStep() // couldn't make sense of it: ask again with the accurate recognizer
                        } else {
                            dispatch(cmd)
                        }
                        continue
                    }
                    if (now - gAt > 900) {
                        gHit = null
                        twoStep()
                        continue
                    }
                } else if (f != null) {
                    // The wake recognizer missed it, but the general one caught it.
                    val (woke, rest) = CommandParser.splitWake(f)
                    if (woke) {
                        fText = null
                        if (rest.isEmpty()) {
                            twoStep()
                        } else {
                            lastTrigger = now
                            dispatch(rest)
                        }
                        continue
                    }
                }
            }
        } catch (e: Throwable) {
            failure = "Listening stopped: ${e.message ?: e.javaClass.simpleName}"
        } finally {
            VoiceState.listening.value = false
            VoiceState.level.value = 0f
            VoiceState.status.value = failure ?: "Not listening"
            if (failure != null) HexLog.add("hex", failure)
            try { audio?.stop() } catch (e: Exception) { /* already stopped */ }
            audio?.release()
            wakeRec?.close()
            fullRec?.close()
            model?.close()
        }
    }

    private fun dispatch(heard: String) {
        scope.launch {
            VoiceState.status.value = "Working on it…"
            VoiceState.lastInteractionAt = System.currentTimeMillis()
            HexLog.add("you", heard)
            val reply = try {
                Executor(applicationContext).handle(heard)
            } catch (e: Exception) {
                Reply("Sorry, something went wrong.")
            }
            HexLog.add("hex", reply.text)
            VoiceState.followUp = reply.expectReply
            // A silent reply (quick screen controls): listen again almost at once instead of after the usual wait.
            VoiceState.followUpAt = System.currentTimeMillis() - if (reply.expectReply && reply.speech.isBlank()) 3000L else 0L
            VoiceState.lastInteractionAt = System.currentTimeMillis()
            Speaker.say(reply.speech)
            if (VoiceState.listening.value) idle()
        }
    }

    companion object {
        const val ACTION_STOP = "com.hexbot.app.STOP"
        const val LISTENING = "Listening for “Hey Hex”"
        private const val SAMPLE_RATE = 16000
        private const val ARMED_MS = 7000L
        private const val COOLDOWN_MS = 2500L
        private const val GREET_GAP_MS = 120_000L

        /** The only things the wake recognizer is allowed to hear. Everything else becomes [unk]. */
        private const val WAKE_GRAMMAR =
            "[\"hey hex\", \"hey hacks\", \"hey hecks\", \"hey ex\", \"hex\", \"hacks\", \"[unk]\"]"

        fun start(ctx: Context): Boolean {
            if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                return false
            }
            ContextCompat.startForegroundService(ctx, Intent(ctx, WakeWordService::class.java))
            return true
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, WakeWordService::class.java))
        }
    }
}
