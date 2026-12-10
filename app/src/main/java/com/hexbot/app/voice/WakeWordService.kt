package com.hexbot.app.voice

import android.Manifest
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import com.hexbot.app.HexLog
import com.hexbot.app.brain.CommandParser
import com.hexbot.app.brain.Executor
import com.hexbot.app.schedule.HexNotifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer

/**
 * Always-on listener. Audio is recognized on the phone (offline) and thrown away.
 * Only text that starts with "Hey Hex" / "Hex" is acted on.
 */
class WakeWordService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var loop: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        HexNotifications.ensureChannels(this)
        val n = HexNotifications.foreground(this, "Starting…")
        if (Build.VERSION.SDK_INT >= 30) {
            startForeground(HexNotifications.ID_SERVICE, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(HexNotifications.ID_SERVICE, n)
        }
        if (loop?.isActive != true) loop = scope.launch { listen() }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        running = false
        super.onDestroy()
    }

    private suspend fun listen() {
        val ctx = applicationContext
        Speaker.init(ctx)

        if (!ModelManager.isInstalled(ctx)) {
            HexLog.add("hex", "The voice model isn't downloaded yet. Open HexBot and tap Download.")
            stopSelf()
            return
        }

        var model: Model? = null
        var rec: Recognizer? = null
        var audio: AudioRecord? = null
        try {
            LibVosk.setLogLevel(LogLevel.WARNINGS)
            val m = Model(ModelManager.dir(ctx).absolutePath)
            model = m
            val r = Recognizer(m, SAMPLE_RATE.toFloat())
            rec = r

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
                HexLog.add("hex", "I couldn't start the microphone.")
                stopSelf()
                return
            }
            a.startRecording()
            running = true
            HexNotifications.updateForeground(ctx, "Listening for “Hey Hex”")
            HexLog.add("hex", "Listening. Say “Hey Hex” followed by a command.")

            val buf = ShortArray(4000)
            var armedUntil = 0L
            var wasBusy = false

            while (currentCoroutineContext().isActive) {
                val n = a.read(buf, 0, buf.size)
                if (n <= 0) continue

                // Don't listen while HexBot is talking, so it can't hear itself.
                if (Speaker.isBusy()) {
                    wasBusy = true
                    continue
                }
                if (wasBusy) {
                    r.reset()
                    wasBusy = false
                    continue
                }

                if (!r.acceptWaveForm(buf, n)) continue
                val heard = JSONObject(r.result).optString("text").trim()
                if (heard.isEmpty()) continue

                val (woke, rest) = CommandParser.splitWake(heard)
                val now = System.currentTimeMillis()
                when {
                    woke && rest.isEmpty() -> {
                        armedUntil = now + ARMED_MS
                        Speaker.say("Yes?")
                    }
                    woke -> {
                        armedUntil = 0
                        dispatch(heard)
                    }
                    now < armedUntil -> {
                        armedUntil = 0
                        dispatch(heard)
                    }
                    // otherwise: not for us, ignore and forget it
                }
            }
        } catch (e: Exception) {
            HexLog.add("hex", "Listening stopped: ${e.message ?: e.javaClass.simpleName}")
        } finally {
            running = false
            try { audio?.stop() } catch (e: Exception) { /* already stopped */ }
            audio?.release()
            rec?.close()
            model?.close()
        }
    }

    private fun dispatch(heard: String) {
        scope.launch {
            HexLog.add("you", heard)
            val reply = try {
                Executor(applicationContext).handle(heard)
            } catch (e: Exception) {
                "Sorry, something went wrong."
            }
            HexLog.add("hex", reply)
            Speaker.say(reply)
        }
    }

    companion object {
        const val ACTION_STOP = "com.hexbot.app.STOP"
        private const val SAMPLE_RATE = 16000
        private const val ARMED_MS = 7000L

        @Volatile var running = false
            private set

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
