package com.hexbot.app.phone

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.service.notification.StatusBarNotification
import android.telecom.TelecomManager
import androidx.core.content.ContextCompat
import com.hexbot.app.HexLog
import com.hexbot.app.brain.Conversation
import com.hexbot.app.brain.Reply
import com.hexbot.app.schedule.Store
import com.hexbot.app.voice.NotificationReader
import com.hexbot.app.voice.Speaker
import com.hexbot.app.voice.VoiceState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Asks "Incoming call from Mom. Should I pick it up?" and answers or rejects by voice.
 *
 * It works from the call's notification (normal calls, WhatsApp, Instagram and most other apps show one with
 * Answer / Decline buttons) so it needs Notification access. For normal phone calls it uses Android's own
 * answer/reject when "Answer phone calls" is allowed. After you answer, HexBot lets go of the microphone and
 * comes back by itself when the call ends.
 */
object CallAssistant {
    private val ANSWER = Regex("answer|accept|pick up", RegexOption.IGNORE_CASE)
    private val DECLINE = Regex("decline|reject|dismiss|hang up|refuse", RegexOption.IGNORE_CASE)
    private val GENERIC = Regex("incoming|calling|ringing|call|video|voice", RegexOption.IGNORE_CASE)

    private var lastKey: String? = null
    private var lastAt = 0L

    private fun answerAction(n: Notification) = n.actions?.firstOrNull { ANSWER.containsMatchIn(it.title ?: "") }
    private fun declineAction(n: Notification) = n.actions?.firstOrNull { DECLINE.containsMatchIn(it.title ?: "") }

    fun hasPermission(ctx: Context) =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ANSWER_PHONE_CALLS) == PackageManager.PERMISSION_GRANTED

    private fun appLabel(ctx: Context, pkg: String): String = try {
        ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (e: Exception) {
        pkg
    }

    private fun isDialer(ctx: Context, pkg: String): Boolean {
        val tm = ctx.getSystemService(TelecomManager::class.java)
        return pkg == tm?.defaultDialerPackage || pkg.contains("incallui") || pkg.contains("telecom") || pkg.contains("dialer")
    }

    fun onNotification(ctx: Context, sbn: StatusBarNotification) {
        val n = sbn.notification
        val answer = answerAction(n) ?: return
        if (n.category != Notification.CATEGORY_CALL && declineAction(n) == null) return
        if (!Store(ctx).callAssist) return
        // If HexBot isn't listening it couldn't hear your answer, so stay out of the way.
        if (!VoiceState.listening.value) return

        val now = System.currentTimeMillis()
        if (sbn.key == lastKey && now - lastAt < 60_000L) return
        lastKey = sbn.key
        lastAt = now

        val extras = n.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val name = listOf(title, text).firstOrNull { it.isNotBlank() && !GENERIC.containsMatchIn(it) }
            ?: title.ifBlank { "an unknown caller" }
        val kind = if (isDialer(ctx, sbn.packageName)) "call" else "${appLabel(ctx, sbn.packageName)} call"

        Conversation.set(Conversation.IncomingCall(sbn.key, sbn.packageName, now + 25_000L))
        val line = "Incoming $kind from $name. Should I pick it up?"
        HexLog.add("hex", line)
        Speaker.init(ctx)
        Speaker.say(line)
        VoiceState.followUp = true
        VoiceState.followUpAt = now
        if (answer.actionIntent == null) HexLog.add("hex", "(debug) this call notification has no answer button")
    }

    fun respond(ctx: Context, p: Conversation.IncomingCall, yes: Boolean): Reply {
        val sbn = NotificationReader.find(p.key)
            ?: return Reply("That call has already ended.")
        val tm = ctx.getSystemService(TelecomManager::class.java)
        val system = isDialer(ctx, p.pkg) && hasPermission(ctx)
        var done = false

        if (system) {
            done = try {
                if (yes) { tm.acceptRingingCall(); true } else tm.endCall()
            } catch (e: Exception) {
                false
            }
        }
        if (!done) {
            val action = (if (yes) answerAction(sbn.notification) else declineAction(sbn.notification))
            val pi: PendingIntent? = action?.actionIntent
            done = try {
                pi?.send()
                pi != null
            } catch (e: PendingIntent.CanceledException) {
                false
            }
        }
        if (!done) {
            return Reply(
                if (yes) "I couldn't pick that up. Please answer it yourself." else "I couldn't reject it. Please do it yourself."
            )
        }
        if (!yes) return Reply("Rejected the call.")

        // Let HexBot finish its sentence, then release the microphone until the call is over.
        CoroutineScope(Dispatchers.Default).launch {
            delay(1800)
            VoiceState.paused.value = true
        }
        return Reply("Picking up. I'll stay quiet until the call ends.")
    }
}
