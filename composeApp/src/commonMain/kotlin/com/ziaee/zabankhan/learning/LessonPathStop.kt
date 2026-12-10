package com.ziaee.zabankhan.learning

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.resources.*
import org.jetbrains.compose.resources.stringResource

private val pathGutterWidth = 70.dp

@Composable
internal fun LessonPathSection(content: @Composable () -> Unit) {
    val track = MaterialTheme.colorScheme.outlineVariant
    Box(
        Modifier.fillMaxWidth().drawBehind {
            val center = pathGutterWidth.toPx() / 2
            val x = if (layoutDirection == LayoutDirection.Rtl) size.width - center else center
            drawLine(track, Offset(x, 0f), Offset(x, size.height), strokeWidth = 3.dp.toPx())
        }.padding(start = pathGutterWidth + 4.dp, top = 5.dp, bottom = 5.dp),
    ) {
        content()
    }
}

@Composable
internal fun LessonPathStop(
    number: String,
    alternate: Boolean,
    state: LessonState,
    current: Boolean,
    hasPrevious: Boolean,
    hasFollowing: Boolean,
    previousComplete: Boolean,
    motionEnabled: Boolean,
    locked: Boolean = false,
    content: @Composable () -> Unit,
) {
    val progress = remember { Animatable(1f) }
    LaunchedEffect(current, motionEnabled) {
        progress.snapTo(1f)
        if (current && motionEnabled) {
            progress.snapTo(0f)
            progress.animateTo(1f, tween(650))
        }
    }
    val colors = MaterialTheme.colorScheme
    val accent = colors.primary
    val track = colors.outlineVariant
    val status = when {
        locked -> Res.string.learn_locked
        state.complete -> Res.string.learn_lesson_complete
        current -> Res.string.learn_path_current
        state.score > 0 -> Res.string.learn_path_started
        else -> Res.string.learn_path_upcoming
    }
    Row(
        Modifier.fillMaxWidth().drawBehind {
            val width = pathGutterWidth.toPx()
            val rtl = layoutDirection == LayoutDirection.Rtl
            val gutterStart = if (rtl) size.width - width else 0f
            val centerX = gutterStart + width / 2
            val nodeOnRight = alternate != rtl
            val nodeX = gutterStart + width * if (nodeOnRight) .72f else .28f
            val centerY = size.height / 2
            val stroke = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
            if (hasPrevious) {
                val lead = Path().apply {
                    moveTo(centerX, 0f)
                    cubicTo(centerX, centerY * .48f, nodeX, centerY * .58f, nodeX, centerY)
                }
                drawPath(lead, if (previousComplete || state.complete) accent else track, style = stroke)
            }
            if (hasFollowing) {
                val exit = Path().apply {
                    moveTo(nodeX, centerY)
                    cubicTo(nodeX, centerY * 1.42f, centerX, centerY * 1.52f, centerX, size.height)
                }
                drawPath(exit, if (state.complete) accent else track, style = stroke)
            }
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(pathGutterWidth)) {
            Surface(
                modifier = Modifier.align(if (alternate) Alignment.CenterEnd else Alignment.CenterStart)
                    .size(40.dp).graphicsLayer {
                        val lift = feedbackLift(progress.value)
                        scaleX = 1f + .17f * lift
                        scaleY = scaleX
                    },
                shape = MaterialTheme.shapes.medium,
                color = if (current) accent else colors.secondaryContainer,
                contentColor = if (current) colors.onPrimary else colors.onSecondaryContainer,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    when {
                        locked -> Icon(Icons.Default.Lock, null, Modifier.size(19.dp))
                        state.complete -> Icon(Icons.Default.Check, null, Modifier.size(19.dp))
                        current -> Icon(Icons.Default.PlayArrow, null, Modifier.size(20.dp))
                        else -> Text(number, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
        Column(Modifier.weight(1f).defaultMinSize(minHeight = 76.dp).padding(start = 4.dp, top = 5.dp, bottom = 5.dp)) {
            Text(
                stringResource(status),
                color = if (current) accent else colors.onSurfaceVariant,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(start = 10.dp, top = 2.dp),
            )
            content()
        }
    }
}
