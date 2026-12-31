package com.ziaee.zabankhan.watch

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.app.AppContainer
import com.ziaee.zabankhan.lang.LanguageSpec
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.speech.*
import com.ziaee.zabankhan.ui.reader.LiveShadowing
import com.ziaee.zabankhan.ui.reader.ShadowingStatus
import com.ziaee.zabankhan.ui.reader.matchedColor
import com.ziaee.zabankhan.ui.reader.missedColor
import com.ziaee.zabankhan.ui.reader.themeIsDark
import com.ziaee.zabankhan.ui.EditorialActionMenu
import com.ziaee.zabankhan.ui.rememberSpeechModelCheck
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import com.ziaee.zabankhan.ui.FilledTonalIconButton
import com.ziaee.zabankhan.ui.Icon
import com.ziaee.zabankhan.ui.SectionTour
import com.ziaee.zabankhan.ui.TourSection
import com.ziaee.zabankhan.ui.TourTarget
import com.ziaee.zabankhan.ui.tourTarget

/** Video shadowing view: sentence card, live wave or result, and a fixed control bar. [replay] plays one sentence of the video.
 * The sentence content also gets the colors of its words after a take. */
@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun ShadowStage(
    container: AppContainer, lang: LanguageSpec, textId: Long?, sentences: List<String>, index: Int, onIndexChange: (Int) -> Unit,
    replay: suspend (Int) -> Long, rate: Float, onRateChange: (Float) -> Unit,
    translationOn: Boolean, onTranslationToggle: () -> Unit,
    pauseOriginal: () -> Unit, onDictation: () -> Unit, sentenceContent: @Composable (String, List<Pair<IntRange, Color>>) -> Unit, translation: @Composable (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val recognizer = remember { createSpeechRecognizer() }
    val live = remember { LiveSpeech() }
    val controller = remember { ShadowingController(scope, recognizer, { container.database.shadowAttempts().insert(it) }, live = live) }
    val phase by controller.phase.collectAsState()
    val permission = rememberMicPermission()
    val modelReady = rememberSpeechModelCheck(container.http, lang)
    var replayJob by remember { mutableStateOf<Job?>(null) }
    var repeats by remember { mutableIntStateOf(1) }
    var speedMenu by remember { mutableStateOf(false) }
    var repeatMenu by remember { mutableStateOf(false) }
    val sentence = sentences.getOrNull(index).orEmpty()
    val busy = phase == ShadowPhase.Recording || phase == ShadowPhase.Saving
    fun startRecording(): Boolean {
        if (controller.phase.value == ShadowPhase.Playing || busy) return false
        pauseOriginal()
        if (!modelReady()) return false
        if (permission.granted) return controller.listen()
        permission.request()
        return false
    }
    fun playOriginal() {
        val previous = replayJob
        replayJob = scope.launch {
            previous?.cancelAndJoin() // it pauses the video when it ends
            controller.preparePlayback()
            try {
                var duration = 0L
                for (i in 0 until repeats) { duration = replay(index); if (duration < 0) break }
                if (duration < 0) controller.playbackFailed() else controller.played(duration)
            } catch (c: CancellationException) { throw c } catch (_: Exception) { controller.playbackFailed() }
        }
    }
    var playOnArrival by remember { mutableStateOf(false) }
    fun moveTo(next: Int) { playOnArrival = true; onIndexChange(next) }
    val scroll = rememberScrollState()
    LaunchedEffect(index, lang, textId) {
        replayJob?.cancel(); controller.target(lang, textId, sentence)
        if (playOnArrival) { playOnArrival = false; playOriginal() }
    }
    LaunchedEffect(index, busy) { scroll.animateScrollTo(0) }
    val dark = themeIsDark()
    val wordColors = remember(phase, sentence, dark) {
        (phase as? ShadowPhase.Result)?.alignment?.rangesIn(sentence).orEmpty().map { (range, matched) -> range to if (matched) matchedColor(dark) else missedColor(dark) }
    }
    DisposableEffect(Unit) { onDispose { replayJob?.cancel(); controller.cancel() } }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_PAUSE) {
        replayJob?.cancel(); controller.cancel()
    }
    SectionTour(TourSection.SHADOW, ready = phase == ShadowPhase.Idle && sentence.isNotBlank())
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(Res.string.shadow_counter, index + 1, sentences.size), Modifier.weight(1f), style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        FilterChip(selected = translationOn, onClick = onTranslationToggle, label = { Text(stringResource(Res.string.watch_toolbar_translate)) },
                            leadingIcon = { Icon(Icons.Default.Translate, null, Modifier.size(18.dp)) })
                    }
                    sentenceContent(sentence, wordColors)
                    if (!busy) translation(sentence) // the live words need its place
                }
            }
        }
        // Outside the scrolling part, so the wave and the result are always in view.
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (busy) LiveShadowing(live, sentence, lang)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f, fill = false)) { ShadowingStatus(phase, sentence) }
                if (phase is ShadowPhase.Result || phase is ShadowPhase.Error || phase == ShadowPhase.Recorded) FilledTonalIconButton(onClick = controller::retry) {
                    Icon(Icons.Default.Refresh, stringResource(Res.string.shadowing_retry))
                }
            }
        }
        Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 2.dp, shape = MaterialTheme.shapes.large.copy(bottomStart = CornerSize(0), bottomEnd = CornerSize(0))) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // Media buttons keep their order in Persian too, like the playback bar: previous left, next right.
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                        FilledTonalIconButton(onClick = { if (index > 0) moveTo(index - 1) }, enabled = index > 0 && !busy, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Default.SkipPrevious, stringResource(Res.string.watch_shadow_previous)) }
                        FilledTonalIconButton(onClick = {
                            if (phase == ShadowPhase.Playing) { replayJob?.cancel(); pauseOriginal(); controller.cancel() } else playOriginal()
                        }, enabled = !busy, modifier = Modifier.tourTarget(TourTarget.LISTEN).size(56.dp)) {
                            Icon(if (phase == ShadowPhase.Playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                                stringResource(if (phase == ShadowPhase.Playing) Res.string.watch_pause else Res.string.watch_play), Modifier.size(30.dp))
                        }
                        val recording = phase == ShadowPhase.Recording
                        Surface(
                            modifier = Modifier.tourTarget(TourTarget.RECORD).size(64.dp).tapToRecord(recording, ::startRecording, controller::finishRecording, controller::cancel),
                            shape = CircleShape,
                            color = if (recording) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                RecordIcon(recording, Modifier.size(32.dp))
                            }
                        }
                        FilledTonalIconButton(onClick = { pauseOriginal(); controller.replayMine() },
                            enabled = controller.hasRecording && !busy && phase != ShadowPhase.Playing, modifier = Modifier.tourTarget(TourTarget.COMPARE).size(48.dp)) {
                            Icon(Icons.Default.Headphones, stringResource(Res.string.shadowing_replay_mine))
                        }
                        FilledTonalIconButton(onClick = { if (index < sentences.lastIndex) moveTo(index + 1) }, enabled = index < sentences.lastIndex && !busy, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Default.SkipNext, stringResource(Res.string.speech_next)) }
                    }
                }
                Row(Modifier.fillMaxWidth().tourTarget(TourTarget.OPTIONS), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) {
                        OutlinedButton(onClick = { speedMenu = true }, enabled = !busy, modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 8.dp)) {
                            Icon(Icons.Default.Speed, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("${rate}×", maxLines = 1) }
                        EditorialActionMenu(speedMenu, onDismissRequest = { speedMenu = false }) {
                            listOf(.5f, .75f, 1f).forEach { s ->
                                DropdownMenuItem(
                                    text = { Text("$s×") },
                                    leadingIcon = { if (rate == s) Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary) },
                                    onClick = { onRateChange(s); speedMenu = false },
                                )
                            }
                        }
                    }
                    Box(Modifier.weight(1f)) {
                        OutlinedButton(onClick = { repeatMenu = true }, enabled = !busy, modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 8.dp)) {
                            Icon(Icons.Default.Repeat, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("${repeats}×", maxLines = 1) }
                        EditorialActionMenu(repeatMenu, onDismissRequest = { repeatMenu = false }) {
                            listOf(1, 2, 3, 5).forEach { n ->
                                DropdownMenuItem(
                                    text = { Text("$n×") },
                                    leadingIcon = { if (repeats == n) Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary) },
                                    onClick = { repeats = n; repeatMenu = false },
                                )
                            }
                        }
                    }
                    OutlinedButton(onClick = { replayJob?.cancel(); pauseOriginal(); controller.cancel(); onDictation() }, Modifier.weight(1f), enabled = !busy && sentence.isNotBlank(),
                        contentPadding = PaddingValues(horizontal = 8.dp)) {
                        Icon(Icons.Default.Keyboard, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text(stringResource(Res.string.dictation_title), maxLines = 1)
                    }
                }
            }
        }
    }
}
