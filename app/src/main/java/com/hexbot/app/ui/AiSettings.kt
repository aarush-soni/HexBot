package com.hexbot.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hexbot.app.brain.AiBrain
import com.hexbot.app.schedule.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Optional AI helper: bring your own free Gemini key. The key is stored only on this phone. */
@Composable
fun AiSettingsPanel() {
    val ctx = LocalContext.current
    val store = remember { Store(ctx) }
    val scope = rememberCoroutineScope()
    var key by remember { mutableStateOf(store.aiKey ?: "") }
    var model by remember { mutableStateOf(store.aiModel) }
    var enabled by remember { mutableStateOf(store.aiEnabled) }
    var status by remember { mutableStateOf("") }
    var learned by remember { mutableStateOf(store.learnedRules().size) }

    Panel {
        Text("AI helper (optional)", color = HexText, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(
            "When HexBot doesn't understand you, it can ask Google's Gemini to work out what you meant, " +
                "or to answer a general question. You use your own free key: get one at aistudio.google.com/apikey and paste it here.",
            color = HexMuted,
            fontSize = 13.sp,
        )
        Text(
            "Privacy: the key stays on this phone only. HexBot hides emails, long numbers and passwords before anything is sent, and the AI is told nothing about your phone, contacts or location. Only when the AI helper is used, the words you said are sent to Google's Gemini service. " +
                "Leave the key empty to keep HexBot fully on its own.",
            color = HexMuted,
            fontSize = 12.sp,
        )
        OutlinedTextField(
            value = key,
            onValueChange = { key = it; status = "" },
            label = { Text("Gemini API key") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = model,
            onValueChange = { model = it; status = "" },
            label = { Text("Model") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceCard("On", "", enabled, true, Modifier.weight(1f)) { enabled = true; store.aiEnabled = true }
            ChoiceCard("Off", "", !enabled, true, Modifier.weight(1f)) { enabled = false; store.aiEnabled = false }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionPill("Save") {
                store.aiKey = key.trim().ifEmpty { null }
                store.aiModel = model.ifBlank { "gemini-flash-latest" }
                status = if (key.isBlank()) "Key removed. AI helper is off." else "Saved on this phone."
            }
            ActionPill("Test") {
                val k = key.trim()
                if (k.isEmpty()) {
                    status = "Paste a key first."
                } else {
                    status = "Testing…"
                    scope.launch {
                        val t0 = System.currentTimeMillis()
                        val r = withContext(Dispatchers.IO) { AiBrain.ask(k, model, "what is two plus two") }
                        val secs = (System.currentTimeMillis() - t0) / 1000.0
                        status = when (r) {
                            is AiBrain.Result.Failed -> AiBrain.explain(r.reason) + " (" + r.detail + ") after " + String.format("%.1f", secs) + "s"
                            else -> "Works, took " + String.format("%.1f", secs) + "s. (Remember to press Save.)"
                        }
                    }
                }
            }
        }
        if (status.isNotEmpty()) Text(status, color = HexMuted, fontSize = 13.sp)
        Text(
            "Learned from the AI: $learned phrase${if (learned == 1) "" else "s"}. HexBot remembers what the AI worked out, " +
                "so the same kind of sentence next time is handled on the phone without asking the AI again.",
            color = HexMuted,
            fontSize = 12.sp,
        )
        if (learned > 0) ActionPill("Forget learned phrases") { store.clearLearned(); learned = 0 }
    }
}
