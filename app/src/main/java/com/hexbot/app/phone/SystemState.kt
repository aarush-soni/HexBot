package com.hexbot.app.phone

import android.content.Context
import android.net.wifi.WifiManager
import android.provider.Settings
import com.hexbot.app.brain.Toggleable

/** Reads the REAL on/off state from Android, so HexBot never has to guess from what a Settings screen shows. */
object SystemState {
    /** true = on, false = off, null = can't tell on this phone. */
    fun isOn(ctx: Context, what: Toggleable): Boolean? = try {
        val cr = ctx.contentResolver
        when (what) {
            Toggleable.WIFI -> ctx.applicationContext.getSystemService(Context.WIFI_SERVICE).let { (it as? WifiManager)?.isWifiEnabled }
            Toggleable.BLUETOOTH -> Settings.Global.getInt(cr, "bluetooth_on", -1).takeIf { it >= 0 }?.let { it != 0 }
            Toggleable.AIRPLANE -> Settings.Global.getInt(cr, Settings.Global.AIRPLANE_MODE_ON, -1).takeIf { it >= 0 }?.let { it != 0 }
            Toggleable.DATA -> Settings.Global.getInt(cr, "mobile_data", -1).takeIf { it >= 0 }?.let { it != 0 }
            else -> null
        }
    } catch (e: Exception) {
        null
    }
}
