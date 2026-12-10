package com.hexbot.app.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import com.hexbot.app.AppState
import com.hexbot.app.schedule.HexNotifications
import com.hexbot.app.voice.Speaker

class MainActivity : ComponentActivity() {
    private val resumeTick = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Speaker.init(applicationContext)
        HexNotifications.ensureChannels(this)
        setContent {
            HexTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = HexBg) {
                    HexApp(resumeTick.intValue)
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        AppState.visible = true
    }

    override fun onStop() {
        AppState.visible = false
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        resumeTick.intValue++
    }
}
