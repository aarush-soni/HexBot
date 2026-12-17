package com.hexbot.app.phone

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class SwitchResult { DONE, ALREADY, NOT_FOUND, TAPPED, STUCK }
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

    // ------------------------------------------------------------------ force exit: press Volume Up twice

    @Volatile private var lastVolumeUp = 0L

    /** Two quick Volume Up presses shut HexBot down completely, in case anything goes wrong. The key still changes the volume. */
    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_VOLUME_UP && event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            val now = SystemClock.uptimeMillis()
            if (now - lastVolumeUp in 1..700) {
                lastVolumeUp = 0
                forceExit()
            } else {
                lastVolumeUp = now
            }
        }
        return false
    }

    private fun forceExit() {
        try {
            stopService(android.content.Intent(this, com.hexbot.app.voice.WakeWordService::class.java))
        } catch (e: Exception) {
            // killing the process below stops it anyway
        }
        try {
            getSystemService(android.app.NotificationManager::class.java).cancel(com.hexbot.app.schedule.HexNotifications.ID_SERVICE)
            android.widget.Toast.makeText(this, "HexBot force-stopped", android.widget.Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            // not important
        }
        android.os.Handler(mainLooper).postDelayed({ Process.killProcess(Process.myPid()) }, 500)
    }

    // ------------------------------------------------------------------ fast screen controls

    private fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, ms: Long): Boolean {
        val path = Path().apply { moveTo(x1, y1); lineTo(x2, y2) }
        val g = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, ms)).build()
        return dispatchGesture(g, null, null)
    }

    /** Scroll the page in the app on screen, like a finger would. */
    fun scroll(down: Boolean): Boolean {
        val m = resources.displayMetrics
        val x = m.widthPixels / 2f
        val a = m.heightPixels * 0.70f
        val b = m.heightPixels * 0.30f
        return if (down) swipe(x, a, x, b, 220) else swipe(x, b, x, a, 220)
    }

    /** Pinch with two fingers: zoom in = fingers move apart. */
    fun zoom(zoomIn: Boolean): Boolean {
        val m = resources.displayMetrics
        val cx = m.widthPixels / 2f
        val cy = m.heightPixels / 2f
        val near = m.widthPixels * 0.06f
        val far = m.widthPixels * 0.32f
        val (s, e) = if (zoomIn) near to far else far to near
        val left = Path().apply { moveTo(cx - s, cy); lineTo(cx - e, cy) }
        val right = Path().apply { moveTo(cx + s, cy); lineTo(cx + e, cy) }
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(left, 0, 320))
            .addStroke(GestureDescription.StrokeDescription(right, 0, 320))
            .build()
        return dispatchGesture(g, null, null)
    }

    fun globalAction(which: Int): Boolean = performGlobalAction(which)

    private fun nodeLabel(n: AccessibilityNodeInfo): String =
        (n.contentDescription?.toString() ?: n.text?.toString() ?: if (Build.VERSION.SDK_INT >= 26) n.hintText?.toString() else null).orEmpty()

    private fun findEditable(): AccessibilityNodeInfo? {
        for (root in roots()) {
            var hit: AccessibilityNodeInfo? = null
            collect(root) { n -> if (hit == null && n.isEditable && n.isVisibleToUser) hit = n }
            if (hit != null) return hit
        }
        return null
    }

    /**
     * Search inside the app on screen: opens its search box (if needed), types [query] and submits.
     * With [query] == null it only opens the box. Returns "" on success, otherwise why it failed.
     */
    suspend fun searchInApp(query: String?): String {
        var box = findEditable()
        if (box == null) {
            val re = Regex("\\bsearch\\b|\\bfind\\b", RegexOption.IGNORE_CASE)
            var icon: AccessibilityNodeInfo? = null
            for (root in roots()) {
                collect(root) { n ->
                    if (icon == null && !n.isEditable && n.isVisibleToUser && re.containsMatchIn(nodeLabel(n)) &&
                        nodeLabel(n).length < 40 && (n.isClickable || n.parent?.isClickable == true)
                    ) icon = n
                }
            }
            val i = icon ?: return "I can't see a search button in this app."
            click(i)
            var tries = 0
            while (box == null && tries < 10) {
                delay(150)
                box = findEditable()
                tries++
            }
        }
        val field = box ?: return "I opened search but couldn't find the text box."
        field.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        field.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        if (query == null) return ""
        val args = android.os.Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, query)
        }
        if (!field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) return "I couldn't type into the search box."
        delay(250)
        if (Build.VERSION.SDK_INT >= 30 &&
            field.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
        ) return ""
        // Older phones: press a visible Search button instead.
        for (root in roots()) {
            var go: AccessibilityNodeInfo? = null
            collect(root) { n ->
                if (go == null && !n.isEditable && n.isVisibleToUser &&
                    Regex("^(search|go|done)$", RegexOption.IGNORE_CASE).matches(nodeLabel(n).trim()) &&
                    (n.isClickable || n.parent?.isClickable == true)
                ) go = n
            }
            go?.let { click(it); return "" }
        }
        return "I typed it but couldn't press search."
    }

    /** Taps the Nth item of the list on screen (1 = the first one from the top). */
    fun tapResult(n: Int): Boolean {
        val m = resources.displayMetrics
        val w = m.widthPixels
        val h = m.heightPixels
        val root = rootInActiveWindow ?: return false
        class Cand(val node: AccessibilityNodeInfo, val r: Rect)
        val cands = ArrayList<Cand>()
        collect(root) { node ->
            if (node.isClickable && node.isVisibleToUser) {
                val r = Rect()
                node.getBoundsInScreen(r)
                val id = node.viewIdResourceName.orEmpty().lowercase()
                if (r.width() >= w * 0.5f && r.height() >= h * 0.045f && r.top > h * 0.08f && r.bottom < h * 0.95f &&
                    !id.contains("mini") && !id.contains("tab") && !id.contains("toolbar")
                ) cands.add(Cand(node, r))
            }
        }
        // A big clickable wrapper around other candidates is not a row itself.
        val rows = cands.filter { c -> cands.none { o -> o !== c && c.r.contains(o.r) } }
            .sortedWith(compareBy({ it.r.top }, { it.r.left }))
        val pick = rows.getOrNull(n - 1) ?: return false
        if (click(pick.node)) return true
        val path = Path().apply { moveTo(pick.r.exactCenterX(), pick.r.exactCenterY()) }
        return dispatchGesture(
            GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, 60)).build(), null, null,
        )
    }

    // ------------------------------------------------------------------ auto-tap buttons in other apps

    @Volatile private var armedIds: List<String> = emptyList()
    @Volatile private var armedLabels: List<String> = emptyList()
    @Volatile private var armedThen: Set<String> = emptySet()

    /** After you say yes to a message, tap the Send button of [pkg] when it shows up (for up to 20 seconds). */
    fun armSend(pkg: String) = armTap(pkg, listOf("$pkg:id/send"), listOf("send"), emptySet())

    /** Tap the voice/video call button in [pkg]'s chat screen (and confirm "Call?" if asked). */
    fun armCall(pkg: String, video: Boolean) = armTap(
        pkg,
        listOf("$pkg:id/${if (video) "video_call" else "voice_call"}"),
        listOf(if (video) "video call" else "voice call"),
        setOf("call", "voice call", "video call"),
    )

    /** Press the big Play button in [pkg] (Spotify's Liked Songs page). */
    fun armPlay(pkg: String) = armTap(pkg, emptyList(), listOf("play"), emptySet())

    /**
     * On Spotify's search results: tap the result whose name looks most like [query] (so a mis-heard "uulgaar"
     * still finds "Yalgaar"), then press Play if it opened a page instead of starting a song.
     * [isPlaying] says when the new music has started. [verifiable] is false when we can't tell, so we stop after one pass.
     * Returns "" on success, otherwise a short description of the screen.
     */
    suspend fun playBestMatch(query: String, verifiable: Boolean, isPlaying: () -> Boolean): String {
        val skip = Regex(
            "^(top result|songs?|playlists?|albums?|artists?|all|podcasts?( & shows)?|profiles?|genres?( & moods)?|search|your library|home|premium|play|shuffle play|cancel|clear|\\d+:\\d+.*)$",
            RegexOption.IGNORE_CASE,
        )
        val play = Regex("^(play|shuffle play)$", RegexOption.IGNORE_CASE)
        val h = resources.displayMetrics.heightPixels
        val r = android.graphics.Rect()
        fun inArea(n: AccessibilityNodeInfo): Boolean {
            n.getBoundsInScreen(r)
            val id = n.viewIdResourceName.orEmpty().lowercase()
            return r.top > h * 0.14f && r.top < h * 0.78f && !id.contains("mini") && !id.contains("now_playing")
        }
        fun clickableChain(n: AccessibilityNodeInfo): Boolean {
            var c: AccessibilityNodeInfo? = n
            var up = 0
            while (c != null && up < 5) {
                if (c.isClickable) return true
                c = c.parent
                up++
            }
            return false
        }
        fun rows(): List<Pair<String, AccessibilityNodeInfo>> {
            val out = ArrayList<Pair<String, AccessibilityNodeInfo>>()
            for (root in roots()) {
                collect(root) { n ->
                    val label = n.text?.toString().orEmpty().trim()
                    if (label.isNotEmpty() && !n.isEditable && !skip.matches(label) && inArea(n) && clickableChain(n)) out.add(label to n)
                }
            }
            return out
        }
        fun playButton(): AccessibilityNodeInfo? {
            for (root in roots()) {
                var hit: AccessibilityNodeInfo? = null
                collect(root) { n ->
                    val label = (n.contentDescription?.toString() ?: n.text?.toString()).orEmpty().trim()
                    if (hit == null && label.isNotEmpty() && play.matches(label) && inArea(n)) hit = n
                }
                if (hit != null) return hit
            }
            return null
        }

        // Wait (briefly) for the results to appear instead of a fixed pause.
        var waited = 0
        var list = rows()
        while (list.isEmpty() && waited < 5000) {
            delay(300)
            waited += 300
            list = rows()
        }
        var pickedRow = false
        repeat(if (verifiable) 5 else 2) { attempt ->
            if (isPlaying()) return ""
            if (!pickedRow) {
                val cur = if (attempt == 0) list else rows()
                val idx = com.hexbot.app.brain.Fuzzy.best(query, cur.map { it.first })
                val target = if (idx >= 0) cur[idx].second else cur.firstOrNull()?.second
                if (target != null) {
                    click(target)
                    pickedRow = true
                }
            } else {
                playButton()?.let { click(it) }
            }
            delay(1500)
        }
        if (isPlaying()) return ""
        return if (verifiable) describeScreen() else ""
    }

    /**
     * Last resort for volume: with Settings > Sound open, move the "Media" slider like a finger would.
     * Returns "" on success, otherwise a short description of the sliders it saw.
     */
    suspend fun setMediaSlider(percent: Int): String {
        repeat(6) {
            val sliders = ArrayList<AccessibilityNodeInfo>()
            for (root in roots()) collect(root) { n -> if (n.rangeInfo != null) sliders.add(n) }
            fun labelOf(n: AccessibilityNodeInfo): String {
                val sb = StringBuilder()
                sb.append(n.contentDescription ?: "").append(' ').append(n.text ?: "")
                var p: AccessibilityNodeInfo? = n.parent
                var up = 0
                while (p != null && up < 2) {
                    collect(p) { c -> sb.append(' ').append(c.text ?: "").append(' ').append(c.contentDescription ?: "") }
                    p = p.parent
                    up++
                }
                return sb.toString().lowercase()
            }
            val media = sliders.firstOrNull { val l = labelOf(it); l.contains("media") && !l.contains("call") }
            if (media != null) {
                val ri = media.rangeInfo
                val value = ri.min + (ri.max - ri.min) * percent / 100f
                val args = android.os.Bundle().apply {
                    putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, value)
                }
                return if (media.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.id, args)) "" else "slider refused"
            }
            delay(700)
        }
        val seen = ArrayList<String>()
        for (root in roots()) collect(root) { n -> if (n.rangeInfo != null && seen.size < 6) seen.add("slider:" + (n.contentDescription ?: n.text ?: n.className)) }
        return "no media slider | " + seen.joinToString(" | ") + " || " + describeScreen()
    }

    suspend fun goBack(times: Int) = back(times)

    private fun armTap(pkg: String, ids: List<String>, labels: List<String>, then: Set<String>) {
        armedIds = ids
        armedLabels = labels
        armedThen = then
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
                delay(900) // let the screen finish loading
                val btn = findTarget(rootInActiveWindow)
                if (btn != null && click(btn)) {
                    armedPackage = null
                    if (armedThen.isNotEmpty()) {
                        delay(1000)
                        findByText(rootInActiveWindow, armedThen)?.let { click(it) }
                    }
                }
            } finally {
                sending = false
            }
        }
    }

    private fun findTarget(root: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        root ?: return null
        for (id in armedIds) {
            root.findAccessibilityNodeInfosByViewId(id)?.firstOrNull { it.isEnabled }?.let { return it }
        }
        for (label in armedLabels) {
            root.findAccessibilityNodeInfosByText(label)?.firstOrNull { n ->
                n.isEnabled && (n.isClickable || n.parent?.isClickable == true) &&
                    (n.contentDescription?.toString().equals(label, true) || n.text?.toString().equals(label, true))
            }?.let { return it }
        }
        return null
    }

    // ------------------------------------------------------------------ settings switches

    private class Found(val node: AccessibilityNodeInfo, val on: Boolean?)

    private fun roots(): List<AccessibilityNodeInfo> {
        val list = ArrayList<AccessibilityNodeInfo>()
        rootInActiveWindow?.let { list.add(it) }
        try {
            windows?.forEach { w -> w.root?.let { list.add(it) } }
        } catch (e: Exception) {
            // windows not available: the active window is enough
        }
        return list
    }

    private fun isSwitchLike(n: AccessibilityNodeInfo): Boolean {
        val cls = n.className?.toString().orEmpty()
        return n.isCheckable || cls.contains("Switch") || cls.contains("Toggle") || cls.contains("CheckBox")
    }

    /** true / false if the node says whether it is on, null if it doesn't say. */
    private fun stateOf(n: AccessibilityNodeInfo): Boolean? {
        if (n.isCheckable) return n.isChecked
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            when (n.stateDescription?.toString()?.trim()?.lowercase()) {
                "on", "enabled", "checked" -> return true
                "off", "disabled", "not checked", "unchecked" -> return false
            }
        }
        return null
    }

    private fun findSwitch(hints: List<String>, avoid: List<String>, firstSwitch: Boolean): Found? {
        for (root in roots()) {
            val switches = ArrayList<AccessibilityNodeInfo>()
            collect(root) { n -> if (isSwitchLike(n)) switches.add(n) }

            // 1) the switch whose own row says e.g. "Mobile data" (and not "Roaming")
            for (sw in switches) {
                val label = labelOf(sw).lowercase()
                if (hints.any { label.contains(it) } && avoid.none { label.contains(it) }) return Found(sw, stateOf(sw))
            }
            // 2) pages with one main switch at the top (Wi-Fi, Bluetooth, Airplane mode)
            if (firstSwitch) {
                switches.firstOrNull { sw -> avoid.none { labelOf(sw).lowercase().contains(it) } }
                    ?.let { return Found(it, stateOf(it)) }
            }
            // 3) no switch widget visible: find the row by its text and use its switch, or the row itself
            var row: AccessibilityNodeInfo? = null
            collect(root) { n ->
                if (row == null) {
                    val t = (n.text?.toString().orEmpty() + " " + n.contentDescription?.toString().orEmpty()).lowercase()
                    if (hints.any { t.contains(it) } && avoid.none { t.contains(it) }) row = n
                }
            }
            val r = row
            if (r != null) {
                var cur: AccessibilityNodeInfo? = r
                var depth = 0
                while (cur != null && depth < 3) {
                    val inner = ArrayList<AccessibilityNodeInfo>()
                    collect(cur) { n -> if (isSwitchLike(n)) inner.add(n) }
                    if (inner.size == 1) return Found(inner[0], stateOf(inner[0]))
                    if (inner.size > 1) break
                    cur = cur.parent
                    depth++
                }
                return Found(r, stateOf(r))
            }
        }
        return null
    }

    private fun countSwitches(node: AccessibilityNodeInfo): Int {
        var n = 0
        collect(node) { if (isSwitchLike(it)) n++ }
        return n
    }

    /** The words next to a switch (its row), without drifting up into a container that holds other rows. */
    private fun labelOf(sw: AccessibilityNodeInfo): String {
        var cur: AccessibilityNodeInfo? = sw
        var depth = 0
        while (cur != null && depth < 4) {
            if (cur !== sw && countSwitches(cur) > 1) return ""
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

    /** What the screen looked like, for the in-app chat log when a switch can't be found. */
    fun describeScreen(): String {
        val parts = ArrayList<String>()
        for (root in roots()) {
            collect(root) { n ->
                if (parts.size < 14 && (isSwitchLike(n) || n.text != null)) {
                    val cls = n.className?.toString()?.substringAfterLast('.').orEmpty()
                    parts.add("$cls:${n.text ?: n.contentDescription ?: ""}${if (n.isCheckable) "[checkable]" else ""}")
                }
            }
        }
        return parts.joinToString(" | ")
    }

    /** Waits until the switch's state stops changing (Settings first shows a default, then the real value). */
    private suspend fun settled(hints: List<String>, avoid: List<String>, first: Boolean): Found? {
        var last: Found? = null
        val end = SystemClock.uptimeMillis() + 6_000L
        var stable = 0
        while (SystemClock.uptimeMillis() < end) {
            val f = findSwitch(hints, avoid, first)
            if (f != null) {
                if (last != null && last.on == f.on) stable++ else stable = 0
                last = f
                if (stable >= 2) return f
            }
            delay(350)
        }
        return last
    }

    /**
     * Call right after opening a Settings page. Finds the switch, taps it if the REAL state ([probe], read from Android)
     * isn't what you asked for, checks again, taps once more if nothing changed, confirms any dialog, then presses Back.
     */
    suspend fun setSwitch(
        hints: List<String>, avoid: List<String>, want: Boolean, firstSwitch: Boolean, probe: () -> Boolean?,
    ): SwitchResult {
        delay(600)
        val start = settled(hints, avoid, firstSwitch) ?: return SwitchResult.NOT_FOUND

        if ((probe() ?: start.on) == want) {
            back(1)
            return SwitchResult.ALREADY
        }
        var result = SwitchResult.TAPPED
        for (attempt in 1..2) {
            val f = findSwitch(hints, avoid, firstSwitch) ?: break
            click(f.node)
            delay(900)
            // Some switches ask "Turn off mobile data?" — press the dialog's main button.
            for (r in roots()) {
                r.findAccessibilityNodeInfosByViewId("android:id/button1")?.firstOrNull()?.let {
                    click(it)
                    delay(600)
                }
            }
            // Give Android a moment to apply it, then ask Android (not the screen) what the state is.
            var now: Boolean? = null
            for (i in 0 until 6) {
                now = probe() ?: findSwitch(hints, avoid, firstSwitch)?.on
                if (now == want) break
                delay(300)
            }
            result = when (now) {
                null -> SwitchResult.TAPPED
                want -> SwitchResult.DONE
                else -> SwitchResult.STUCK
            }
            if (result != SwitchResult.STUCK) break
        }
        back(1)
        return result
    }

    /**
     * Backup plan when the Settings page can't be read: pull down the Quick Settings panel and tap the tile
     * (Airplane mode, Bluetooth, Wi-Fi, Mobile data), then check with [probe].
     */
    suspend fun quickToggle(hints: List<String>, want: Boolean, probe: () -> Boolean?): SwitchResult {
        performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
        delay(1300)

        fun findTile(): AccessibilityNodeInfo? {
            for (root in roots()) {
                var tile: AccessibilityNodeInfo? = null
                collect(root) { n ->
                    if (tile == null) {
                        val d = (n.contentDescription?.toString().orEmpty() + " " + n.text?.toString().orEmpty()).lowercase()
                        if (hints.any { d.contains(it) } && (n.isClickable || n.parent?.isClickable == true)) tile = n
                    }
                }
                tile?.let { return it }
            }
            return null
        }
        fun tileState(n: AccessibilityNodeInfo): Boolean? {
            if (n.isCheckable) return n.isChecked
            val d = (n.contentDescription?.toString().orEmpty() + " " + (if (android.os.Build.VERSION.SDK_INT >= 30) n.stateDescription?.toString().orEmpty() else "")).lowercase()
            return when {
                Regex("\\boff\\b").containsMatchIn(d) -> false
                Regex("\\bon\\b").containsMatchIn(d) -> true
                else -> null
            }
        }

        val tile = findTile()
        if (tile == null) {
            performGlobalAction(GLOBAL_ACTION_BACK)
            return SwitchResult.NOT_FOUND
        }
        if ((probe() ?: tileState(tile)) == want) {
            performGlobalAction(GLOBAL_ACTION_BACK)
            return SwitchResult.ALREADY
        }
        click(tile)
        delay(900)
        var now: Boolean? = null
        for (i in 0 until 6) {
            now = probe() ?: findTile()?.let { tileState(it) }
            if (now == want) break
            delay(300)
        }
        delay(300)
        performGlobalAction(GLOBAL_ACTION_BACK)
        return when (now) {
            null -> SwitchResult.TAPPED
            want -> SwitchResult.DONE
            else -> SwitchResult.STUCK
        }
    }

    // ------------------------------------------------------------------ incoming calls

    /** Presses "Answer" (or "Decline") wherever it is on screen: the call pop-up, the notification, the call screen. */
    fun tapCallButton(answer: Boolean): Boolean {
        val re = if (answer) Regex("^(answer|accept|pick up)\\b", RegexOption.IGNORE_CASE)
        else Regex("^(decline|reject|dismiss)\\b", RegexOption.IGNORE_CASE)
        for (root in roots()) {
            var hit: AccessibilityNodeInfo? = null
            collect(root) { n ->
                if (hit == null) {
                    val label = (n.text?.toString() ?: n.contentDescription?.toString()).orEmpty().trim()
                    if (label.isNotEmpty() && re.containsMatchIn(label) && (n.isClickable || n.parent?.isClickable == true)) hit = n
                }
            }
            val h = hit
            if (h != null && click(h)) return true
        }
        return false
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
