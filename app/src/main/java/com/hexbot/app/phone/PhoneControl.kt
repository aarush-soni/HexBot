package com.hexbot.app.phone

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import com.hexbot.app.HexLog
import com.hexbot.app.brain.Toggleable

/** Switches Wi-Fi, Bluetooth, mobile data and airplane mode, and force-stops apps, through [HexAccessibilityService]. */
object PhoneControl {
    /** True when "Phone control" is switched on in Android's Accessibility settings. */
    fun enabled(ctx: Context): Boolean {
        if (HexAccessibilityService.instance != null) return true
        val flat = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        val me = ComponentName(ctx, HexAccessibilityService::class.java).flattenToString()
        return flat.split(':').any { it.equals(me, true) }
    }

    private fun open(ctx: Context, intent: Intent) {
        ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private const val NO_SERVICE = " To let me flip it for you, switch on Phone control in HexBot's Setup tab."
    private const val OVERLAY = " If nothing opened, allow Display over other apps for HexBot."

    suspend fun toggle(ctx: Context, what: Toggleable, on: Boolean): String = when (what) {
        Toggleable.WIFI -> flip(ctx, Settings.ACTION_WIFI_SETTINGS, listOf("wi-fi", "wifi"), on, "Wi-Fi", true)
        Toggleable.BLUETOOTH -> flip(ctx, Settings.ACTION_BLUETOOTH_SETTINGS, listOf("bluetooth"), on, "Bluetooth", true)
        Toggleable.AIRPLANE -> flip(
            ctx, Settings.ACTION_AIRPLANE_MODE_SETTINGS, listOf("airplane", "aeroplane", "flight mode"), on, "Airplane mode", true,
        )
        Toggleable.DATA -> flip(
            ctx, Settings.ACTION_DATA_ROAMING_SETTINGS, listOf("mobile data", "cellular data"), on, "Mobile data", false, listOf("roaming"),
        )
        Toggleable.INTERNET -> {
            val a = flip(ctx, Settings.ACTION_WIFI_SETTINGS, listOf("wi-fi", "wifi"), on, "Wi-Fi", true)
            val b = flip(ctx, Settings.ACTION_DATA_ROAMING_SETTINGS, listOf("mobile data", "cellular data"), on, "Mobile data", false, listOf("roaming"))
            "$a $b"
        }
        Toggleable.FLASHLIGHT -> "" // handled directly by the Executor
    }

    private suspend fun flip(
        ctx: Context, action: String, hints: List<String>, on: Boolean, name: String, firstSwitch: Boolean,
        avoid: List<String> = emptyList(),
    ): String {
        try {
            open(ctx, Intent(action))
        } catch (e: Exception) {
            return "I couldn't open the $name settings on this phone."
        }
        val svc = HexAccessibilityService.instance
            ?: return "I opened $name settings.$NO_SERVICE"
        val state = if (on) "on" else "off"
        val result = svc.setSwitch(hints, avoid, on, firstSwitch)
        if (result == SwitchResult.NOT_FOUND) {
            // Kept only in the in-app chat (memory), so a failure can be diagnosed.
            HexLog.add("hex", "(debug) I saw: " + svc.describeScreen())
        }
        return when (result) {
            SwitchResult.DONE -> "$name is now $state."
            SwitchResult.ALREADY -> "$name was already $state."
            SwitchResult.TAPPED -> "I tapped the $name switch, but I can't tell if it changed. Please check."
            SwitchResult.STUCK -> "I tapped the $name switch, but it didn't change. Please flip it yourself."
            SwitchResult.NOT_FOUND -> "I opened $name settings but couldn't find the switch, so please flip it yourself.$OVERLAY"
        }
    }

    suspend fun forceStop(ctx: Context, pkg: String, label: String): String {
        try {
            open(ctx, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))
        } catch (e: Exception) {
            return "I couldn't open $label's info page."
        }
        val svc = HexAccessibilityService.instance
            ?: return "Android doesn't let apps close other apps by themselves. I opened $label's info page, so tap Force stop.$NO_SERVICE"
        return when (svc.forceStop()) {
            StopResult.DONE -> "Closed $label."
            StopResult.ALREADY -> "$label wasn't running."
            StopResult.NOT_FOUND -> "I opened $label's info page but couldn't find Force stop. Please tap it yourself.$OVERLAY"
        }
    }
}
