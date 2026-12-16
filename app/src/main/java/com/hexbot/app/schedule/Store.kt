package com.hexbot.app.schedule

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** kind is "alarm", "reminder", "study" (voice timetable) or "table" (Plan-tab timetable). daily = repeats every day. */
data class Reminder(val id: Int, val text: String, val at: Long, val kind: String, val daily: Boolean = false)

/** One line of the Plan-tab timetable. Times are minutes after midnight. endMin is optional. */
data class TableRow(val activity: String, val startMin: Int, val endMin: Int?)

/** Tiny on-device storage (SharedPreferences). Everything stays on the phone. */
class Store(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("hexbot", Context.MODE_PRIVATE)

    @Synchronized
    fun nextId(): Int {
        val id = prefs.getInt("next_id", 1000) + 1
        prefs.edit().putInt("next_id", id).apply()
        return id
    }

    @Synchronized
    fun reminders(): List<Reminder> {
        val raw = prefs.getString("reminders", "[]") ?: "[]"
        val arr = JSONArray(raw)
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            Reminder(o.getInt("id"), o.getString("text"), o.getLong("at"), o.getString("kind"), o.optBoolean("daily", false))
        }
    }

    @Synchronized
    private fun save(list: List<Reminder>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("id", it.id).put("text", it.text).put("at", it.at).put("kind", it.kind).put("daily", it.daily))
        }
        prefs.edit().putString("reminders", arr.toString()).apply()
    }

    @Synchronized
    fun add(r: Reminder) = save(reminders() + r)

    @Synchronized
    fun remove(id: Int) = save(reminders().filterNot { it.id == id })

    /** Removes every reminder of this kind and returns what was removed. */
    @Synchronized
    fun removeKind(kind: String): List<Reminder> {
        val all = reminders()
        val gone = all.filter { it.kind == kind }
        save(all.filterNot { it.kind == kind })
        return gone
    }

    // ---- Plan-tab timetable ----

    @Synchronized
    fun tableRows(): List<TableRow> {
        val arr = JSONArray(prefs.getString("table_rows", "[]") ?: "[]")
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            TableRow(o.getString("a"), o.getInt("s"), if (o.has("e")) o.getInt("e") else null)
        }
    }

    @Synchronized
    fun saveTableRows(rows: List<TableRow>) {
        val arr = JSONArray()
        rows.forEach {
            val o = JSONObject().put("a", it.activity).put("s", it.startMin)
            if (it.endMin != null) o.put("e", it.endMin)
            arr.put(o)
        }
        prefs.edit().putString("table_rows", arr.toString()).apply()
    }

    // ---- how HexBot addresses you and sounds ----

    /** "sir", "maam", "none", or null if you haven't been asked yet. */
    var honorific: String?
        get() = prefs.getString("honorific", null)
        set(value) {
            prefs.edit().putString("honorific", value).apply()
        }

    /** Name of the chosen text-to-speech voice, or null for the phone's default. */
    var voiceName: String?
        get() = prefs.getString("voice_name", null)
        set(value) {
            prefs.edit().putString("voice_name", value).apply()
        }

    /** 1.0 = normal. */
    var voicePitch: Float
        get() = prefs.getFloat("voice_pitch", 1.0f)
        set(value) {
            prefs.edit().putFloat("voice_pitch", value).apply()
        }

    /** Ask by voice whether to answer or reject incoming calls. */
    var callAssist: Boolean
        get() = prefs.getBoolean("call_assist", true)
        set(value) {
            prefs.edit().putBoolean("call_assist", value).apply()
        }

    // ---- optional AI helper (your own key; stays on this phone) ----

    var aiKey: String?
        get() = prefs.getString("ai_key", null)?.takeIf { it.isNotBlank() }
        set(value) {
            prefs.edit().putString("ai_key", value?.trim()).apply()
        }

    var aiModel: String
        get() = prefs.getString("ai_model", null)?.takeIf { it.isNotBlank() } ?: "gemini-flash-latest"
        set(value) {
            prefs.edit().putString("ai_model", value.trim()).apply()
        }

    var aiEnabled: Boolean
        get() = prefs.getBoolean("ai_enabled", true)
        set(value) {
            prefs.edit().putBoolean("ai_enabled", value).apply()
        }

    // ---- busy mode: HexBot answers calls for you ----

    var busyMode: Boolean
        get() = prefs.getBoolean("busy_mode", false)
        set(value) {
            prefs.edit().putBoolean("busy_mode", value).apply()
        }

    /** The name HexBot uses for you when it talks to callers. */
    var busyName: String
        get() = prefs.getString("busy_name", "") ?: ""
        set(value) {
            prefs.edit().putString("busy_name", value.filter { it.isLetter() || it == ' ' }.trim().take(30)).apply()
        }

    fun busyLog(): List<String> = (prefs.getString("busy_log", "") ?: "").lines().filter { it.isNotBlank() }

    @Synchronized
    fun addBusyLog(line: String) {
        val all = (busyLog() + line.replace('\n', ' ')).takeLast(15)
        prefs.edit().putString("busy_log", all.joinToString("\n")).apply()
    }

    fun clearBusyLog() {
        prefs.edit().remove("busy_log").apply()
    }

    // ---- phrases HexBot learned from the AI helper (stay on this phone) ----

    fun learnedRules(): List<com.hexbot.app.brain.LearnedPhrases.Rule> =
        com.hexbot.app.brain.LearnedPhrases.deserialize(prefs.getString("learned", "") ?: "")

    @Synchronized
    fun addLearned(rule: com.hexbot.app.brain.LearnedPhrases.Rule) {
        val rules = learnedRules().filter { it.pattern != rule.pattern } + rule
        prefs.edit().putString("learned", com.hexbot.app.brain.LearnedPhrases.serialize(rules.takeLast(300))).apply()
    }

    fun clearLearned() {
        prefs.edit().remove("learned").apply()
    }

    /** How commands are understood after "Hey Hex": "google" (accurate) or "offline" (private). */
    var engine: String
        get() = prefs.getString("engine", "google") ?: "google"
        set(value) {
            prefs.edit().putString("engine", value).apply()
        }

    // ---- "Training": things HexBot learns about you ----

    @Synchronized
    fun aliases(): Map<String, String> {
        val o = JSONObject(prefs.getString("aliases", "{}") ?: "{}")
        return o.keys().asSequence().associateWith { o.getString(it) }
    }

    @Synchronized
    fun putAlias(alias: String, target: String) {
        val o = JSONObject(prefs.getString("aliases", "{}") ?: "{}")
        o.put(alias.lowercase().trim(), target.trim())
        prefs.edit().putString("aliases", o.toString()).apply()
    }
}
