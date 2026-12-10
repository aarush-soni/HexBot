package com.hexbot.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun SetupScreen(
    perms: List<Perm>,
    modelReady: Boolean,
    progress: Int,
    downloadError: String?,
    onDownload: () -> Unit,
    engine: String,
    googleAvailable: Boolean,
    onEngine: (String) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { ScreenTitle("Setup", "Everything HexBot needs, in one place") }

        item { SectionLabel("Essentials") }
        item {
            Panel {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Voice model", color = HexText, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text("Offline speech recognition (about 36 MB)", color = HexMuted, fontSize = 13.sp)
                    }
                    Spacer(Modifier.width(12.dp))
                    when {
                        modelReady -> StatusChip("READY", HexGreen)
                        progress in 0..100 -> StatusChip("$progress%", HexAmber)
                        progress > 100 -> StatusChip("UNPACKING", HexAmber)
                        else -> ActionPill("Download", onDownload)
                    }
                }
                if (progress in 0..100) {
                    LinearProgressIndicator(
                        progress = { progress / 100f },
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        color = HexRed,
                        trackColor = HexLine,
                    )
                }
                if (downloadError != null) Text(downloadError, color = HexAmber, fontSize = 13.sp)
            }
        }
        item {
            Panel {
                Text("Understanding commands", color = HexText, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "How should I understand what you say after “Hey Hex”?",
                    color = HexMuted,
                    fontSize = 13.sp,
                )
                val useGoogle = engine == "google" && googleAvailable
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceCard(
                        title = "Accurate",
                        caption = if (googleAvailable) "Phone speech service" else "Not on this phone",
                        selected = useGoogle,
                        enabled = googleAvailable,
                        modifier = Modifier.weight(1f),
                    ) { onEngine("google") }
                    ChoiceCard(
                        title = "Offline",
                        caption = "Private, less accurate",
                        selected = !useGoogle,
                        enabled = true,
                        modifier = Modifier.weight(1f),
                    ) { onEngine("offline") }
                }
                Text(
                    text = if (useGoogle) {
                        "Listening for “Hey Hex” always stays on your phone. Only the command you say afterwards goes to your phone's speech service, which is usually Google's."
                    } else {
                        "Everything stays on your phone. Understanding is less accurate, so speak clearly."
                    },
                    color = HexMuted,
                    fontSize = 12.sp,
                )
            }
        }
        items(perms.filter { it.essential }) { PermRow(it) }

        item { SectionLabel("Optional features") }
        items(perms.filter { !it.essential }) { PermRow(it) }

        item { SectionLabel("About") }
        item {
            Panel {
                Text("HexBot 0.2.0", color = HexText, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "Speech is recognized on your phone and the audio is thrown away. Only sentences that start with “Hey Hex” are acted on. " +
                        "Your reminders and nicknames stay on this device. The only thing that goes online is a search, which asks Wikipedia.",
                    color = HexMuted,
                    fontSize = 13.sp,
                )
            }
        }
    }
}
