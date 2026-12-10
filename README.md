<p align="center">
  <img src="docs/logo.png" alt="HexBot" width="220">
</p>

<h1 align="center">HexBot</h1>
<p align="center">An open-source, offline-first voice assistant for Android.<br>Say <b>“Hey Hex”</b> and tell it what to do.</p>

---

## What works in v0.1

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
| `Hex, read my notifications` | Reads the latest ones aloud |
| `Hex, search for black holes` | Short summary from Wikipedia |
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
* **The status shows an error** → send that text to Claude.

### Not possible or not done yet (and why)

| Feature | Status |
|---|---|
| Turn Wi-Fi / Bluetooth / mobile data on or off | **Android blocks this for normal apps (Android 10+).** HexBot opens the right settings panel instead |
| Force-close other apps | **Android blocks this.** HexBot opens the app's info page, where you tap *Force stop* |
| Send WhatsApp / Gmail messages | Next step. It will open the chat with your message pre-filled |
| Smarter “understanding” (LLM) | Next step. See *Keys & privacy* below |
| Restart listening after phone reboot | Android 14+ doesn't allow a microphone service to start from the background, so open HexBot once after a reboot |

## Keys & privacy

* **There are no API keys, passwords or tokens in this repo.** Speech recognition runs on the phone
  ([Vosk](https://alphacephei.com/vosk/), Apache-2.0). Search uses Wikipedia's free public API.
* Listening for “Hey Hex” happens fully on the device. The audio is processed and thrown away.
* After the wake word, the command you speak is understood by your **phone's own speech service** (usually Google's)
  because it is much more accurate than an offline model. This needs no API key. If you prefer everything to stay on the
  phone, choose **Offline** under Setup → Understanding commands.
* Reminders and nicknames are stored only on your phone.
* If a feature later needs a secret key (for example an AI model API), it goes on a small server that
  holds the key. It is **never** put inside the app, because anything inside an APK can be extracted.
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

If the build fails, open the failed run, copy the red error lines and send them to Claude to fix.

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
  brain/      CommandParser, TimeParser, TimetableParser, Normalizer (pure Kotlin) + Executor (does the work)
  voice/      WakeWordService (always-listening), Speaker (voice), ModelManager, NotificationReader
  schedule/   Alarms, reminders, timetable storage and notifications
  ui/         MainActivity (Jetpack Compose)
```

## Roadmap

- [ ] WhatsApp and Gmail messages (pre-filled, one tap to send)
- [ ] Full-screen alarm screen and snooze
- [ ] Cancel or list alarms by voice
- [ ] Follow-up questions (“Remind you when?” → “5 pm”)
- [ ] Smarter understanding and summaries through a tiny key-holding backend
- [ ] Better wake word (dedicated detector instead of full speech recognition)
- [ ] Play Store release (signed AAB)

## License

MIT, see [LICENSE](LICENSE).
