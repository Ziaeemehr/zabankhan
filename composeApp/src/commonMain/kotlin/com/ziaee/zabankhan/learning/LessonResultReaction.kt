package com.ziaee.zabankhan.learning

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.ziaee.zabankhan.resources.Res
import com.ziaee.zabankhan.resources.lesson_naser_applaud
import com.ziaee.zabankhan.resources.lesson_naser_celebrate
import com.ziaee.zabankhan.resources.lesson_naser_retry
import org.jetbrains.compose.resources.imageResource
import kotlin.math.PI
import kotlin.math.sin

private const val FrameColumns = 6
private const val FrameRows = 5
// Transparent padding keeps filtered scaling from sampling neighboring frames.
private const val FrameGutter = 1
private const val FrameDurationNanos = 100_000_000L

@Composable
internal fun LessonResultReaction(correct: Int, total: Int, motion: Boolean, modifier: Modifier = Modifier) {
    val wrong = total - correct
    val needsPractice = wrong >= 2 && wrong >= correct
    val resource = when {
        wrong == 0 -> Res.drawable.lesson_naser_applaud
        needsPractice -> Res.drawable.lesson_naser_retry
        else -> Res.drawable.lesson_naser_celebrate
    }
    val sheet = imageResource(resource)
    val playback = remember(resource, motion) { mutableIntStateOf(0) }
    if (motion) {
        LaunchedEffect(playback) {
            // Use the source GIF's frame timing, independent of the UI animation scale.
            val start = withFrameNanos { it }
            while (true) {
                withFrameNanos { now ->
                    playback.intValue = ((now - start) / FrameDurationNanos % (FrameColumns * FrameRows)).toInt()
                }
            }
        }
    }

    val accent = if (needsPractice) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
    Canvas(modifier.aspectRatio(320f / 150f)) {
        val frame = playback.intValue
        val cell = IntSize(sheet.width / FrameColumns, sheet.height / FrameRows)
        val frameSize = IntSize(cell.width - 2 * FrameGutter, cell.height - 2 * FrameGutter)
        if (frameSize.width <= 0 || frameSize.height <= 0) return@Canvas
        scale(size.width / 320f, size.height / 150f, pivot = Offset.Zero) {
            drawCircle(
                Brush.radialGradient(listOf(accent.copy(alpha = .27f), Color.Transparent), Offset(157f, 76f), 74f),
                radius = 74f,
                center = Offset(157f, 76f),
            )
            drawImage(
                image = sheet,
                srcOffset = IntOffset(
                    frame % FrameColumns * cell.width + FrameGutter,
                    frame / FrameColumns * cell.height + FrameGutter,
                ),
                srcSize = frameSize,
                dstOffset = IntOffset(40, 4),
                dstSize = IntSize(256, 144),
            )
            drawReactionSparks(accent, frame, needsPractice)
        }
    }
}

private fun DrawScope.drawReactionSparks(accent: Color, frame: Int, needsPractice: Boolean) {
    for (index in 0..5) {
        val side = if (index % 2 == 0) -1 else 1
        val row = index / 2
        val wave = sin((frame + row * 4) * 2 * PI / (FrameColumns * FrameRows)).toFloat()
        val x = if (side < 0) 32f + row * 9f else 266f + row * 11f
        val y = 28f + row * 31f + side * wave * 7f
        val color = when {
            needsPractice -> accent.copy(alpha = .65f)
            row == 0 -> Color(0xFFFFCB60)
            row == 1 -> Color(0xFF82C987)
            else -> Color(0xFFF393A3)
        }
        spark(Offset(x, y), (5f + wave * 2f) * if (needsPractice) .68f else 1f, color)
    }
}

private fun DrawScope.spark(center: Offset, radius: Float, color: Color) {
    val (x, y) = center
    val inner = radius * .29f
    val path = Path().apply {
        moveTo(x, y - radius)
        lineTo(x + inner, y - inner)
        lineTo(x + radius, y)
        lineTo(x + inner, y + inner)
        lineTo(x, y + radius)
        lineTo(x - inner, y + inner)
        lineTo(x - radius, y)
        lineTo(x - inner, y - inner)
        close()
    }
    drawPath(path, color)
}
