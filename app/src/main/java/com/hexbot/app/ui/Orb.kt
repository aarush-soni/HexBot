package com.hexbot.app.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** A regular hexagon (pointy-top) as a Path. */
fun hexPath(center: Offset, radius: Float): Path {
    val p = Path()
    for (k in 0..5) {
        val a = Math.toRadians(60.0 * k - 90.0)
        val x = center.x + radius * cos(a).toFloat()
        val y = center.y + radius * sin(a).toFloat()
        if (k == 0) p.moveTo(x, y) else p.lineTo(x, y)
    }
    p.close()
    return p
}

/**
 * The big round control on the home screen. When listening it pulses and its bars dance with your voice.
 * Tap it to start or stop listening.
 */
@Composable
fun HexOrb(listening: Boolean, level: Float, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val infinite = rememberInfiniteTransition(label = "orb")
    val pulse by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart),
        label = "pulse",
    )
    val smooth by animateFloatAsState(targetValue = level, animationSpec = tween(120), label = "level")
    val accent = if (listening) HexRed else HexMuted

    Box(
        modifier = modifier
            .size(210.dp)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val c = center
            val base = size.minDimension * 0.30f

            if (listening) {
                // two expanding rings
                for (k in 0..1) {
                    val p = (pulse + k * 0.5f) % 1f
                    drawCircle(
                        color = HexRed.copy(alpha = (1f - p) * 0.35f),
                        radius = base + p * size.minDimension * 0.2f,
                        center = c,
                        style = Stroke(width = 3.dp.toPx()),
                    )
                }
                // a soft glow that swells with your voice
                drawCircle(
                    color = HexRed.copy(alpha = 0.10f + 0.25f * smooth),
                    radius = base * (1.12f + 0.35f * smooth),
                    center = c,
                )
            }

            // body
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF3A0B10), Color(0xFF12070A)),
                    center = c,
                    radius = base,
                ),
                radius = base,
                center = c,
            )
            drawCircle(color = accent, radius = base, center = c, style = Stroke(width = 2.5.dp.toPx()))

            // hexagon outline
            drawPath(
                path = hexPath(c, base * 0.78f),
                color = accent.copy(alpha = 0.55f),
                style = Stroke(width = 2.dp.toPx(), join = StrokeJoin.Round),
            )

            // voice bars
            val weights = floatArrayOf(0.45f, 0.8f, 1f, 0.8f, 0.45f)
            val gap = base * 0.17f
            weights.forEachIndexed { i, w ->
                val x = c.x + (i - 2) * gap
                val breathe = if (listening) base * 0.04f * (1f + sin(pulse * 2f * PI.toFloat() + i)) else 0f
                val voice = if (listening) base * 0.55f * smooth * w else 0f
                val h = base * 0.10f + breathe + voice
                drawLine(
                    color = if (listening) Color.White else HexMuted,
                    start = Offset(x, c.y - h),
                    end = Offset(x, c.y + h),
                    strokeWidth = 5.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}
