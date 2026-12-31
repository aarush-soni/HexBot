package com.hexbot.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private data class Skill(val title: String, val blurb: String, val examples: List<String>)

private val SKILLS = listOf(
    Skill(
        "Alarms & timers", "Alarms go to your Clock app when Android allows it.",
        listOf("Set alarm for 7 am", "Set an alarm in 20 minutes", "Set a timer for 10 minutes"),
    ),
    Skill(
        "Reminders", "A notification at the right moment.",
        listOf("Remind me to drink water in 10 minutes", "Remind me at 5 pm to call mom"),
    ),
    Skill(
        "Study timetable", "Tell me the plan once. I'll tell you when to switch.",
        listOf(
            "I'm starting to study maths now, then chemistry after 45 minutes",
            "Timetable maths 45 minutes then break 10 minutes then physics 1 hour",
            "Cancel my timetable",
        ),
    ),
    Skill(
        "Time & info", "Quick answers.",
        listOf("What time is it", "What's the date", "Who is Abdul Kalam", "Search the web for best laptops", "What's the news"),
    ),
    Skill(
        "Apps & calls", "Opens apps and calls people from your contacts.",
        listOf("Open YouTube", "Call Mom", "Remember that mom means Priya Sharma"),
    ),
    Skill(
        "Control the screen", "Fast hands-free control of any app. Needs Phone control in Setup.",
        listOf("Scroll down", "Zoom in", "Take a screenshot", "Lock the phone", "Open quick settings", "Search lofi beats in this app", "Play result 3", "Open dialer and dial 112"),
    ),
    Skill(
        "Everyday helpers", "Work offline, no setup.",
        listOf("What is 15 percent of 2400", "Convert 10 km to miles", "Note down buy milk", "Read my notes", "What's my battery", "Flip a coin", "Tell me a joke"),
    ),
    Skill(
        "Music", "Spotify and media controls.",
        listOf("Play Kesariya on Spotify", "Search Kesariya on Spotify", "Play my liked songs", "Pause", "Next song"),
    ),
    Skill(
        "Your phone", "Volume, flashlight and notifications.",
        listOf("Volume up", "Set volume to 50 percent", "Turn on the flashlight", "Read my notifications"),
    ),
    Skill(
        "Switches", "Needs Phone control in Setup.",
        listOf("Turn off Wi-Fi", "Turn on Bluetooth", "Turn off mobile data", "Turn on airplane mode", "Close Instagram"),
    ),
    Skill(
        "Messages", "I always ask before sending. WhatsApp, SMS or email.",
        listOf("Send a WhatsApp to Mom saying I'll be late", "Text Rahul saying call me", "Send a message to Dad", "Email john@example.com saying hello"),
    ),
    Skill(
        "Weather & location", "No place means where you are right now.",
        listOf("What's the weather", "Weather in Paris tomorrow", "Where am I", "Is it going to rain in Goa"),
    ),
    Skill(
        "Web pages", "I read the page and tell you the gist.",
        listOf("Summarize bbc.com", "Look up latest ISRO news"),
    ),
)

@Composable
fun SkillsScreen(onTry: (String) -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { ScreenTitle("Skills", "Say “Hey Hex” first, or tap an example to try it") }
        items(SKILLS) { skill ->
            Panel {
                Text(skill.title, color = HexText, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(skill.blurb, color = HexMuted, fontSize = 13.sp, modifier = Modifier.padding(bottom = 6.dp))
                skill.examples.forEach { example ->
                    Text(
                        text = "“$example”",
                        color = HexText,
                        fontSize = 14.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(HexSurface2)
                            .clickable { onTry(example) }
                            .padding(horizontal = 12.dp, vertical = 11.dp),
                    )
                }
            }
        }
    }
}
