package com.hexbot.app.brain

/** Everything HexBot can understand. The parser produces these; the Executor acts on them. */
sealed interface Command {
    data class SetAlarm(val atMillis: Long, val label: String) : Command
    data class SetReminder(val text: String, val atMillis: Long) : Command
    data class Timetable(val items: List<StudyItem>, val startDelayMs: Long = 0L) : Command
    data object CancelTimetable : Command
    data object TellTime : Command
    data object TellDate : Command
    data class OpenApp(val name: String) : Command
    data class CloseApp(val name: String) : Command
    data class Call(val who: String, val via: CallVia = CallVia.PHONE, val video: Boolean = false) : Command
    /** play == true opens the best match straight away; otherwise shows the search results. */
    data class YouTube(val query: String, val play: Boolean) : Command
    data class Volume(
        val action: VolumeAction,
        val percent: Int? = null,
        val stream: AudioStream = AudioStream.MEDIA,
    ) : Command
    data class Toggle(val what: Toggleable, val on: Boolean) : Command
    /** Wikipedia-first lookup ("who is...", "what is..."), falls back to the web. */
    data class Search(val query: String) : Command
    /** Real web search + page scrape + short summary. */
    data class WebSearch(val query: String) : Command
    data class Summarize(val url: String) : Command
    data class OpenUrl(val url: String) : Command
    data class Weather(val place: String?, val tomorrow: Boolean = false) : Command
    data object WhereAmI : Command
    data class About(val topic: AboutTopic) : Command
    /** query == null means "just play something": resume the last music, else Liked Songs. */
    data class Spotify(val query: String?, val kind: SpotifyKind = SpotifyKind.ANY) : Command
    data class Media(val action: MediaAction) : Command
    /** Fast hands-free control of whatever app is on screen. [n] = result number, [text] = what to search for. */
    data class Screen(val action: ScreenAction, val n: Int? = null, val text: String? = null) : Command
    /** A finished answer from maths or unit conversion, e.g. "12 times 8 is 96". */
    data class Calc(val answer: String) : Command
    data class Note(val action: NoteAction, val text: String? = null) : Command
    data object Battery : Command
    data class Fun(val kind: FunKind, val a: Int? = null, val b: Int? = null) : Command
    /** Opens the dialer (or the named calling app) with [number] typed in. */
    data class Dial(val number: String, val app: String? = null) : Command
    /** text == null means "I know who to message, but not what to say yet". */
    data class SendMessage(val app: MessageApp, val to: String, val text: String?) : Command
    data class Confirm(val yes: Boolean) : Command
    data object ReadNotifications : Command
    data class Learn(val alias: String, val target: String) : Command
    data object Help : Command
    data class NeedInfo(val question: String) : Command
    data class Unknown(val text: String) : Command
}

/** One block of a study timetable. minutes == null means "no end time given". */
data class StudyItem(val subject: String, val minutes: Int?)

enum class VolumeAction { UP, DOWN, MUTE, UNMUTE, MAX, SET }

enum class AudioStream { MEDIA, RING, ALARM, NOTIFICATION }

enum class Toggleable { WIFI, BLUETOOTH, DATA, AIRPLANE, INTERNET, FLASHLIGHT }

enum class SpotifyKind { ANY, PLAYLIST, LIKED, SEARCH }

enum class MediaAction { PLAY, PAUSE, NEXT, PREVIOUS }

enum class AboutTopic { WHO, CREATOR, VERSION }

enum class CallVia { PHONE, WHATSAPP }

enum class MessageApp { ANY, WHATSAPP, SMS, EMAIL }

enum class NoteAction { ADD, READ, CLEAR }

enum class FunKind { COIN, DICE, JOKE, RANDOM }

enum class ScreenAction { SCREENSHOT, LOCK, NOTIFICATIONS, QUICK_SETTINGS, SCROLL_DOWN, SCROLL_UP, ZOOM_IN, ZOOM_OUT, SEARCH_IN_APP, PLAY_RESULT, BACK, HOME, RECENTS }
