package com.ziaee.zabankhan.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.composed
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.ui.reader.formatReaderNumber
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** The parts of the screens that a tour points at. */
internal enum class TourTarget {
    NEXT, EXPLORE, TABS, TEXT, PLAYBACK, SUBTITLE, TRANSLATE, SENTENCES, PRACTICE,
    LISTEN, RECORD, COMPARE, OPTIONS, CARD, ANSWERS, BOXES, PRONOUNCE,
    AUTO_BACKUP, BACKUP_FILE, GOOGLE, SYNC, UNLOCK_LESSONS, LESSON_TEXT, HELP,
}

internal open class TourNote(val title: StringResource, val text: StringResource, val desktopText: StringResource = text)

internal class TourStep(val target: TourTarget, title: StringResource, text: StringResource, desktopText: StringResource = text) : TourNote(title, text, desktopText)

internal enum class TourSection(val title: StringResource, val steps: List<TourStep>) {
    HOME(Res.string.tour_home, listOf(
        TourStep(TourTarget.NEXT, Res.string.tour_home_next_title, Res.string.tour_home_next_text),
        TourStep(TourTarget.EXPLORE, Res.string.tour_home_explore_title, Res.string.tour_home_explore_text),
        TourStep(TourTarget.TABS, Res.string.tour_home_tabs_title, Res.string.tour_home_tabs_text),
        TourStep(TourTarget.HELP, Res.string.tour_home_help_title, Res.string.tour_home_help_text),
    )),
    LESSONS(Res.string.tour_lessons, listOf(
        TourStep(TourTarget.UNLOCK_LESSONS, Res.string.tour_lessons_unlock_title, Res.string.tour_lessons_unlock_text),
    )),
    LESSON(Res.string.tour_lesson, listOf(
        TourStep(TourTarget.LESSON_TEXT, Res.string.tour_lesson_text_title, Res.string.tour_lesson_text_text),
    )),
    READER(Res.string.tour_reader, listOf(
        TourStep(TourTarget.TEXT, Res.string.tour_reader_word_title, Res.string.tour_reader_word_text),
        TourStep(TourTarget.PLAYBACK, Res.string.tour_reader_playback_title, Res.string.tour_reader_playback_text),
    )),
    VIDEO(Res.string.tour_video, listOf(
        TourStep(TourTarget.SUBTITLE, Res.string.tour_video_subtitle_title, Res.string.tour_video_subtitle_text),
        TourStep(TourTarget.TRANSLATE, Res.string.tour_video_translate_title, Res.string.tour_video_translate_text),
        TourStep(TourTarget.SENTENCES, Res.string.tour_video_sentences_title, Res.string.tour_video_sentences_text),
        TourStep(TourTarget.PRACTICE, Res.string.tour_video_practice_title, Res.string.tour_video_practice_text),
    )),
    SHADOW(Res.string.tour_shadow, listOf(
        TourStep(TourTarget.LISTEN, Res.string.tour_shadow_listen_title, Res.string.tour_shadow_listen_text),
        TourStep(TourTarget.RECORD, Res.string.tour_shadow_record_title, Res.string.tour_shadow_record_text, Res.string.tour_shadow_record_text_desktop),
        TourStep(TourTarget.COMPARE, Res.string.tour_shadow_compare_title, Res.string.tour_shadow_compare_text),
        TourStep(TourTarget.OPTIONS, Res.string.tour_shadow_options_title, Res.string.tour_shadow_options_text),
    )),
    CARDS(Res.string.tour_cards, listOf(
        TourStep(TourTarget.CARD, Res.string.tour_cards_recall_title, Res.string.tour_cards_recall_text),
        TourStep(TourTarget.ANSWERS, Res.string.tour_cards_answer_title, Res.string.tour_cards_answer_text),
        TourStep(TourTarget.BOXES, Res.string.tour_cards_boxes_title, Res.string.tour_cards_boxes_text),
        TourStep(TourTarget.PRONOUNCE, Res.string.tour_cards_speak_title, Res.string.tour_cards_speak_text),
    )),
    BACKUP(Res.string.tour_backup, listOf(
        TourStep(TourTarget.AUTO_BACKUP, Res.string.tour_backup_auto_title, Res.string.tour_backup_auto_text),
        TourStep(TourTarget.BACKUP_FILE, Res.string.tour_backup_file_title, Res.string.tour_backup_file_text),
        TourStep(TourTarget.GOOGLE, Res.string.tour_backup_google_title, Res.string.tour_backup_google_text),
        TourStep(TourTarget.SYNC, Res.string.tour_backup_sync_title, Res.string.tour_backup_sync_text),
    )),
}

internal class TourState(val prefs: StartPrefs) {
    private class Place(val owner: Any, val bounds: Rect, val whole: Boolean)
    internal class Run(val section: TourSection, val steps: List<TourStep>, val onEnd: () -> Unit)

    private val places = mutableStateMapOf<TourTarget, Place>()
    var run by mutableStateOf<Run?>(null)
        private set
    var index by mutableIntStateOf(0)
        private set
    val active get() = run != null

    fun place(target: TourTarget, owner: Any, bounds: Rect, whole: Boolean) { places[target] = Place(owner, bounds, whole) }

    /** During a transition the next owner of [target] may already have reported its place. */
    fun leave(target: TourTarget, owner: Any) { if (places[target]?.owner === owner) places.remove(target) }

    fun bounds(target: TourTarget): Rect? = places[target]?.bounds?.takeIf { it.width > 0 && it.height > 0 }
    fun wholeInView(target: TourTarget) = bounds(target) != null && places[target]?.whole == true

    /** Parts that this screen does not have now are left out, except those it can bring into view. */
    fun start(section: TourSection, reachable: Set<TourTarget>, onEnd: () -> Unit): Boolean {
        val steps = section.steps.filter { it.target in reachable || bounds(it.target) != null }
        if (run != null || steps.isEmpty()) return false
        index = 0
        run = Run(section, steps, onEnd)
        return true
    }

    fun next(): Boolean {
        if (index >= (run?.steps?.lastIndex ?: 0)) return false
        index++
        return true
    }

    fun stop() { run = null }
}

internal val LocalTour = staticCompositionLocalOf<TourState?> { null }

/** Marks what a tour points at. [maxHeight] keeps a tall area, such as a text, from filling the whole screen. */
internal fun Modifier.tourTarget(target: TourTarget, enabled: Boolean = true, maxHeight: Dp = Dp.Unspecified): Modifier = composed {
    val tour = LocalTour.current
    if (tour == null || !enabled) return@composed Modifier
    val owner = remember { Any() }
    val limit = with(LocalDensity.current) { if (maxHeight == Dp.Unspecified) Float.MAX_VALUE else maxHeight.toPx() }
    DisposableEffect(tour, target) { onDispose { tour.leave(target, owner) } }
    Modifier.onGloballyPositioned { place ->
        val seen = place.boundsInRoot()
        tour.place(target, owner, seen.copy(bottom = minOf(seen.bottom, seen.top + limit)), seen.height >= place.size.height - 1)
    }
}

/**
 * Opens the tour of [section] on the first visit, once the screen is [ready]. [onStart] must silence whatever plays;
 * [onStep] can bring one of the [reachable] parts into view.
 */
@Composable
internal fun SectionTour(
    section: TourSection, ready: Boolean, reachable: Set<TourTarget> = emptySet(),
    onStart: () -> Unit = {}, onStep: suspend (TourTarget) -> Unit = {}, onEnd: () -> Unit = {},
) {
    val tour = LocalTour.current ?: return
    val start by tour.prefs.state.collectAsState(null)
    val due = ready && start?.tourDue(section) == true
    val begin by rememberUpdatedState(onStart)
    val step by rememberUpdatedState(onStep)
    val end by rememberUpdatedState(onEnd)
    LaunchedEffect(tour, section, due) {
        if (due) {
            delay(600) // The screen slides in first, so the parts are at their final places.
            if (tour.start(section, reachable) { end() }) begin()
        }
    }
    val current = tour.run?.takeIf { it.section == section }?.steps?.getOrNull(tour.index)
    LaunchedEffect(current) { current?.let { step(it.target) } }
    DisposableEffect(tour, section) { onDispose { if (tour.run?.section == section) tour.stop() } }
}

/** Holds the balloons above everything else, the navigation bar included. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun TourHost(prefs: StartPrefs, content: @Composable () -> Unit) {
    val tour = remember(prefs) { TourState(prefs) }
    val scope = rememberCoroutineScope()
    val desktop = LocalDesktopLayout.current
    fun finish() {
        val run = tour.run ?: return
        tour.stop()
        run.onEnd()
        scope.launch { prefs.finishTour(run.section) }
    }
    fun next() { if (!tour.next()) finish() }
    var origin by remember { mutableStateOf(Offset.Zero) }
    CompositionLocalProvider(LocalTour provides tour) {
        Box(
            Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInRoot() }
                // On a computer the open screen has shortcuts of its own, which must rest during the tour.
                .onPreviewKeyEvent { event ->
                    if (!desktop || !tour.active) return@onPreviewKeyEvent false
                    if (event.type == KeyEventType.KeyDown) when (event.key) {
                        Key.Escape -> finish()
                        Key.Enter, Key.NumPadEnter, Key.Spacebar -> next()
                    }
                    true
                },
        ) {
            Box(if (tour.active) Modifier.fillMaxSize().clearAndSetSemantics {} else Modifier.fillMaxSize()) { content() }
            tour.run?.let { run ->
                BackHandler { finish() }
                CoversVideo()
                val step = run.steps[tour.index.coerceAtMost(run.steps.lastIndex)]
                TourOverlay(step, tour.index, run.steps.size, run.section != TourSection.HOME, tour.bounds(step.target)?.translate(-origin), ::finish, ::next)
            }
        }
    }
}

@Composable
private fun TourOverlay(step: TourStep, index: Int, count: Int, tellWhereAgain: Boolean, target: Rect?, skip: () -> Unit, next: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val gap = with(density) { 6.dp.toPx() }
    val hole = target?.inflate(gap)
    val insets = WindowInsets.safeDrawing
    Canvas(Modifier.fillMaxSize().pointerInput(Unit) {
        awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } }
    }) {
        val corner = CornerRadius(14.dp.toPx())
        drawPath(Path().apply {
            fillType = PathFillType.EvenOdd
            addRect(Rect(0f, 0f, size.width, size.height))
            hole?.let { addRoundRect(RoundRect(it, corner)) }
        }, Color.Black.copy(alpha = .62f))
        hole?.let { drawRoundRect(Color.White, it.topLeft, it.size, corner, style = Stroke(2.dp.toPx())) }
    }
    Layout({
        Surface(Modifier.widthIn(max = 380.dp), shape = RoundedCornerShape(18.dp), color = colors.surface, contentColor = colors.onSurface, shadowElevation = 6.dp) {
            Column(Modifier.padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 6.dp)) {
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                    .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(step.title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(desktopStringResource(step.text, step.desktopText), style = MaterialTheme.typography.bodyMedium)
                    // Home shows the place itself; its tour does not open by itself in the compact view.
                    if (tellWhereAgain && index == count - 1) Text(stringResource(Res.string.tour_again), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    val last = index == count - 1
                    if (!last) TextButton(skip, contentPadding = PaddingValues(horizontal = 8.dp)) { Text(stringResource(Res.string.tour_skip)) }
                    Text(if (count == 1) "" else stringResource(Res.string.tour_count, formatReaderNumber(index + 1), formatReaderNumber(count)), Modifier.weight(1f).padding(horizontal = 8.dp),
                        style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                    Button(next) { Text(stringResource(if (last) Res.string.tour_done else Res.string.tour_next)) }
                }
            }
        }
        Box(Modifier.size(18.dp).rotate(45f).background(colors.surface))
    }, Modifier.fillMaxSize()) { measurables, constraints ->
        layout(constraints.maxWidth, constraints.maxHeight) {
            val margin = 12.dp.roundToPx()
            val distance = 14.dp.roundToPx()
            val top = insets.getTop(this) + margin
            val bottom = constraints.maxHeight - insets.getBottom(this) - margin
            val above = hole != null && hole.top - top > bottom - hole.bottom
            val room = when {
                hole == null -> bottom - top
                above -> hole.top.toInt() - distance - top
                else -> bottom - hole.bottom.toInt() - distance
            }.coerceAtLeast(200.dp.roundToPx()).coerceAtMost(maxOf(0, bottom - top))
            val balloon = measurables[0].measure(constraints.copy(minWidth = 0, minHeight = 0, maxWidth = constraints.maxWidth - 2 * margin, maxHeight = room))
            val middle = hole?.center?.x?.toInt() ?: (constraints.maxWidth / 2)
            val x = (middle - balloon.width / 2).coerceIn(margin, maxOf(margin, constraints.maxWidth - margin - balloon.width))
            val y = when {
                hole == null -> (constraints.maxHeight - balloon.height) / 2
                above -> hole.top.toInt() - distance - balloon.height
                else -> hole.bottom.toInt() + distance
            }.coerceIn(top, maxOf(top, bottom - balloon.height))
            val tip = measurables[1].measure(constraints.copy(minWidth = 0, minHeight = 0))
            if (hole != null) {
                val inset = 20.dp.roundToPx()
                tip.place((middle - tip.width / 2).coerceIn(x + inset, maxOf(x + inset, x + balloon.width - inset - tip.width)),
                    if (above) y + balloon.height - tip.height / 2 - 1 else y - tip.height / 2 + 1)
            }
            balloon.place(x, y)
        }
    }
}
