<p align="center">
  <img src="docs/logo.png" alt="HexBot" width="220">
</p>

<h1 align="center">HexBot</h1>
<p align="center">An open-source, offline-first voice assistant for Android.<br>Say <b>“Hey Hex”</b> and tell it what to do.</p>

---

## What works in v0.5

| Say… | What happens |
|---|---|
| `Hey Hex, set an alarm for 7 30 am` | Alarm in your phone's **Clock app** (see note below) |
| `Hex, remind me to drink water in ten minutes` | Reminder notification |
| `Hex, set a timer for 25 minutes` | Timer |
| `Hex, I'm starting to study maths now, then chemistry after 45 minutes` | **Study timetable.** HexBot reminds you when to switch |
| `Hex, timetable maths 45 minutes then break 10 minutes then physics 1 hour` | Same, with explicit durations |
| `Hex, cancel my timetable` | Clears the timetable |
| `Hex, what time is it` / `what's the date` | Tells you |
| `Hex, open WhatsApp` | Opens the app |
| `Hex, call Mom` | Looks in contacts, then calls |
| `Hex, volume up / down / mute / set volume to 50` | Volume control |
| `Hex, turn on the flashlight` | Flashlight |
| `Hex, read my notifications` | Short sentences, like “You got a message from Riya on Instagram saying hi” |
| `Hex, who is Abdul Kalam` | Short summary from Wikipedia |
| `Hex, search the web for best laptops` / `what's the news` | Searches DuckDuckGo, reads the top page, tells you the gist |
| `Hex, summarize bbc.com` | Reads that page and summarizes it |
| `Hex, what's the weather` / `weather in Paris tomorrow` | Weather for a named place, or **where you are** if you name none |
| `Hex, where am I` | Tells you your street, area and city |
| `Hex, send a WhatsApp to Mom saying I'll be late` | Asks “Send …? yes/no”, then sends (WhatsApp, SMS or email) |
| `Hex, turn off Wi-Fi` / `Bluetooth` / `mobile data` / `airplane mode` | Flips it through **Phone control** (it asks Android for the real state first) |
| `Hex, call Mom on WhatsApp` / `video call Mom on WhatsApp` | WhatsApp voice or video call |
| `Hex, play Arijit Singh songs on YouTube` / `search YouTube for lofi beats` | Plays the top video, or shows the results |
| `Hex, play Kesariya on Spotify` / `play my gym playlist on Spotify` | Searches Spotify with no filter, picks the closest-spelled result (even if it mis-heard) and plays it. Needs Phone control to press the result |
| `Hex, search for Kesariya on Spotify` | Only searches; doesn't play |
| `Hex, play my liked songs` / `play some music` | Liked Songs, or whatever Spotify was playing last |
| `Hex, pause` / `resume` / `next song` / `previous song` | Controls any music app |
| *(anything HexBot doesn't understand)* | With an AI key (see below), HexBot's AI side works out what you meant, or just chats with a personality. What it works out is **learned**, so the same kind of sentence next time needs no AI |
| `Hex, who made you` / `what version are you` | HexBot tells you it was made by Aarush, and its version |
| `Hex, scroll down` / `scroll up` / `zoom in` / `zoom out` / `go back` | Fast silent controls for any app; it keeps listening so you can chain them without saying “Hey Hex” again |
| `Hex, search lofi beats in this app` / `search this` | Types into the app's own search box |
| `Hex, play result 3` / `open the second one` | Taps the Nth item in the list on screen |
| `Hex, open dialer and dial 112` | Opens the dialer (or the named calling app) with the number typed in |
| **Volume Up twice** | Emergency stop: HexBot shuts down completely |
| `Hex, what is 15 percent of 2400` / `convert 10 km to miles` | Maths and unit conversion, offline |
| `Hex, note down buy milk` / `read my notes` / `clear my notes` | Quick notes on your phone |
| `Hex, what's my battery` / `flip a coin` / `roll a dice` / `tell me a joke` | Small everyday helpers |
| `Hex, take a screenshot` / `lock the phone` / `open quick settings` | Needs Phone control |
| *(a call comes in)* | HexBot says “Incoming call from Mom. Should I pick it up?” — say **yes** to answer, **no** to reject |
| `Hex, close Instagram` | Force-stops the app through **Phone control** |
| `Hex, remember that mom means Priya Sharma` | Learns nicknames for apps and contacts |

Say **“Hey Hex”**, wait for the short buzz, then say your command. (Saying it all in one breath also works, but
the two-step way is more accurate.) In Offline mode it answers “Yes?” and listens for 7 seconds instead.
You can also type commands into the app to test without talking.

**About alarms:** Android only lets HexBot put an alarm into the Clock app while HexBot is on screen, or if
you allowed *Display over other apps* for HexBot (Setup tab). Otherwise HexBot sets its own alarm instead.
Those show up in the **Plan** tab. Reminders, timers and the study timetable always live in the Plan tab.

**About volume:** “volume” means *media* volume. Say “ring volume”, “alarm volume” or “notification volume” for the others.
HexBot reads the level back from Android and tells you what it really is.

## If HexBot doesn't react to “Hey Hex”

Open the **Home** tab and look at the orb while you speak:

* **The bars move when you talk** → the microphone works. Look at the quoted line under the orb: that is exactly what
  the recognizer heard. If it prints something like “hey hacks”, that is fine (HexBot accepts sound-alikes).
  If it prints something unrelated, try speaking a little slower and closer, or pick a different voice model in
  `ModelManager.kt` (`MODEL_URL`).
* **The bars stay flat** → Android is not giving HexBot the microphone. Check that **Microphone** is on in Setup, that no
  other app (a call, a recorder, another assistant) is using it, and that the status says *Listening*.
* **The status shows an error** → open an issue on GitHub with that text.

### Phone control (Wi-Fi, Bluetooth, data, airplane mode, closing apps, tapping Send)

Assistants like Gemini can switch these because they are built into the phone's system. Android doesn't give that power
to apps you install. HexBot works around it with an **Accessibility service**: it opens the right Settings page and
presses the switch, like a finger would. It is switched on once, by you:

1. Settings → Apps → HexBot → ⋮ (top right) → **Allow restricted settings** (Android 13+ requires this for apps installed outside the Play Store).
2. Settings → Accessibility → HexBot → turn on.

The service **ignores every screen event unless a command you just gave needs it**, and never reads, stores or sends your screen.
Limits: it matches English button labels, and phone makers (Samsung, Xiaomi…) lay Settings out differently, so it is best-effort.
If it can't find a switch it tells you and leaves the Settings page open. Google Play restricts Accessibility apps, so this
feature is for GitHub distribution; a Play version would need it changed or removed.

### New in v0.5

* **Spoken reminders:** reminders, timers and timetable items pop up *and* are spoken (“Time for Maths!”). Alarms still ring.
* **Daily timetable table:** Plan tab → *Daily timetable*. Add a row per activity with a start time (end time optional) and press Save.
  HexBot says it out loud every day.
* **Voices:** Setup → *Voice* lists the English voices installed on your phone (tap to hear it) and a pitch choice. Install more
  voices in Android's text-to-speech settings.
* **“Yes, sir / Yes, ma'am”:** HexBot asks once how to address you. After “Hey Hex” it answers with that if your last interaction
  was 2+ minutes ago; otherwise it just buzzes, as before.
* **Incoming calls:** works from the call's notification (phone, WhatsApp, Instagram…), so it needs **Notification access**, and HexBot
  must be listening. For normal calls, allow **Answer phone calls** in Setup. After you answer, HexBot lets go of the microphone and
  returns by itself when the call ends. Turn this off in Setup → *Incoming calls*.
* **WhatsApp calls:** uses WhatsApp's own contact entry (needs Contacts permission and the contact synced with WhatsApp). If that
  isn't found, it opens the chat and Phone control taps the call button.

### Ask HexBot about itself

“Who are you”, “who made you”, “what version are you” (it also checks GitHub for a newer release).

### Messages

HexBot **always asks before sending** (“Send … to Mom on WhatsApp?”) because speech recognition can mishear names.
WhatsApp and email open with the message filled in, and Phone control taps Send. SMS is sent directly if you allow SMS in Setup.
Say `send a message to Mom` and it will ask what to say.

### Not possible or not done yet

| Feature | Status |
|---|---|
| Smarter “understanding” (LLM) | Done: optional AI helper with your own free Gemini key. See *Keys & privacy* below |
| Cancel a single alarm by voice | Not yet |
| Restart listening after phone reboot | Android 14+ doesn't allow a microphone service to start from the background, so open HexBot once after a reboot |

## Keys & privacy

* **There are no API keys, passwords or tokens in this repo.** Speech recognition runs on the phone
  ([Vosk](https://alphacephei.com/vosk/), Apache-2.0). Lookups use free public services that need no key: Wikipedia, DuckDuckGo (web search), Open-Meteo (weather; free for non-commercial use) and OpenStreetMap Nominatim (place names, backup only).
* Listening for “Hey Hex” happens fully on the device. The audio is processed and thrown away.
* After the wake word, the command you speak is understood by your **phone's own speech service** (usually Google's)
  because it is much more accurate than an offline model. This needs no API key. If you prefer everything to stay on the
  phone, choose **Offline** under Setup → Understanding commands.
* Your location is used only when you ask for weather or “where am I”. It is never stored. Place names come from Android's own geocoder, with OpenStreetMap as backup.
* Web search, page summaries and weather contact those sites directly from your phone, only when you ask.
* Reminders and nicknames are stored only on your phone.
* **Optional AI helper (bring your own key):** in Setup you can paste your own free Gemini key from
  [aistudio.google.com/apikey](https://aistudio.google.com/apikey). The key is saved only on your phone and is never in this repo or the APK.
  HexBot always tries its own understanding first; only when it doesn't understand are the words you said sent to Google's Gemini service.
  Emails, long numbers and passwords are removed from your words before sending, and the AI is told nothing about your contacts, messages or location. Phrases it teaches HexBot are saved on the phone (Setup → *Forget learned phrases* clears them).
  Leave the key empty and nothing is ever sent. The AI only suggests plain commands, which HexBot still runs through its normal checks
  (for example, it still asks before sending a message).
* If a feature ever needs a key that can't be per-user, it goes on a small server that holds the key. It is **never** put inside the app, because anything inside an APK can be extracted.
* `.gitignore` already blocks `*.jks`, `*.keystore`, `.env`, `local.properties` and similar files. Don't remove those lines.

## Build it from your phone (no Android Studio needed)

GitHub builds the APK for you.

1. **Create an empty repo** named `HexBot` on github.com (don't add a README).
2. **In Termux**, one time:
   ```bash
   pkg install git unzip
   termux-setup-storage
   cd ~
   unzip ~/storage/downloads/HexBot.zip
   cd HexBot
   ```
3. **Push it:**
   ```bash
   git init -b main
   git add .
   git commit -m "HexBot v0.1"
   git remote add origin https://github.com/YOUR-USERNAME/HexBot.git
   git push -u origin main
   ```
   When asked for a password, paste a GitHub **personal access token** (GitHub → Settings →
   Developer settings → Tokens, with the `repo` + `workflow` permissions).
4. Open the repo → **Actions** tab → **Build HexBot**. After about 5 minutes, open the finished run and download
   the **HexBot-apk** artifact.
5. To get a proper **Release** with the APK attached:
   ```bash
   git tag v0.1.0 && git push origin v0.1.0
   ```
6. Install `HexBot.apk` (allow “Install unknown apps” for your browser/file manager).

If the build fails, open the failed run, copy the red error lines and open an issue on GitHub with them.

### First run on the phone

1. Open HexBot → **Download voice model** (~36 MB, once).
2. Under **Setup**, allow the permissions. Microphone is required. The rest unlock individual features.
3. Tap **Start listening**. A “HexBot is listening” notification appears (Android requires this).
4. Say: *“Hey Hex, what time is it?”*

### Keeping updates installable (optional, recommended)

Without your own signing key, every build is signed with a temporary key. Android then refuses to install
a new build over an old one, so you'd have to uninstall first. To fix that, create a key once in Termux:

```bash
pkg install openjdk-17
keytool -genkeypair -v -keystore hexbot.jks -alias hexbot -keyalg RSA -keysize 2048 -validity 10000
base64 -w0 hexbot.jks    # copy this output
```

Then in the repo go to **Settings → Secrets and variables → Actions** and add:

| Secret | Value |
|---|---|
| `HEXBOT_KEYSTORE_B64` | the base64 text from above |
| `HEXBOT_KEYSTORE_PASSWORD` | the keystore password you chose |
| `HEXBOT_KEY_ALIAS` | `hexbot` |
| `HEXBOT_KEY_PASSWORD` | the key password you chose |

Faster, straight from Termux (instead of the website):

```bash
pkg install gh
gh auth login                      # choose GitHub.com → HTTPS → paste a token
base64 -w0 ~/hexbot.jks > ~/hexbot.b64
gh secret set HEXBOT_KEYSTORE_B64 -R YOUR-USERNAME/HexBot < ~/hexbot.b64
gh secret set HEXBOT_KEYSTORE_PASSWORD -R YOUR-USERNAME/HexBot     # paste your password when asked
gh secret set HEXBOT_KEY_ALIAS -R YOUR-USERNAME/HexBot -b hexbot
gh secret set HEXBOT_KEY_PASSWORD -R YOUR-USERNAME/HexBot          # same password again
```

The first build signed with your key still needs the old HexBot uninstalled once. After that, every update installs over the top.

**Keep `hexbot.jks` somewhere safe and never commit it.** You'll need the same file for the Play Store later.

## Project layout

```
app/src/main/java/com/hexbot/app/
  brain/      CommandParser, TimeParser, TimetableParser, Normalizer, Summarizer, WeatherCodes (pure Kotlin) + Executor, Messenger, WebScraper, WeatherService (do the work)
  phone/      HexAccessibilityService + PhoneControl (switches, force stop, tap Send), LocationHelper
  voice/      WakeWordService (always-listening), Speaker (voice), ModelManager, NotificationReader
  schedule/   Alarms, reminders, timetable storage and notifications
  ui/         MainActivity (Jetpack Compose)
```

## Roadmap

- [x] WhatsApp, SMS and email messages, weather, location, web search
- [ ] Full-screen alarm screen and snooze
- [ ] Cancel or list alarms by voice
- [ ] More follow-up questions (“Remind you when?” → “5 pm”)
- [ ] Smarter understanding and summaries through a tiny key-holding backend
- [ ] Better wake word (dedicated detector instead of full speech recognition)
- [ ] Play Store release (signed AAB)

## License

MIT, see [LICENSE](LICENSE).
