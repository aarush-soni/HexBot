package com.hexbot.app.brain

import org.json.JSONArray
import org.json.JSONObject

/**
 * Optional AI helper (Google Gemini, with YOUR OWN free key from aistudio.google.com/apikey).
 *
 * HexBot always tries its own built-in understanding first. Only when it doesn't understand do the words
 * go to the AI, which rewrites them into plain commands HexBot knows (or just answers a question). The AI
 * never controls the phone directly: its output goes back through HexBot's normal parser, so confirmations
 * (like "send this message?") still apply. The key is never in the app or the repo; it is saved only on this phone.
 */
object AiBrain {
    sealed interface Result {
        data class Commands(val items: List<String>) : Result
        data class Answer(val text: String) : Result
        data class Failed(val reason: String) : Result
    }

    private val PROMPT = """
You are the language front-end of HexBot, a voice assistant on an Android phone.
Turn the user's request into HexBot commands, or answer directly if it is a general question or chat.
Reply with ONLY JSON, in one of two shapes:
{"commands":["first command","second command"]}
{"answer":"a short spoken answer"}

Commands must use exactly these plain-English forms (fill in the parts in angle brackets):
- set alarm for 6:30 am
- remind me to <thing> in 10 minutes   |   remind me to <thing> at 5 pm
- set a timer for 5 minutes
- timetable <subject> 45 minutes then <subject> 30 minutes
- what time is it   |   what's the date
- open <app>   |   close <app>
- call <name>   |   call <name> on whatsapp   |   video call <name> on whatsapp
- send a whatsapp to <name> saying <message>   (also: text <name> saying <message> for SMS, email <name> saying <message>)
- set volume to 40 percent   |   volume up   |   volume down   |   mute   |   unmute   |   max volume   (also ring volume, alarm volume)
- turn on wifi   |   turn off wifi   |   turn on bluetooth   |   turn off mobile data   |   turn on airplane mode   |   turn on flashlight (each also off)
- what's the weather   |   weather in <place>   |   weather tomorrow in <place>
- where am I
- search the web for <query>   |   who is <name>   |   what is <thing>   |   summarize <website>   |   what's the news
- search youtube for <query>   |   play <query> on youtube
- play <song or artist> on spotify   |   play my <name> playlist on spotify   |   play my liked songs on spotify   |   play some music
- pause   |   resume   |   next song   |   previous song
- read my notifications
- who are you   |   what version are you

Rules: one command per action, in the order they should happen, at most 4. Keep message text exactly as the user wants it.
If the request needs something HexBot cannot do, answer in one short sentence saying so.
Answers must be at most 2 short sentences, plain text, with no markdown or lists, easy to speak aloud.
""".trimIndent()

    fun ask(key: String, model: String, utterance: String): Result {
        val safeModel = model.filter { it.isLetterOrDigit() || it == '.' || it == '-' || it == '_' }.ifEmpty { "gemini-flash-latest" }
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", PROMPT))))
            .put(
                "contents",
                JSONArray().put(
                    JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", utterance.take(1000))))
                ),
            )
            .put("generationConfig", JSONObject().put("responseMimeType", "application/json").put("temperature", 0.2))

        return try {
            val (code, text) = Net.postJson(
                "https://generativelanguage.googleapis.com/v1beta/models/$safeModel:generateContent",
                mapOf("x-goog-api-key" to key),
                body.toString(),
            )
            when {
                code == 400 || code == 401 || code == 403 -> Result.Failed("key")
                code == 404 -> Result.Failed("model")
                code == 429 -> Result.Failed("quota")
                code >= 400 -> Result.Failed("server")
                else -> parse(text)
            }
        } catch (e: Exception) {
            Result.Failed("network")
        }
    }

    private fun parse(responseText: String): Result {
        return try {
            val out = JSONObject(responseText).getJSONArray("candidates").getJSONObject(0)
                .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")
                .trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
            val j = JSONObject(out)
            if (j.has("commands")) {
                val arr = j.getJSONArray("commands")
                val items = (0 until arr.length()).map { arr.getString(it) }.filter { it.isNotBlank() }
                if (items.isEmpty()) Result.Failed("empty") else Result.Commands(items.take(4))
            } else {
                val a = j.optString("answer")
                if (a.isBlank()) Result.Failed("empty") else Result.Answer(a)
            }
        } catch (e: Exception) {
            Result.Failed("empty")
        }
    }

    fun explain(reason: String): String = when (reason) {
        "key" -> "My AI helper rejected the key. Check it in Setup."
        "model" -> "My AI helper couldn't find that model name. Check it in Setup."
        "quota" -> "My AI helper has hit its free limit for now. Try again in a minute."
        "network" -> "I couldn't reach my AI helper. Check your internet."
        else -> "My AI helper didn't give a usable answer."
    }
}
