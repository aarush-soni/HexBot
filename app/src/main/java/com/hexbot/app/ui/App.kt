package com.hexbot.app.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import com.hexbot.app.HexLog
import com.hexbot.app.brain.Executor
import com.hexbot.app.brain.Reply
import com.hexbot.app.phone.LocationHelper
import com.hexbot.app.phone.PhoneControl
import com.hexbot.app.brain.Conversation
import com.hexbot.app.schedule.Reminder
import com.hexbot.app.schedule.Scheduler
import com.hexbot.app.schedule.Store
import com.hexbot.app.voice.CommandRecognizer
import com.hexbot.app.voice.ModelManager
import com.hexbot.app.voice.Speaker
import com.hexbot.app.voice.VoiceState
import com.hexbot.app.voice.WakeWordService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Runs a typed or tapped command exactly like a spoken one, and shows/speaks the reply. */
fun runCommand(ctx: Context, scope: CoroutineScope, text: String) {
    scope.launch {
        HexLog.add("you", text)
        val reply = withContext(Dispatchers.Default) {
            try {
                Executor(ctx).handle(text)
            } catch (e: Exception) {
                Reply("Sorry, something went wrong.")
            }
        }
        HexLog.add("hex", reply.text)
        Speaker.say(reply.speech)
    }
}

@Composable
fun HexApp(resumeTick: Int) {
    val appContext = LocalContext.current
    val honorificStore = remember { Store(appContext) }
    var honorific by remember { mutableStateOf(honorificStore.honorific) }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var localTick by remember { mutableIntStateOf(0) }
    val refresh = resumeTick + localTick

    var showSplash by rememberSaveable { mutableStateOf(true) }
    var tab by rememberSaveable { mutableStateOf(0) }

    val listening by VoiceState.listening.collectAsState()
    val level by VoiceState.level.collectAsState()
    val status by VoiceState.status.collectAsState()
    val caption by VoiceState.caption.collectAsState()
    val progress by ModelManager.progress.collectAsState()
    val downloadError by ModelManager.error.collectAsState()
    val log by HexLog.lines.collectAsState()
    val pending by Conversation.state.collectAsState()

    val entries by produceState<List<Reminder>>(emptyList()) {
        while (true) {
            value = Store(ctx).reminders().sortedBy { it.at }
            delay(1000)
        }
    }

    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { localTick++ }

    val askMulti = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        localTick++
        // Restart the listener so it picks up the location type (weather/where-am-I with the screen off).
        if (VoiceState.listening.value) WakeWordService.start(ctx)
    }

    fun openSettings(action: String, withPackage: Boolean = false) {
        val i = Intent(action)
        if (withPackage) i.data = Uri.parse("package:${ctx.packageName}")
        ctx.startActivity(i)
    }

    val micOk = remember(refresh) { has(ctx, Manifest.permission.RECORD_AUDIO) }
    val notifOk = remember(refresh) {
        Build.VERSION.SDK_INT < 33 || has(ctx, Manifest.permission.POST_NOTIFICATIONS)
    }
    val modelReady = remember(refresh, progress) { ModelManager.isInstalled(ctx) }

    val step = when {
        !micOk -> SetupStep.MIC
        !notifOk -> SetupStep.NOTIFICATIONS
        progress >= 0 -> SetupStep.DOWNLOADING
        !modelReady -> SetupStep.MODEL
        else -> SetupStep.READY
    }

    val onStep: () -> Unit = {
        when (step) {
            SetupStep.MIC -> askPermission.launch(Manifest.permission.RECORD_AUDIO)
            SetupStep.NOTIFICATIONS -> askPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            SetupStep.MODEL -> {
                scope.launch { ModelManager.download(ctx) }
            }
            else -> Unit
        }
    }

    val download: () -> Unit = { scope.launch { ModelManager.download(ctx) } }

    val perms = remember(refresh) {
        buildList {
            add(Perm("Microphone", "Needed to hear “Hey Hex”", micOk, true) {
                askPermission.launch(Manifest.permission.RECORD_AUDIO)
            })
            if (Build.VERSION.SDK_INT >= 33) {
                add(Perm("Notifications", "Needed for alarms and reminders", notifOk, true) {
                    askPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                })
            }
            add(Perm("Contacts", "Find people when you say “call …”", has(ctx, Manifest.permission.READ_CONTACTS), false) {
                askPermission.launch(Manifest.permission.READ_CONTACTS)
            })
            add(Perm("Phone calls", "Place the call directly instead of opening the dialer", has(ctx, Manifest.permission.CALL_PHONE), false) {
                askPermission.launch(Manifest.permission.CALL_PHONE)
            })
            add(Perm("Location", "Weather here and “where am I”", LocationHelper.hasPermission(ctx), false) {
                askMulti.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            })
            add(Perm("Send SMS", "Send texts directly after you say yes", has(ctx, Manifest.permission.SEND_SMS), false) {
                askPermission.launch(Manifest.permission.SEND_SMS)
            })
            add(Perm("Answer phone calls", "Lets HexBot pick up or reject normal calls by voice", has(ctx, Manifest.permission.ANSWER_PHONE_CALLS), false) {
                askPermission.launch(Manifest.permission.ANSWER_PHONE_CALLS)
            })
            add(Perm("Phone control", "Flip Wi-Fi, Bluetooth, data, airplane mode; scroll, zoom, tap results, search inside apps; close apps; tap Send", PhoneControl.enabled(ctx), false) {
                openSettings(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            })
            add(Perm("Display over other apps", "Open apps and set Clock alarms while HexBot runs in the background", Settings.canDrawOverlays(ctx), false) {
                openSettings(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, withPackage = true)
            })
            add(
                Perm(
                    "Notification access", "Read your notifications aloud",
                    NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName), false,
                ) { openSettings(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) }
            )
            add(
                Perm(
                    "Unrestricted battery", "Stops Android from putting the listener to sleep",
                    ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName), false,
                ) { openSettings(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS) }
            )
        }
    }

    val store = remember { Store(ctx) }
    var engine by remember { mutableStateOf(store.engine) }
    val googleAvailable = remember { CommandRecognizer.available(ctx) }

    if (!showSplash && honorific == null) {
        AskHonorificDialog { choice ->
            honorificStore.honorific = choice
            honorific = choice
        }
    }

    Crossfade(targetState = showSplash, animationSpec = tween(500), label = "root") { splash ->
        if (splash) {
            HexSplash(onDone = { showSplash = false })
        } else {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f)) {
                    when (tab) {
                        0 -> HomeScreen(
                            listening = listening,
                            level = level,
                            status = status,
                            caption = caption,
                            step = step,
                            progress = progress,
                            downloadError = downloadError,
                            log = log,
                            onOrb = { if (listening) WakeWordService.stop(ctx) else WakeWordService.start(ctx) },
                            onStep = onStep,
                            onRun = { text -> runCommand(ctx, scope, text) },
                            pending = pending != null,
                        )
                        1 -> PlanScreen(
                            entries = entries,
                            onDelete = { r ->
                                store.remove(r.id)
                                Scheduler.cancel(ctx, r.id)
                            },
                            onTest = {
                                val r = Reminder(store.nextId(), "Test alarm: HexBot is working!", System.currentTimeMillis() + 10_000, "alarm")
                                store.add(r)
                                Scheduler.schedule(ctx, r)
                            },
                        )
                        2 -> SkillsScreen(onTry = { text ->
                            runCommand(ctx, scope, text)
                            tab = 0
                        })
                        else -> SetupScreen(
                            perms = perms,
                            modelReady = modelReady,
                            progress = progress,
                            downloadError = downloadError,
                            onDownload = download,
                            engine = engine,
                            googleAvailable = googleAvailable,
                            onOpenAppInfo = { openSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, withPackage = true) },
                            onEngine = { choice ->
                                engine = choice
                                store.engine = choice
                            },
                        )
                    }
                }
                HexNavBar(selected = tab, onSelect = { tab = it })
            }
        }
    }
}

@Composable
private fun HexNavBar(selected: Int, onSelect: (Int) -> Unit) {
    val items = listOf(
        "Home" to Icons.Filled.Home,
        "Plan" to Icons.Filled.DateRange,
        "Skills" to Icons.Filled.Star,
        "Setup" to Icons.Filled.Settings,
    )
    NavigationBar(containerColor = HexSurface, contentColor = HexText, tonalElevation = 0.dp) {
        items.forEachIndexed { i, (label, icon) ->
            NavigationBarItem(
                selected = selected == i,
                onClick = { onSelect(i) },
                icon = { Icon(icon, contentDescription = label) },
                label = { Text(label, fontSize = 12.sp) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = Color.White,
                    selectedTextColor = HexRed,
                    indicatorColor = HexRedDeep,
                    unselectedIconColor = HexMuted,
                    unselectedTextColor = HexMuted,
                ),
            )
        }
    }
}
