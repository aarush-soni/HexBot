package com.hexbot.app.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.hexbot.app.HexLog
import com.hexbot.app.R
import com.hexbot.app.brain.Executor
import com.hexbot.app.schedule.HexNotifications
import com.hexbot.app.voice.ModelManager
import com.hexbot.app.voice.Speaker
import com.hexbot.app.voice.WakeWordService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val HexRed = Color(0xFFFF2A2A)

private val HexColors = darkColorScheme(
    primary = HexRed,
    onPrimary = Color.White,
    secondary = Color(0xFFB3261E),
    background = Color(0xFF070303),
    onBackground = Color(0xFFF2E9E9),
    surface = Color(0xFF150808),
    onSurface = Color(0xFFF2E9E9),
    surfaceVariant = Color(0xFF220C0C),
    onSurfaceVariant = Color(0xFFD9C5C5),
)

class MainActivity : ComponentActivity() {
    private val resumeTick = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Speaker.init(applicationContext)
        HexNotifications.ensureChannels(this)
        setContent {
            MaterialTheme(colorScheme = HexColors) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    HexScreen(resumeTick.intValue)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumeTick.intValue++
    }
}

private data class Perm(val title: String, val why: String, val granted: Boolean, val grant: () -> Unit)

private fun has(ctx: Context, permission: String) =
    ContextCompat.checkSelfPermission(ctx, permission) == PackageManager.PERMISSION_GRANTED

@Composable
private fun HexScreen(resumeTick: Int) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var localTick by remember { mutableIntStateOf(0) }
    val refresh = resumeTick + localTick

    val running by produceState(false) {
        while (true) {
            value = WakeWordService.running
            delay(700)
        }
    }
    val progress by ModelManager.progress.collectAsState()
    val downloadError by ModelManager.error.collectAsState()
    val log by HexLog.lines.collectAsState()
    val modelReady = remember(refresh, progress) { ModelManager.isInstalled(ctx) }

    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { localTick++ }

    fun openSettings(action: String, withPackage: Boolean = false) {
        val i = Intent(action)
        if (withPackage) i.data = Uri.parse("package:${ctx.packageName}")
        ctx.startActivity(i)
    }

    val micOk = remember(refresh) { has(ctx, Manifest.permission.RECORD_AUDIO) }

    val perms = remember(refresh) {
        buildList {
            add(Perm("Microphone", "Needed to hear “Hey Hex”", micOk) { askPermission.launch(Manifest.permission.RECORD_AUDIO) })
            if (Build.VERSION.SDK_INT >= 33) {
                add(
                    Perm(
                        "Notifications", "Needed for alarms and reminders",
                        has(ctx, Manifest.permission.POST_NOTIFICATIONS),
                    ) { askPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }
                )
            }
            add(Perm("Contacts", "Needed to find people when you say “call …”", has(ctx, Manifest.permission.READ_CONTACTS)) {
                askPermission.launch(Manifest.permission.READ_CONTACTS)
            })
            add(Perm("Phone calls", "Lets HexBot place the call directly", has(ctx, Manifest.permission.CALL_PHONE)) {
                askPermission.launch(Manifest.permission.CALL_PHONE)
            })
            add(Perm("Display over other apps", "Lets HexBot open apps while it runs in the background", Settings.canDrawOverlays(ctx)) {
                openSettings(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, withPackage = true)
            })
            add(
                Perm(
                    "Notification access", "Lets HexBot read your notifications aloud",
                    NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName),
                ) { openSettings(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) }
            )
            add(
                Perm(
                    "Unrestricted battery", "Stops Android from killing the listener",
                    ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName),
                ) { openSettings(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS) }
            )
        }
    }

    var input by remember { mutableStateOf("") }
    fun send() {
        val text = input.trim()
        if (text.isEmpty()) return
        input = ""
        scope.launch {
            HexLog.add("you", text)
            val reply = withContext(Dispatchers.Default) {
                try {
                    Executor(ctx).handle(text)
                } catch (e: Exception) {
                    "Sorry, something went wrong."
                }
            }
            HexLog.add("hex", reply)
            Speaker.say(reply)
            localTick++
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Image(
                    painter = painterResource(R.drawable.hexbot_logo),
                    contentDescription = "HexBot logo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(150.dp).clip(RoundedCornerShape(30.dp)),
                )
                Text("HexBot", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = HexRed)
                Text("Say “Hey Hex” and a command", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        item {
            HexCard {
                Text(if (running) "Listening" else "Not listening", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                when {
                    !modelReady -> {
                        Text("First, download the offline voice model (about 36 MB, one time).")
                        if (progress in 0..100) {
                            LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
                            Text("Downloading… $progress%")
                        } else if (progress > 100) {
                            Text("Unpacking…")
                        } else {
                            Button(onClick = { scope.launch { ModelManager.download(ctx) } }) { Text("Download voice model") }
                        }
                        downloadError?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                    }
                    !micOk -> Text("Grant the Microphone permission below to start.")
                    else -> Button(onClick = {
                        if (running) WakeWordService.stop(ctx) else WakeWordService.start(ctx)
                    }) { Text(if (running) "Stop listening" else "Start listening") }
                }
            }
        }

        item {
            HexCard {
                Text("Try a command", fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("set alarm for 7 am") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { send() }),
                )
                OutlinedButton(onClick = { send() }) { Text("Send") }
            }
        }

        if (log.isNotEmpty()) {
            item {
                HexCard {
                    Text("Conversation", fontWeight = FontWeight.Bold)
                    log.asReversed().take(12).forEach {
                        Text(
                            (if (it.who == "you") "You: " else "Hex: ") + it.text,
                            color = if (it.who == "you") MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }

        item { Text("Setup", fontWeight = FontWeight.Bold, fontSize = 18.sp) }
        items(perms) { p ->
            HexCard {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(p.title, fontWeight = FontWeight.Bold)
                        Text(p.why, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                    }
                    if (p.granted) {
                        Text("✓ On", color = Color(0xFF6FD08C))
                    } else {
                        OutlinedButton(onClick = p.grant) { Text("Allow") }
                    }
                }
            }
        }
    }
}

@Composable
private fun HexCard(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}
