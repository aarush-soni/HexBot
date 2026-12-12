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
        Toggleable.WIFI -> flip(ctx, what, Settings.ACTION_WIFI_SETTINGS, listOf("wi-fi", "wifi"), on, "Wi-Fi", true, emptyList(), listOf("wi-fi", "wifi", "internet"))
        Toggleable.BLUETOOTH -> flip(ctx, what, Settings.ACTION_BLUETOOTH_SETTINGS, listOf("bluetooth"), on, "Bluetooth", true, emptyList(), listOf("bluetooth"))
        Toggleable.AIRPLANE -> flip(
            ctx, what, Settings.ACTION_AIRPLANE_MODE_SETTINGS, listOf("airplane", "aeroplane", "flight mode"), on, "Airplane mode", true,
            emptyList(), listOf("airplane", "aeroplane", "flight mode"),
        )
        Toggleable.DATA -> flip(
            ctx, what, Settings.ACTION_DATA_ROAMING_SETTINGS, listOf("mobile data", "cellular data"), on, "Mobile data", false,
            listOf("roaming"), listOf("mobile data", "cellular data"),
        )
        Toggleable.INTERNET -> {
            val a = toggle(ctx, Toggleable.WIFI, on)
            val b = toggle(ctx, Toggleable.DATA, on)
            "$a $b"
        }
        Toggleable.FLASHLIGHT -> "" // handled directly by the Executor
    }

    private suspend fun flip(
        ctx: Context, what: Toggleable, action: String, hints: List<String>, on: Boolean, name: String, firstSwitch: Boolean,
        avoid: List<String>, qsHints: List<String>,
    ): String {
        val state = if (on) "on" else "off"
        // Ask Android first: if it's already the way you want, there is nothing to press.
        if (SystemState.isOn(ctx, what) == on) return "$name was already $state."

        val svc = HexAccessibilityService.instance
        try {
            open(ctx, Intent(action))
        } catch (e: Exception) {
            if (svc == null) return "I couldn't open the $name settings on this phone."
        }
        if (svc == null) return "I opened $name settings.$NO_SERVICE"

        val probe = { SystemState.isOn(ctx, what) }
        var result = svc.setSwitch(hints, avoid, on, firstSwitch, probe)
        if (result == SwitchResult.NOT_FOUND || result == SwitchResult.STUCK) {
            if (result == SwitchResult.NOT_FOUND) HexLog.add("hex", "(debug) I saw: " + svc.describeScreen())
            // Backup plan: the Quick Settings panel.
            val viaPanel = svc.quickToggle(qsHints, on, probe)
            if (viaPanel == SwitchResult.DONE || viaPanel == SwitchResult.ALREADY || viaPanel == SwitchResult.TAPPED) result = viaPanel
        }
        return when (result) {
            SwitchResult.DONE -> "$name is now $state."
            SwitchResult.ALREADY -> "$name was already $state."
            SwitchResult.TAPPED -> "I tapped the $name switch, but I can't tell if it changed. Please check."
            SwitchResult.STUCK -> "I tapped the $name switch, but Android says it's still not $state. Please flip it yourself."
            SwitchResult.NOT_FOUND -> "I couldn't find the $name switch, so please flip it yourself.$OVERLAY"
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
