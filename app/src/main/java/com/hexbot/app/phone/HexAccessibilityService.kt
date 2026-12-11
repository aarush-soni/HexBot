package com.hexbot.app.phone

import android.accessibilityservice.AccessibilityService
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class SwitchResult { DONE, ALREADY, NOT_FOUND }
enum class StopResult { DONE, ALREADY, NOT_FOUND }

/**
 * "Phone control": lets HexBot press buttons in other screens, the way you would with your finger.
 *
 * This is how HexBot flips Wi-Fi / Bluetooth / mobile data / airplane mode (Android does not let normal
 * apps do that directly), force-stops apps, and taps "Send" after you confirm a message.
 *
 * It does NOTHING on its own: it ignores every screen event unless HexBot is in the middle of a command
 * you just gave. It never reads, stores or sends what is on your screen.
 */
class HexAccessibilityService : AccessibilityService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile private var armedPackage: String? = null
    @Volatile private var armedUntil = 0L
    @Volatile private var sending = false

    override fun onServiceConnected() {
        instance = this
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        if (instance === this) instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        scope.cancel()
        super.onDestroy()
    }

    override fun onInterrupt() {}

    // ------------------------------------------------------------------ auto-tap "Send"

    /** After you say yes to a message, tap the Send button of [pkg] when it shows up (for up to 20 seconds). */
    fun armSend(pkg: String) {
        armedPackage = pkg
        armedUntil = SystemClock.uptimeMillis() + 20_000L
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = armedPackage ?: return          // not armed: ignore everything
        if (SystemClock.uptimeMillis() > armedUntil) {
            armedPackage = null
            return
        }
        if (event?.packageName?.toString() != pkg || sending) return
        sending = true
        scope.launch {
            try {
                delay(900) // let the chat finish loading with the message filled in
                val btn = findSend(rootInActiveWindow, pkg)
                if (btn != null && click(btn)) armedPackage = null
            } finally {
                sending = false
            }
        }
    }

    private fun findSend(root: AccessibilityNodeInfo?, pkg: String): AccessibilityNodeInfo? {
        root ?: return null
        root.findAccessibilityNodeInfosByViewId("$pkg:id/send")?.firstOrNull { it.isEnabled }?.let { return it }
        return root.findAccessibilityNodeInfosByText("Send")?.firstOrNull { n ->
            n.isEnabled && (n.isClickable || n.parent?.isClickable == true) &&
                (n.contentDescription?.toString().equals("Send", true) || n.text?.toString().equals("Send", true))
        }
    }

    // ------------------------------------------------------------------ settings switches

    /**
     * Call right after opening a Settings page. Finds the switch, flips it if needed, confirms any dialog,
     * then presses Back so you land where you were.
     */
    suspend fun setSwitch(hints: List<String>, want: Boolean, firstSwitch: Boolean): SwitchResult {
        delay(700)
        var node: AccessibilityNodeInfo? = null
        val end = SystemClock.uptimeMillis() + 5_000L
        while (SystemClock.uptimeMillis() < end) {
            node = findSwitch(rootInActiveWindow, hints, firstSwitch)
            if (node != null) break
            delay(300)
        }
        if (node == null) return SwitchResult.NOT_FOUND

        if (node.isChecked == want) {
            back(1)
            return SwitchResult.ALREADY
        }
        click(node)
        delay(800)
        // Some switches ask "Turn off mobile data?" — press the dialog's main button.
        rootInActiveWindow?.findAccessibilityNodeInfosByViewId("android:id/button1")?.firstOrNull()?.let {
            click(it)
            delay(500)
        }
        back(1)
        return SwitchResult.DONE
    }

    private fun findSwitch(root: AccessibilityNodeInfo?, hints: List<String>, firstSwitch: Boolean): AccessibilityNodeInfo? {
        root ?: return null
        val switches = ArrayList<AccessibilityNodeInfo>()
        collect(root) { n ->
            val cls = n.className?.toString().orEmpty()
            if (n.isCheckable && (cls.contains("Switch") || cls.contains("Toggle") || cls.contains("CheckBox"))) switches.add(n)
        }
        for (sw in switches) {
            val label = labelOf(sw).lowercase()
            if (hints.any { label.contains(it) }) return sw
        }
        return if (firstSwitch) switches.firstOrNull() else null
    }

    private fun labelOf(sw: AccessibilityNodeInfo): String {
        var cur: AccessibilityNodeInfo? = sw
        var depth = 0
        while (cur != null && depth < 4) {
            val sb = StringBuilder()
            collect(cur) { n ->
                n.text?.let { sb.append(it).append(' ') }
                n.contentDescription?.let { sb.append(it).append(' ') }
            }
            if (sb.isNotBlank()) return sb.toString()
            cur = cur.parent
            depth++
        }
        return ""
    }

    // ------------------------------------------------------------------ force stop

    /** Call right after opening an app's "App info" page. */
    suspend fun forceStop(): StopResult {
        delay(900)
        var btn: AccessibilityNodeInfo? = null
        val end = SystemClock.uptimeMillis() + 5_000L
        while (SystemClock.uptimeMillis() < end) {
            btn = findByText(rootInActiveWindow, setOf("force stop", "force close"))
            if (btn != null) break
            delay(300)
        }
        if (btn == null) return StopResult.NOT_FOUND
        if (!btn.isEnabled) {
            back(1)
            return StopResult.ALREADY
        }
        click(btn)
        delay(800)
        val ok = rootInActiveWindow?.findAccessibilityNodeInfosByViewId("android:id/button1")?.firstOrNull()
            ?: findByText(rootInActiveWindow, setOf("ok", "force stop", "yes"))
        ok?.let { click(it) }
        delay(500)
        back(1)
        return StopResult.DONE
    }

    // ------------------------------------------------------------------ helpers

    private fun findByText(root: AccessibilityNodeInfo?, texts: Set<String>): AccessibilityNodeInfo? {
        root ?: return null
        var found: AccessibilityNodeInfo? = null
        collect(root) { n ->
            if (found == null && n.text?.toString()?.trim()?.lowercase() in texts) found = n
        }
        return found
    }

    private fun collect(node: AccessibilityNodeInfo, visit: (AccessibilityNodeInfo) -> Unit) {
        visit(node)
        for (i in 0 until node.childCount) {
            val c = node.getChild(i) ?: continue
            collect(c, visit)
        }
    }

    private fun click(node: AccessibilityNodeInfo): Boolean {
        var c: AccessibilityNodeInfo? = node
        while (c != null && !c.isClickable) c = c.parent
        return c?.performAction(AccessibilityNodeInfo.ACTION_CLICK) ?: false
    }

    private suspend fun back(times: Int) {
        repeat(times) {
            delay(250)
            performGlobalAction(GLOBAL_ACTION_BACK)
        }
    }

    companion object {
        @Volatile var instance: HexAccessibilityService? = null
    }
}
