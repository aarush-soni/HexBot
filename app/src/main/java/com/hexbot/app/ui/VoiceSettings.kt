package com.hexbot.app.ui

import android.speech.tts.Voice
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import com.hexbot.app.schedule.Store
import com.hexbot.app.voice.Speaker
import kotlinx.coroutines.delay

/** Asked once, on first start (or for anyone updating who hasn't answered yet). */
@Composable
fun AskHonorificDialog(onPick: (String) -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        containerColor = HexSurface,
        title = { Text("How should I address you?", color = HexText) },
        text = {
            Text(
                "When you say “Hey Hex” I'll answer “Yes, sir” or “Yes, ma'am”. You can change this later in Setup.",
                color = HexMuted,
            )
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { onPick("sir") }) { Text("Sir", color = HexRed) }
                TextButton(onClick = { onPick("maam") }) { Text("Ma'am", color = HexRed) }
                TextButton(onClick = { onPick("none") }) { Text("Skip", color = HexMuted) }
            }
        },
    )
}

private fun voiceLabel(v: Voice, index: Int): String {
    val place = v.locale.displayCountry.ifBlank { v.locale.displayLanguage }
    return "$place voice $index" + if (v.isNetworkConnectionRequired) " · needs internet" else ""
}

/** Setup panels: how HexBot addresses you, which voice it speaks with, and the incoming-call helper. */
@Composable
fun VoiceSettingsPanels() {
    val ctx = LocalContext.current
    val store = remember { Store(ctx) }
    var honorific by remember { mutableStateOf(store.honorific ?: "none") }
    var voice by remember { mutableStateOf(store.voiceName) }
    var pitch by remember { mutableStateOf(store.voicePitch) }
    var callAssist by remember { mutableStateOf(store.callAssist) }

    val voices by produceState(emptyList<Voice>()) {
        Speaker.init(ctx)
        var tries = 0
        while (value.isEmpty() && tries < 20) {
            value = Speaker.voices()
            tries++
            if (value.isEmpty()) delay(500)
        }
    }

    Panel {
        Text("Address me as", color = HexText, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text("What HexBot says when you call it: “Yes, sir” or “Yes, ma'am”.", color = HexMuted, fontSize = 13.sp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceCard("Sir", "", honorific == "sir", true, Modifier.weight(1f)) { honorific = "sir"; store.honorific = "sir" }
            ChoiceCard("Ma'am", "", honorific == "maam", true, Modifier.weight(1f)) { honorific = "maam"; store.honorific = "maam" }
            ChoiceCard("Neither", "", honorific == "none", true, Modifier.weight(1f)) { honorific = "none"; store.honorific = "none" }
        }
    }

    Panel {
        Text("Voice", color = HexText, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text("Tap one to hear it. Voices come from your phone's text-to-speech engine.", color = HexMuted, fontSize = 13.sp)
        VoiceRow("Phone default", voice == null) {
            voice = null
            store.voiceName = null
            Speaker.applyVoice(null)
            Speaker.preview("Hi, I'm HexBot. This is how I sound.")
        }
        voices.take(12).forEachIndexed { i, v ->
            VoiceRow(voiceLabel(v, i + 1), voice == v.name) {
                voice = v.name
                store.voiceName = v.name
                Speaker.applyVoice(v.name)
                Speaker.preview("Hi, I'm HexBot. This is how I sound.")
            }
        }
        if (voices.isEmpty()) {
            Text("No extra voices found yet. Install more in Android's text-to-speech settings.", color = HexMuted, fontSize = 12.sp)
        }
        Text("Pitch", color = HexText, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Deeper" to 0.8f, "Normal" to 1.0f, "Higher" to 1.25f).forEach { (label, p) ->
                ChoiceCard(label, "", pitch == p, true, Modifier.weight(1f)) {
                    pitch = p
                    store.voicePitch = p
                    Speaker.setPitch(p)
                    Speaker.preview("Hi, I'm HexBot.")
                }
            }
        }
    }

    Panel {
        Text("Incoming calls", color = HexText, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(
            "When a call comes in (phone, WhatsApp, Instagram…) HexBot asks if you want to pick up. Say yes to answer or no to reject. " +
                "It needs Notification access and “Answer phone calls” below, and HexBot must be listening.",
            color = HexMuted,
            fontSize = 13.sp,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceCard("On", "", callAssist, true, Modifier.weight(1f)) { callAssist = true; store.callAssist = true }
            ChoiceCard("Off", "", !callAssist, true, Modifier.weight(1f)) { callAssist = false; store.callAssist = false }
        }
    }
}

@Composable
private fun VoiceRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onClick() }.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (selected) "●" else "○",
            color = if (selected) HexRed else HexMuted,
            fontSize = 16.sp,
            modifier = Modifier.padding(end = 10.dp),
        )
        Text(label, color = if (selected) HexText else HexMuted, fontSize = 14.sp)
    }
}
