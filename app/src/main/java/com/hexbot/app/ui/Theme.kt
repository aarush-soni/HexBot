package com.hexbot.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val HexRed = Color(0xFFFF2D3A)
val HexRedDeep = Color(0xFF7A0F18)
val HexBg = Color(0xFF060304)
val HexSurface = Color(0xFF130A0C)
val HexSurface2 = Color(0xFF1C1013)
val HexLine = Color(0xFF2E1B1F)
val HexText = Color(0xFFF5EDEE)
val HexMuted = Color(0xFFA89599)
val HexGreen = Color(0xFF5BE38A)
val HexAmber = Color(0xFFFFB454)

private val HexScheme = darkColorScheme(
    primary = HexRed,
    onPrimary = Color.White,
    secondary = HexRedDeep,
    background = HexBg,
    onBackground = HexText,
    surface = HexSurface,
    onSurface = HexText,
    surfaceVariant = HexSurface2,
    onSurfaceVariant = HexMuted,
    outline = HexLine,
)

@Composable
fun HexTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = HexScheme, content = content)
}
