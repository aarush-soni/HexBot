package com.hexbot.app.schedule

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** kind is "alarm", "reminder" or "study". */
data class Reminder(val id: Int, val text: String, val at: Long, val kind: String)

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
            Reminder(o.getInt("id"), o.getString("text"), o.getLong("at"), o.getString("kind"))
        }
    }

    @Synchronized
    private fun save(list: List<Reminder>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("id", it.id).put("text", it.text).put("at", it.at).put("kind", it.kind))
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
