package com.hexbot.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hexbot.app.LogLine
import com.hexbot.app.R

enum class SetupStep { MIC, NOTIFICATIONS, MODEL, DOWNLOADING, READY }

private val QUICK_COMMANDS = listOf(
    "What time is it",
    "Set alarm for 7 am",
    "Remind me in 10 minutes to stretch",
    "What's the weather",
    "Where am I",
    "Volume up",
    "Help",
)

@Composable
fun HomeScreen(
    listening: Boolean,
    level: Float,
    status: String,
    caption: String,
    step: SetupStep,
    progress: Int,
    downloadError: String?,
    log: List<LogLine>,
    onOrb: () -> Unit,
    onStep: () -> Unit,
    onRun: (String) -> Unit,
    pending: Boolean = false,
) {
    var input by remember { mutableStateOf("") }
    var inputFocused by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val listState = rememberLazyListState()

    LaunchedEffect(log.size) {
        if (log.isNotEmpty()) listState.animateScrollToItem(log.size - 1)
    }

    fun submit() {
        val text = input.trim()
        if (text.isEmpty()) return
        input = ""
        focusManager.clearFocus()
        onRun(text)
    }

    Column(Modifier.fillMaxSize()) {
        HomeTopBar(listening)

        // While typing, give the space to the keyboard and chat.
        if (!inputFocused) {
            if (step == SetupStep.READY) {
                Column(
                    Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    HexOrb(listening = listening, level = level, onClick = onOrb)
                    Text(
                        text = status,
                        color = HexText,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 24.dp),
                    )
                    Text(
                        text = if (caption.isBlank()) {
                            "Tap the orb to " + (if (listening) "stop" else "start") + " listening"
                        } else {
                            "“$caption”"
                        },
                        color = HexMuted,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                    )
                }
            } else {
                SetupBanner(step, progress, downloadError, onStep)
            }

            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(QUICK_COMMANDS) { cmd ->
                    Text(
                        text = cmd,
                        color = HexText,
                        fontSize = 13.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(HexSurface)
                            .border(1.dp, HexLine, RoundedCornerShape(50))
                            .clickable { onRun(cmd) }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (log.isEmpty()) {
                Text(
                    text = "Say “Hey Hex” or type a command below.",
                    color = HexMuted,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.Center).padding(24.dp),
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(log) { line -> Bubble(line) }
                }
            }
        }

        if (pending) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "Yes, send it",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(HexRed)
                        .clickable { onRun("yes") }.padding(horizontal = 18.dp, vertical = 10.dp),
                )
                Text(
                    "No",
                    color = HexText,
                    fontSize = 14.sp,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(HexSurface)
                        .border(1.dp, HexLine, RoundedCornerShape(50))
                        .clickable { onRun("no") }.padding(horizontal = 18.dp, vertical = 10.dp),
                )
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.weight(1f).onFocusChanged { inputFocused = it.isFocused },
                singleLine = true,
                shape = RoundedCornerShape(28.dp),
                placeholder = { Text("Type a command…", color = HexMuted) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { submit() }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = HexRed,
                    unfocusedBorderColor = HexLine,
                    focusedContainerColor = HexSurface,
                    unfocusedContainerColor = HexSurface,
                    cursorColor = HexRed,
                    focusedTextColor = HexText,
                    unfocusedTextColor = HexText,
                ),
            )
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(HexRed)
                    .clickable { submit() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = Color.White)
            }
        }
    }
}

@Composable
private fun HomeTopBar(listening: Boolean) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painter = painterResource(R.drawable.hexbot_logo),
            contentDescription = null,
            modifier = Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)),
        )
        Spacer(Modifier.width(10.dp))
        Text("HexBot", color = HexText, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.weight(1f))
        StatusChip(if (listening) "LISTENING" else "OFF", if (listening) HexGreen else HexMuted)
    }
}

@Composable
private fun Bubble(line: LogLine) {
    val mine = line.who == "you"
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
    ) {
        Text(
            text = line.text,
            color = HexText,
            fontSize = 15.sp,
            modifier = Modifier
                .widthIn(max = 300.dp)
                .clip(
                    RoundedCornerShape(
                        topStart = 18.dp,
                        topEnd = 18.dp,
                        bottomStart = if (mine) 18.dp else 4.dp,
                        bottomEnd = if (mine) 4.dp else 18.dp,
                    )
                )
                .background(if (mine) HexRedDeep else HexSurface2)
                .padding(horizontal = 14.dp, vertical = 10.dp),
        )
    }
}

private data class BannerText(val n: Int, val title: String, val body: String, val button: String)

@Composable
private fun SetupBanner(step: SetupStep, progress: Int, error: String?, onAction: () -> Unit) {
    val t = when (step) {
        SetupStep.MIC -> BannerText(
            1, "Let HexBot hear you",
            "Allow the microphone so I can listen for “Hey Hex”. Audio is processed on your phone and never leaves it.",
            "Allow microphone",
        )
        SetupStep.NOTIFICATIONS -> BannerText(
            2, "Allow notifications",
            "Alarms and reminders reach you as notifications.",
            "Allow notifications",
        )
        SetupStep.MODEL -> BannerText(
            3, "Download the voice model",
            "A one-time download of about 36 MB so I can understand speech offline.",
            "Download",
        )
        SetupStep.DOWNLOADING -> BannerText(3, "Downloading voice model…", "Keep the app open until it finishes.", "")
        SetupStep.READY -> BannerText(0, "", "", "")
    }

    Panel(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text("STEP ${t.n} OF 3", color = HexRed, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
        Text(t.title, color = HexText, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(t.body, color = HexMuted, fontSize = 14.sp)
        if (step == SetupStep.DOWNLOADING) {
            if (progress in 0..100) {
                LinearProgressIndicator(
                    progress = { progress / 100f },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    color = HexRed,
                    trackColor = HexLine,
                )
                Text("$progress%", color = HexText, fontSize = 13.sp)
            } else {
                Text("Unpacking…", color = HexText, fontSize = 13.sp)
            }
        } else {
            Row(Modifier.padding(top = 8.dp)) { ActionPill(t.button, onAction) }
        }
        if (error != null) Text(error, color = HexAmber, fontSize = 13.sp)
    }
}
