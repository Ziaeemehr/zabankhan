package com.ziaee.zabankhan.learning

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

private val fur = Color(0xFFF6A545)
private val stripe = Color(0xFFD97B1F)
private val cream = Color(0xFFFFF1DC)
private val pink = Color(0xFFFF8FA3)
private val line = Color(0xFF4A2C12)
private val party = listOf(Color(0xFFFF5D73), Color(0xFF2F6BFF), Color(0xFF22A06B), Color(0xFFFFB020))

private const val PEEK_MS = 2_000
private const val DANCE_MS = 6_000

/** A cat that looks over the edge below it for two seconds when a sentence is right. It takes no touches and no room. */
@Composable
internal fun PeekingCat(show: Boolean, key: Any, modifier: Modifier = Modifier) {
    var visible by remember(key) { mutableStateOf(false) }
    val time = remember(key) { Animatable(0f) }
    LaunchedEffect(key, show) {
        visible = show
        if (show) {
            time.snapTo(0f)
            // The delay keeps the cat in sight where the system has animations off and the moves end at once.
            coroutineScope {
                launch { time.animateTo(PEEK_MS / 1000f, tween(PEEK_MS, easing = LinearEasing)) }
                delay(PEEK_MS.toLong())
            }
            visible = false
        }
    }
    AnimatedVisibility(
        visible, modifier.clipToBounds(),
        enter = slideInVertically(spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow)) { it },
        exit = slideOutVertically(tween(220)) { it } + fadeOut(tween(220)),
    ) {
        Canvas(Modifier.size(112.dp, 84.dp)) {
            val t = time.value
            unit(112f) {
                rotate(4f * wave(t, 1.6f), Offset(56f, 84f)) { head(Offset(56f, 50f), t) }
                paw(Offset(27f, 80f)); paw(Offset(85f, 80f))
                hearts(t, Offset(56f, 26f))
            }
        }
    }
}

/** The cat at the end of a set: it hops and waves for some seconds, then sits still. */
@Composable
internal fun DancingCat(modifier: Modifier = Modifier) {
    val time = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(150); time.animateTo(DANCE_MS / 1000f, tween(DANCE_MS, easing = LinearEasing)) }
    Canvas(modifier.size(200.dp, 150.dp)) {
        val t = time.value
        // The moves get smaller towards the end instead of stopping at once.
        val energy = ((DANCE_MS / 1000f - t) / 1.5f).coerceIn(0f, 1f)
        unit(200f) {
            confetti(t)
            val hop = 9f * abs(sin(t * 2f * PI.toFloat())) * energy
            drawOval(line.copy(alpha = .12f), Offset(66f + hop / 2, 140f), Size(68f - hop, 8f))
            translate(0f, -hop) {
                val tail = Path().apply {
                    moveTo(122f, 132f)
                    quadraticTo(158f, 134f, 152f + 8f * wave(t, 1f) * energy, 98f)
                }
                drawPath(tail, fur, style = Stroke(11f, cap = StrokeCap.Round))
                drawOval(fur, Offset(70f, 84f), Size(60f, 58f))
                drawOval(cream, Offset(83f, 98f), Size(34f, 40f))
                paw(Offset(84f, 139f)); paw(Offset(116f, 139f))
                val swing = 14f * wave(t, 2f) * energy
                arm(Offset(76f, 104f), Offset(56f, 84f - swing)); arm(Offset(124f, 104f), Offset(144f, 84f + swing))
                rotate(6f * wave(t, 1f) * energy, Offset(100f, 92f)) { head(Offset(100f, 62f), t) }
            }
            hearts(t, Offset(100f, 30f))
        }
    }
}

private fun wave(t: Float, perSecond: Float) = sin(t * perSecond * 2f * PI.toFloat())

/** Draws in a space [width] units wide, whatever the size on the screen. */
private inline fun DrawScope.unit(width: Float, draw: DrawScope.() -> Unit) =
    scale(size.width / width, Offset.Zero) { draw() }

private fun DrawScope.head(at: Offset, t: Float) = translate(at.x, at.y) {
    for (side in listOf(-1f, 1f)) {
        val twitch = 2f * wave(t, 3f) * side
        fun ear(inset: Float) = Path().apply {
            moveTo(side * (33f - inset), -10f - inset)
            lineTo(side * (31f - inset / 2) + twitch, -40f + inset * 1.6f)
            lineTo(side * (8f + inset), -25f)
            close()
        }
        drawPath(ear(0f), fur); drawPath(ear(5f), pink)
    }
    drawOval(fur, Offset(-36f, -30f), Size(72f, 58f))
    for (x in listOf(-9f, 0f, 9f)) drawLine(stripe, Offset(x, -28f), Offset(x * .8f, if (x == 0f) -15f else -19f), 4f, StrokeCap.Round)
    drawOval(cream, Offset(-17f, 3f), Size(34f, 22f))
    val smile = Stroke(2.6f, cap = StrokeCap.Round)
    for (side in listOf(-1f, 1f)) {
        // Eyes closed with joy.
        drawArc(line, 200f, 140f, false, Offset(side * 17f - 7f, -7f), Size(14f, 13f), style = Stroke(3.2f, cap = StrokeCap.Round))
        drawCircle(pink.copy(alpha = .55f), 5f, Offset(side * 25f, 9f))
        drawLine(line.copy(alpha = .5f), Offset(side * 27f, 14f), Offset(side * 42f, 11f), 1.4f, StrokeCap.Round)
        drawLine(line.copy(alpha = .5f), Offset(side * 26f, 18f), Offset(side * 41f, 20f), 1.4f, StrokeCap.Round)
        drawArc(line, 10f, 160f, false, Offset(if (side < 0) -9f else 0f, 7f), Size(9f, 8f), style = smile)
    }
    drawPath(Path().apply { moveTo(-4f, 5f); lineTo(4f, 5f); lineTo(0f, 10f); close() }, pink)
}

private fun DrawScope.paw(at: Offset) {
    drawOval(fur, Offset(at.x - 12f, at.y - 9f), Size(24f, 18f))
    for (x in listOf(-4f, 4f)) drawLine(stripe, Offset(at.x + x, at.y - 1f), Offset(at.x + x, at.y + 5f), 1.8f, StrokeCap.Round)
}

private fun DrawScope.arm(from: Offset, to: Offset) {
    drawLine(fur, from, to, 15f, StrokeCap.Round)
    drawCircle(cream, 6f, to)
}

/** Three hearts that rise one after the other and fade. */
private fun DrawScope.hearts(t: Float, from: Offset) = listOf(-40f, 38f, -26f).forEachIndexed { index, x ->
    val life = (t - .25f - index * .3f) / 1.1f
    if (life in 0f..1f) translate(from.x + x + 3f * wave(t, 1.2f), from.y + 8f - 26f * life) {
        val heart = Path().apply {
            moveTo(0f, 6f)
            cubicTo(-11f, -2f, -6f, -10f, 0f, -4f)
            cubicTo(6f, -10f, 11f, -2f, 0f, 6f)
        }
        drawPath(heart, party[0], alpha = 1f - life * life)
    }
}

private fun DrawScope.confetti(t: Float) = repeat(22) { index ->
    val life = (t - (index % 5) * .18f) / 2.6f
    if (life in 0f..1f) {
        val at = Offset(6f + (index * 53 % 188) + 6f * wave(t + index, .7f), -6f + 150f * life)
        rotate(index * 40f + t * 200f, at) {
            drawRect(party[index % party.size], at - Offset(3f, 2f), Size(6f, 4f), alpha = 1f - life * life)
        }
    }
}
