package com.hexbot.app.voice

import android.app.Notification
import android.content.pm.PackageManager
import android.service.notification.NotificationListenerService

/**
 * Lets HexBot read your notifications aloud. Needs "Notification access" turned on
 * for HexBot in system settings. Notifications are read on demand and never stored or sent anywhere.
 */
class NotificationReader : NotificationListenerService() {

    override fun onListenerConnected() {
        instance = this
    }

    override fun onNotificationPosted(sbn: android.service.notification.StatusBarNotification?) {
        if (sbn == null || sbn.packageName == packageName) return
        try {
            com.hexbot.app.phone.CallAssistant.onNotification(applicationContext, sbn)
        } catch (e: Exception) {
            // never let a call-detection problem break notification reading
        }
    }

    override fun onListenerDisconnected() {
        instance = null
    }

    private fun describe(sbn: android.service.notification.StatusBarNotification): String {
        val pm = packageManager
        val app = try {
            pm.getApplicationLabel(pm.getApplicationInfo(sbn.packageName, 0)).toString()
        } catch (e: PackageManager.NameNotFoundException) {
            sbn.packageName
        }
        val extras = sbn.notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        return listOf(app, title, text).filter { it.isNotBlank() }.joinToString(": ")
    }

    companion object {
        @Volatile private var instance: NotificationReader? = null

        /** A currently showing notification by its key (used to answer or reject a call). */
        fun isEnabled(ctx: android.content.Context): Boolean =
            androidx.core.app.NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)

        fun find(key: String): android.service.notification.StatusBarNotification? = try {
            instance?.activeNotifications?.firstOrNull { it.key == key }
        } catch (e: Exception) {
            null
        }

        /** Latest notifications, or null if notification access isn't enabled. */
        fun recent(ownPackage: String): List<String>? {
            val svc = instance ?: return null
            return try {
                svc.activeNotifications
                    .filter { it.packageName != ownPackage && !it.isOngoing }
                    .sortedByDescending { it.postTime }
                    .take(6)
                    .map { svc.describe(it) }
            } catch (e: Exception) {
                null
            }
        }
    }
}
