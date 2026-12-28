package com.ziaee.zabankhan.watch

import com.ziaee.zabankhan.ui.ParentCoversVideo
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.data.AppSettings
import com.ziaee.zabankhan.data.WatchPlace
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.ui.ActionMenuDivider
import com.ziaee.zabankhan.ui.EditorialActionMenu
import org.jetbrains.compose.resources.stringResource

/** Where the full transcript and the dictionary go around the video. */
@Composable
internal fun WatchLayoutMenu(
    expanded: Boolean, settings: AppSettings, onDismiss: () -> Unit,
    onTranscript: (Boolean) -> Unit, onTranscriptPlace: (WatchPlace) -> Unit, onDictionaryPlace: (WatchPlace) -> Unit,
) {
    @Composable fun choice(label: String, selected: Boolean, onClick: () -> Unit) = DropdownMenuItem(
        text = { Text(label) }, onClick = onClick,
        leadingIcon = { if (selected) Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary) },
    )
    @Composable fun heading(label: String) = Text(label, Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    // The menu stays open, so the effect of each choice can be seen and changed right away.
    EditorialActionMenu(expanded, onDismissRequest = onDismiss) {
        heading(stringResource(Res.string.watch_layout_transcript))
        val shown = settings.watchTranscriptBeside
        choice(stringResource(Res.string.watch_layout_hidden), !shown) { onTranscript(false) }
        listOf(WatchPlace.RIGHT to Res.string.watch_layout_right, WatchPlace.LEFT to Res.string.watch_layout_left,
            WatchPlace.BELOW to Res.string.watch_layout_below).forEach { (place, label) ->
            choice(stringResource(label), shown && settings.watchTranscriptPlace == place) { onTranscriptPlace(place) }
        }
        ActionMenuDivider()
        heading(stringResource(Res.string.watch_layout_dictionary))
        listOf(WatchPlace.RIGHT to Res.string.watch_layout_right, WatchPlace.LEFT to Res.string.watch_layout_left,
            WatchPlace.FLOATING to Res.string.watch_layout_floating).forEach { (place, label) ->
            choice(stringResource(label), settings.watchDictionaryPlace == place) { onDictionaryPlace(place) }
        }
    }
}

/** The line between the video and a side panel; dragging it changes the panel width. */
@Composable
internal fun WatchPanelDivider(onDrag: (Float) -> Unit, onDragEnd: () -> Unit) {
    Box(
        Modifier.width(9.dp).fillMaxHeight().pointerHoverIcon(PointerIcon.Hand)
            .draggable(rememberDraggableState(onDrag), Orientation.Horizontal, onDragStopped = { onDragEnd() }),
        contentAlignment = Alignment.Center,
    ) { VerticalDivider() }
}

/** The dictionary as a card over the video, moved by its top edge. */
@Composable
internal fun BoxWithConstraintsScope.WatchFloatingPanel(startAtLeft: Boolean, content: @Composable () -> Unit) {
    val width = minOf(400.dp, maxWidth - 32.dp)
    val height = minOf(520.dp, maxHeight - 32.dp)
    var x by rememberSaveable { mutableFloatStateOf(if (startAtLeft) 0f else 1f) }
    var y by rememberSaveable { mutableFloatStateOf(.3f) }
    val roomX by rememberUpdatedState(constraints.maxWidth - with(androidx.compose.ui.platform.LocalDensity.current) { (width + 32.dp).toPx() })
    val roomY by rememberUpdatedState(constraints.maxHeight - with(androidx.compose.ui.platform.LocalDensity.current) { (height + 32.dp).toPx() })
    Surface(
        Modifier.align(androidx.compose.ui.AbsoluteAlignment.TopLeft).padding(16.dp)
            .absoluteOffset { IntOffset((x * roomX).toInt(), (y * roomY).toInt()) }.size(width, height),
        shape = MaterialTheme.shapes.large, shadowElevation = 12.dp,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column {
            ParentCoversVideo()
            Box(Modifier.fillMaxWidth().height(22.dp).pointerHoverIcon(PointerIcon.Hand).pointerInput(Unit) {
                detectDragGestures { change, delta ->
                    change.consume()
                    if (roomX > 0f) x = (x + delta.x / roomX).coerceIn(0f, 1f)
                    if (roomY > 0f) y = (y + delta.y / roomY).coerceIn(0f, 1f)
                }
            }, contentAlignment = Alignment.Center) {
                Icon(Icons.Default.DragHandle, stringResource(Res.string.watch_layout_move), Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Box(Modifier.weight(1f)) { content() }
        }
    }
}

/** Panel widths as parts of the window; each side has its own. */
internal data class WatchSides(val transcript: Float, val dictionary: Float) {
    /** Panels on both sides leave the video at least two fifths of the window. */
    fun fitted(bothSides: Boolean): WatchSides {
        if (!bothSides) return WatchSides(transcript.coerceIn(WATCH_SIDE_MIN, WATCH_SIDE_MAX), dictionary.coerceIn(WATCH_SIDE_MIN, WATCH_SIDE_MAX))
        val first = transcript.coerceIn(WATCH_SIDE_MIN, WATCH_SIDES_MAX - WATCH_SIDE_MIN)
        val second = dictionary.coerceIn(WATCH_SIDE_MIN, WATCH_SIDES_MAX - WATCH_SIDE_MIN)
        if (first + second <= WATCH_SIDES_MAX) return WatchSides(first, second)
        val left = (first * WATCH_SIDES_MAX / (first + second)).coerceIn(WATCH_SIDE_MIN, WATCH_SIDES_MAX - WATCH_SIDE_MIN)
        return WatchSides(left, WATCH_SIDES_MAX - left)
    }

    /** Changes one panel; the other keeps its width, and so limits how far this one can grow. */
    fun resized(transcriptPanel: Boolean, step: Float, bothSides: Boolean): WatchSides {
        val now = fitted(bothSides)
        val other = if (transcriptPanel) now.dictionary else now.transcript
        val width = ((if (transcriptPanel) now.transcript else now.dictionary) + step)
            .coerceIn(WATCH_SIDE_MIN, if (bothSides) WATCH_SIDES_MAX - other else WATCH_SIDE_MAX)
        return if (transcriptPanel) now.copy(transcript = width) else now.copy(dictionary = width)
    }
}

internal const val WATCH_SIDE_MIN = .15f
private const val WATCH_SIDES_MAX = .6f
internal const val WATCH_SIDE_MAX = .55f
internal const val WATCH_SIDE_DEFAULT = .34f
