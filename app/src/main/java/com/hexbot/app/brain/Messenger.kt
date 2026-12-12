package com.hexbot.app.brain

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.provider.Settings
import android.telephony.PhoneNumberUtils
import android.telephony.SmsManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.hexbot.app.AppState
import com.hexbot.app.phone.HexAccessibilityService
import java.util.Locale

/**
 * Sends WhatsApp / SMS / email messages. Always asks "Send … to … ?" first, because speech recognition
 * can mishear names and you don't want a wrong message going to the wrong person.
 */
class Messenger(private val ctx: Context) {
    private class Contact(val name: String, val value: String)

    private val whatsappPackages = listOf("com.whatsapp", "com.whatsapp.w4b")
    private val gmailPackage = "com.google.android.gm"

    private fun granted(p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED

    private fun installed(pkg: String) = try {
        ctx.packageManager.getPackageInfo(pkg, 0)
        true
    } catch (e: Exception) {
        false
    }

    private fun appName(a: MessageApp) = when (a) {
        MessageApp.WHATSAPP -> "WhatsApp"
        MessageApp.EMAIL -> "email"
        else -> "SMS"
    }

    // ------------------------------------------------------------------ step 1: work out who, then ask

    fun prepare(c: Command.SendMessage): Reply {
        val text = c.text ?: run {
            Conversation.set(Conversation.AwaitingBody(c.app, c.to, Conversation.expiry()))
            return Reply("What should the message to ${c.to} say?", expectReply = true)
        }
        return confirm(c.app, c.to, text)
    }

    fun confirm(app0: MessageApp, to: String, text: String): Reply {
        val app = if (app0 != MessageApp.ANY) app0
        else if (whatsappPackages.any { installed(it) }) MessageApp.WHATSAPP else MessageApp.SMS

        val hasContacts = granted(Manifest.permission.READ_CONTACTS)
        val target: Contact? = when {
            app == MessageApp.EMAIL && to.contains("@") -> Contact(to, to)
            app == MessageApp.EMAIL -> if (hasContacts) findEmail(to) else null
            else -> directNumber(to)?.let { Contact(to, it) } ?: if (hasContacts) findPhone(to) else null
        }
        if (target == null) {
            return Reply(
                if (!hasContacts && !to.contains("@") && directNumber(to) == null) {
                    "I need Contacts permission to find $to. You can allow it in HexBot's Setup tab."
                } else {
                    "I couldn't find ${to} in your contacts" + if (app == MessageApp.EMAIL) " with an email address." else "."
                }
            )
        }
        if (app == MessageApp.WHATSAPP && whatsappPackages.none { installed(it) }) {
            return Reply("WhatsApp isn't installed on this phone. Say it again with SMS or email instead.")
        }
        Conversation.set(Conversation.ConfirmSend(app, target.name, target.value, text, Conversation.expiry()))
        return Reply(
            text = "Send “$text” to ${target.name} on ${appName(app)}? Say yes or no.",
            speech = "I'll send ${target.name} a ${appName(app)} message saying: $text. Shall I send it?",
            expectReply = true,
        )
    }

    // ------------------------------------------------------------------ step 2: after "yes"

    fun send(p: Conversation.ConfirmSend): Reply = try {
        when (p.app) {
            MessageApp.WHATSAPP -> whatsapp(p)
            MessageApp.EMAIL -> email(p)
            else -> sms(p)
        }
    } catch (e: Exception) {
        Reply("I couldn't send that: ${e.message ?: e.javaClass.simpleName}.")
    }

    private fun launch(intent: Intent) {
        ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun overlayHint() =
        if (AppState.visible || Settings.canDrawOverlays(ctx)) "" else " If nothing opened, allow Display over other apps for HexBot."

    private fun whatsapp(p: Conversation.ConfirmSend): Reply {
        val pkg = whatsappPackages.firstOrNull { installed(it) } ?: return Reply("WhatsApp isn't installed.")
        val digits = p.address.filter { it.isDigit() }
        val svc = HexAccessibilityService.instance
        svc?.armSend(pkg)
        launch(
            Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$digits?text=${Uri.encode(p.text)}")).setPackage(pkg)
        )
        return if (svc != null) {
            Reply("Sending your WhatsApp message to ${p.name}." + overlayHint())
        } else {
            Reply(
                "WhatsApp is open with your message to ${p.name} ready. Tap send. " +
                    "(Switch on Phone control in Setup and I'll tap it for you.)" + overlayHint()
            )
        }
    }

    private fun sms(p: Conversation.ConfirmSend): Reply {
        if (granted(Manifest.permission.SEND_SMS)) {
            try {
                val sm = if (android.os.Build.VERSION.SDK_INT >= 31) {
                    ctx.getSystemService(SmsManager::class.java)
                } else {
                    @Suppress("DEPRECATION") SmsManager.getDefault()
                }
                val parts = sm.divideMessage(p.text)
                if (parts.size > 1) sm.sendMultipartTextMessage(p.address, null, parts, null, null)
                else sm.sendTextMessage(p.address, null, p.text, null, null)
                return Reply("SMS sent to ${p.name}.")
            } catch (e: Exception) {
                // fall through to the messages app
            }
        }
        launch(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(p.address)}")).putExtra("sms_body", p.text))
        return Reply(
            "I opened your messages app with the text to ${p.name} ready. Tap send. " +
                "(Allow SMS in Setup and I'll send it directly next time.)" + overlayHint()
        )
    }

    private fun email(p: Conversation.ConfirmSend): Reply {
        val subject = p.text.split(" ").take(6).joinToString(" ")
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
            .putExtra(Intent.EXTRA_EMAIL, arrayOf(p.address))
            .putExtra(Intent.EXTRA_SUBJECT, subject)
            .putExtra(Intent.EXTRA_TEXT, p.text)
        val gmail = installed(gmailPackage)
        if (gmail) intent.setPackage(gmailPackage)
        val svc = HexAccessibilityService.instance
        if (gmail) svc?.armSend(gmailPackage)
        launch(intent)
        return if (gmail && svc != null) {
            Reply("Sending your email to ${p.name}." + overlayHint())
        } else {
            Reply("I opened your email app with the message to ${p.name} ready. Tap send." + overlayHint())
        }
    }

    // ------------------------------------------------------------------ WhatsApp calls

    /** "Call Mom on WhatsApp": uses WhatsApp's own contact entry when it exists, else opens the chat and taps Call. */
    fun whatsappCall(who: String, video: Boolean): Reply {
        val pkg = whatsappPackages.firstOrNull { installed(it) } ?: return Reply("WhatsApp isn't installed on this phone.")
        if (!granted(Manifest.permission.READ_CONTACTS)) {
            return Reply("I need Contacts permission to find $who. You can allow it in HexBot's Setup tab.")
        }
        val mime = if (video) "vnd.android.cursor.item/vnd.com.whatsapp.video.call"
        else "vnd.android.cursor.item/vnd.com.whatsapp.voip.call"

        val uri = ContactsContract.Data.CONTENT_URI
        val idCol = ContactsContract.Data._ID
        val nameCol = ContactsContract.Data.DISPLAY_NAME
        val mimeCol = ContactsContract.Data.MIMETYPE
        val rows = ArrayList<Contact>()
        ctx.contentResolver.query(uri, arrayOf(idCol, nameCol), "$mimeCol=? AND $nameCol LIKE ?", arrayOf(mime, "%$who%"), null)?.use { c ->
            while (c.moveToNext() && rows.size < 50) rows.add(Contact(c.getString(1).orEmpty(), c.getLong(0).toString()))
        }
        val row = best(rows, who)
        val kind = if (video) "video call" else "call"
        if (row != null) {
            try {
                launch(
                    Intent(Intent.ACTION_VIEW)
                        .setDataAndType(Uri.parse("content://com.android.contacts/data/${row.value}"), mime)
                        .setPackage(pkg)
                )
                return Reply("Starting a WhatsApp $kind to ${row.name}." + overlayHint())
            } catch (e: Exception) {
                // fall through to the chat screen
            }
        }

        val phone = findPhone(who) ?: return Reply("I couldn't find $who in your contacts.")
        val svc = HexAccessibilityService.instance
        svc?.armCall(pkg, video)
        launch(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/${phone.value.filter { it.isDigit() }}")).setPackage(pkg))
        return if (svc != null) {
            Reply("Opening WhatsApp to $kind ${phone.name}." + overlayHint())
        } else {
            Reply("I opened ${phone.name}'s WhatsApp chat. Tap the call button. (Phone control in Setup can do it for you.)" + overlayHint())
        }
    }

    // ------------------------------------------------------------------ contacts & numbers

    private fun directNumber(to: String): String? {
        val t = to.replace(" ", "")
        if (!t.matches(Regex("\\+?\\d{7,15}"))) return null
        return e164(t)
    }

    /** Adds the country code (from the SIM) to a local number so WhatsApp can find it. */
    private fun e164(number: String): String {
        val digits = number.filter { it.isDigit() || it == '+' }
        if (digits.startsWith("+")) return digits
        val tm = ctx.getSystemService(TelephonyManager::class.java)
        val iso = (tm?.simCountryIso?.takeIf { it.isNotBlank() } ?: tm?.networkCountryIso?.takeIf { it.isNotBlank() }
            ?: Locale.getDefault().country).uppercase(Locale.ROOT)
        return PhoneNumberUtils.formatNumberToE164(digits, iso) ?: digits
    }

    private fun best(rows: List<Contact>, name: String): Contact? {
        val n = name.lowercase()
        return rows.firstOrNull { it.name.lowercase() == n }
            ?: rows.firstOrNull { it.name.lowercase().startsWith(n) }
            ?: rows.firstOrNull { it.name.lowercase().split(" ").any { w -> w == n } }
            ?: rows.firstOrNull()
    }

    private fun findPhone(name: String): Contact? {
        val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        val numberColumn = ContactsContract.CommonDataKinds.Phone.NUMBER
        val nameColumn = ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME
        val rows = ArrayList<Contact>()
        ctx.contentResolver.query(uri, arrayOf(nameColumn, numberColumn), "$nameColumn LIKE ?", arrayOf("%$name%"), null)?.use { c ->
            while (c.moveToNext() && rows.size < 50) rows.add(Contact(c.getString(0).orEmpty(), e164(c.getString(1).orEmpty())))
        }
        return best(rows, name)
    }

    private fun findEmail(name: String): Contact? {
        val uri = ContactsContract.CommonDataKinds.Email.CONTENT_URI
        val addressColumn = ContactsContract.CommonDataKinds.Email.ADDRESS
        val nameColumn = ContactsContract.CommonDataKinds.Email.DISPLAY_NAME
        val rows = ArrayList<Contact>()
        ctx.contentResolver.query(uri, arrayOf(nameColumn, addressColumn), "$nameColumn LIKE ?", arrayOf("%$name%"), null)?.use { c ->
            while (c.moveToNext() && rows.size < 50) rows.add(Contact(c.getString(0).orEmpty(), c.getString(1).orEmpty()))
        }
        return best(rows, name)
    }
}
