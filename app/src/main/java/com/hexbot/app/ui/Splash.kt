package com.hexbot.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hexbot.app.R
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Opening animation: a glowing hexagon draws itself, the HexBot logo rises out of it,
 * then the tagline fades in. Tap anywhere to skip.
 */
@Composable
fun HexSplash(onDone: () -> Unit) {
    val ring = remember { Animatable(0f) }
    val logo = remember { Animatable(0f) }
    val tagline = remember { Animatable(0f) }
    var finished by remember { mutableStateOf(false) }

    val pulse = rememberInfiniteTransition(label = "splashPulse")
    val glow by pulse.animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "glow",
    )

    fun finish() {
        if (!finished) {
            finished = true
            onDone()
        }
    }

    LaunchedEffect(Unit) {
        coroutineScope {
            launch { ring.animateTo(1f, tween(1100, easing = FastOutSlowInEasing)) }
            launch {
                delay(500)
                logo.animateTo(1f, tween(800, easing = FastOutSlowInEasing))
            }
            launch {
                delay(1150)
                tagline.animateTo(1f, tween(600))
            }
        }
        delay(550)
        finish()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(HexBg)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { finish() },
        contentAlignment = Alignment.Center,
    ) {
        // soft red glow behind everything
        Box(
            Modifier
                .size(340.dp)
                .background(
                    Brush.radialGradient(
                        colors = listOf(HexRed.copy(alpha = 0.32f * glow * logo.value), Color.Transparent)
                    ),
                    CircleShape,
                )
        )

        // hexagon that draws itself
        Canvas(Modifier.size(280.dp)) {
            val hex = hexPath(center, size.minDimension * 0.46f)
            val measure = PathMeasure()
            measure.setPath(hex, false)
            val segment = Path()
            measure.getSegment(0f, measure.length * ring.value, segment, true)
            drawPath(
                path = segment,
                color = HexRed.copy(alpha = 0.25f),
                style = Stroke(width = 16.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            drawPath(
                path = segment,
                color = HexRed,
                style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }

        // the logo
        androidx.compose.foundation.Image(
            painter = painterResource(R.drawable.hexbot_logo),
            contentDescription = "HexBot",
            modifier = Modifier
                .size(150.dp)
                .graphicsLayer {
                    val s = 0.7f + 0.3f * logo.value
                    scaleX = s
                    scaleY = s
                    alpha = logo.value
                }
                .clip(RoundedCornerShape(30.dp)),
        )

        Text(
            text = "Say “Hey Hex”",
            color = HexMuted,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 2.sp,
            modifier = Modifier
                .offset(y = 190.dp)
                .graphicsLayer { alpha = tagline.value },
        )
    }
}
