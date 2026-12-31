package com.ziaee.zabankhan.ui.reader

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.launch
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import com.ziaee.zabankhan.ui.FilledTonalIconButton
import com.ziaee.zabankhan.ui.Icon
import com.ziaee.zabankhan.ui.desktopStringResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.lang.LanguageSpec
import com.ziaee.zabankhan.speech.LiveSpeech
import com.ziaee.zabankhan.speech.PaceRating
import com.ziaee.zabankhan.speech.TranscriptAligner
import com.ziaee.zabankhan.speech.WAVE_BARS
import com.ziaee.zabankhan.speech.WordResult

import com.ziaee.zabankhan.speech.RecordIcon
import com.ziaee.zabankhan.speech.tapToRecord
import com.ziaee.zabankhan.speech.ShadowPhase

import com.ziaee.zabankhan.ui.theme.ReadingPalette

private val RecordingColor = Color(0xFFC62828)
internal fun matchedColor(dark: Boolean) = if (dark) Color(0xFF81C784) else Color(0xFF2E7D32)
internal fun missedColor(dark: Boolean) = if (dark) Color(0xFFFF8A80) else Color(0xFFC62828)
@Composable internal fun themeIsDark() = MaterialTheme.colorScheme.surface.luminance() < 0.5f

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ShadowingPanel(
    state: ShadowingState,
    isPlaying: Boolean,
    palette: ReadingPalette,
    live: LiveSpeech,
    lang: LanguageSpec,
    onPlayOriginal: () -> Unit,
    onReplayMine: () -> Unit,
    onRetry: () -> Unit,
    onNext: () -> Unit,
    onPressStart: () -> Boolean,
    onPressEnd: () -> Unit,
    onPressCancel: () -> Unit
) {
    val dark = palette.background.luminance() < 0.5f
    val recording = state.phase == ShadowPhase.Recording
    val busy = recording || state.phase == ShadowPhase.Saving
    val result = state.phase as? ShadowPhase.Result
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = palette.ink.copy(alpha = 0.05f),
            contentColor = palette.ink, border = BorderStroke(1.dp, palette.ink.copy(alpha = 0.10f))) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (result != null) ShadowingAlignment(result.alignment, dark)
                // The sentence follows its own direction, even in the Persian UI.
                else CompositionLocalProvider(LocalLayoutDirection provides if (com.ziaee.zabankhan.lang.isRtlText(state.sentenceText)) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                    Text(state.sentenceText, Modifier.fillMaxWidth(), color = palette.ink, style = MaterialTheme.typography.bodyLarge)
                }
                if (busy) LiveShadowing(live, state.sentenceText, lang, wave = palette.accent, ink = palette.ink, dark = dark)
                ShadowingStatus(state.phase, state.sentenceText, palette.accent, palette.inkFaded, dark)
            }
        }
        // Media buttons keep their order in Persian too, like the playback bar: previous left, next right.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                PanelAction(Icons.Default.Refresh, stringResource(Res.string.shadowing_retry), palette, onRetry)
                PanelAction(Icons.AutoMirrored.Filled.VolumeUp, stringResource(Res.string.shadowing_play_original), palette, onPlayOriginal)
                Surface(
                    shape = CircleShape,
                    color = if (recording) RecordingColor else palette.accent.copy(alpha = if (isPlaying) 0.4f else 1f),
                    modifier = Modifier.size(72.dp).tapToRecord(recording, onPressStart, onPressEnd, onPressCancel)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        RecordIcon(recording, Modifier.size(32.dp), if (!recording && palette.accent.luminance() > 0.4f) Color(0xFF1A1A1A) else Color.White)
                    }
                }
                PanelAction(Icons.Default.Headphones, stringResource(Res.string.shadowing_replay_mine), palette, onReplayMine,
                    enabled = state.hasRecording && state.phase != ShadowPhase.Playing && !busy)
                PanelAction(Icons.AutoMirrored.Filled.ArrowForward, stringResource(Res.string.shadowing_next), palette, onNext)
            }
        }
    }
}

/** What to do now, or how the take went. */
@Composable
internal fun ShadowingStatus(phase: ShadowPhase, sentence: String, accent: Color = MaterialTheme.colorScheme.primary,
    faded: Color = MaterialTheme.colorScheme.onSurfaceVariant, dark: Boolean = themeIsDark()) {
    val pace = (phase as? ShadowPhase.Result)?.pace
    val text = when (phase) {
        ShadowPhase.Recording -> stringResource(Res.string.shadowing_listening)
        ShadowPhase.Saving -> stringResource(Res.string.shadowing_recognizing)
        is ShadowPhase.Result -> pace?.let {
            stringResource(when (it.rating) {
                PaceRating.FAST -> Res.string.shadowing_pace_fast
                PaceRating.GOOD -> Res.string.shadowing_pace_good
                PaceRating.SLOW -> Res.string.shadowing_pace_slow
            }, ((it.ratio * 10).toInt() / 10f).toString())
        } ?: return
        ShadowPhase.Recorded -> stringResource(Res.string.shadowing_replay_mine)
        is ShadowPhase.Error -> stringResource(if (phase.notHeard) Res.string.shadowing_not_heard else Res.string.shadowing_engine_failed)
        ShadowPhase.Playing -> stringResource(Res.string.speech_listen)
        ShadowPhase.Idle -> if (sentence.isEmpty()) stringResource(Res.string.shadowing_waiting_for_audio)
            else desktopStringResource(Res.string.shadowing_tap_to_speak, Res.string.shadowing_click_to_speak)
    }
    val color = when {
        phase is ShadowPhase.Error -> missedColor(dark)
        pace?.rating == PaceRating.GOOD -> matchedColor(dark)
        phase == ShadowPhase.Recording -> accent
        else -> faded
    }
    Surface(shape = MaterialTheme.shapes.large, color = color.copy(alpha = 0.12f), contentColor = color) {
        Text(text, Modifier.padding(horizontal = 14.dp, vertical = 5.dp), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
}

@Composable
private fun PanelAction(icon: ImageVector, name: String, palette: ReadingPalette, onClick: () -> Unit, enabled: Boolean = true) {
    val fade = if (enabled) 1f else 0.38f
    FilledTonalIconButton(onClick, Modifier.size(48.dp).border(1.dp, palette.accent.copy(alpha = 0.35f * fade), CircleShape), enabled,
        IconButtonDefaults.filledTonalIconButtonColors(palette.accent.copy(alpha = 0.14f), palette.accent,
            palette.accent.copy(alpha = 0.06f), palette.accent.copy(alpha = fade))) {
        Icon(icon, name)
    }
}

/** The sentence with its missed words marked. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShadowingAlignment(alignment: com.ziaee.zabankhan.speech.AlignmentResult, dark: Boolean = themeIsDark()) {
    CompositionLocalProvider(LocalLayoutDirection provides if (com.ziaee.zabankhan.lang.isRtlText(alignment.words.joinToString(" ") { it.word })) LayoutDirection.Rtl else LayoutDirection.Ltr) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            alignment.words.forEach { word ->
                Text(word.word, color = if (word.matched) matchedColor(dark) else missedColor(dark),
                    fontWeight = if (word.matched) FontWeight.Normal else FontWeight.SemiBold,
                    style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShadowingLiveWords(words: List<WordResult>, ink: Color, dark: Boolean) {
    CompositionLocalProvider(LocalLayoutDirection provides if (com.ziaee.zabankhan.lang.isRtlText(words.joinToString(" ") { it.word })) LayoutDirection.Rtl else LayoutDirection.Ltr) {
        FlowRow(Modifier.fillMaxWidth().heightIn(min = 28.dp), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
            words.forEach { Text(it.word, color = if (it.matched) matchedColor(dark) else ink, style = MaterialTheme.typography.bodyLarge) }
        }
    }
}

/** While the learner speaks: the wave of the voice and the words heard so far. Words of the sentence turn green;
 * nothing turns red yet, because the recognizer still corrects its guesses. */
@Composable
internal fun LiveShadowing(live: LiveSpeech, sentence: String, lang: LanguageSpec, modifier: Modifier = Modifier,
    wave: Color = MaterialTheme.colorScheme.primary, ink: Color = MaterialTheme.colorScheme.onSurface, dark: Boolean = themeIsDark()) {
    val text by live.text.collectAsState()
    val levels by live.levels.collectAsState()
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Canvas(Modifier.fillMaxWidth().height(56.dp)) {
            val step = size.width / WAVE_BARS
            val stroke = step * 0.55f
            repeat(WAVE_BARS) { bar ->
                // The newest sound is at the right edge; bars not filled yet are dots.
                val level = levels.getOrElse(bar - (WAVE_BARS - levels.size)) { 0f }
                val half = (size.height - stroke) / 2 * level
                val x = step * (bar + 0.5f)
                drawLine(wave.copy(alpha = 0.35f + 0.65f * level), Offset(x, center.y - half), Offset(x, center.y + half), stroke, StrokeCap.Round)
            }
        }
        // Swapped on purpose: this marks which of the heard words belong to the sentence.
        ShadowingLiveWords(remember(text, sentence, lang) { TranscriptAligner.align(text, sentence, lang).words }, ink, dark)
    }
}

internal data class ShadowingState(val sentenceText: String, val phase: ShadowPhase, val hasRecording: Boolean)

/** Host wiring for the copied inline panel; practice storage remains shared with Watch. */
@Composable
internal fun ReaderShadowingPanel(container: com.ziaee.zabankhan.app.AppContainer,
    settings: com.ziaee.zabankhan.data.AppSettings, lang: com.ziaee.zabankhan.lang.LanguageSpec,
    textId: Long, sentences: List<String>, startIndex: Int, palette: ReadingPalette, onFinished: () -> Unit) {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val tts = androidx.compose.runtime.remember { com.ziaee.zabankhan.speech.createTts() }
    val recognizer = androidx.compose.runtime.remember { com.ziaee.zabankhan.speech.createSpeechRecognizer() }
    val live = androidx.compose.runtime.remember { LiveSpeech() }
    val controller = androidx.compose.runtime.remember {
        com.ziaee.zabankhan.speech.ShadowingController(scope, recognizer, { container.database.shadowAttempts().insert(it) }, live = live)
    }
    val permission = com.ziaee.zabankhan.speech.rememberMicPermission()
    val modelReady = com.ziaee.zabankhan.ui.rememberSpeechModelCheck(container.http, lang)
    var index by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(startIndex.coerceIn(0, sentences.lastIndex.coerceAtLeast(0))) }
    val phase by controller.phase.collectAsState()
    val speaking by tts.isSpeaking.collectAsState()
    val sentence = sentences.getOrNull(index).orEmpty()
    fun play() {
        scope.launch {
            controller.preparePlayback()
            val started = kotlin.time.TimeSource.Monotonic.markNow()
            tts.setVoice(settings.ttsVoices[lang.code])
            tts.speak(sentence, lang.code, settings.speechRate,
                onError = { controller.playbackFailed() },
                onDone = { controller.played(started.elapsedNow().inWholeMilliseconds) })
        }
    }
    androidx.compose.runtime.LaunchedEffect(index) { controller.target(lang, textId, sentence); play() }
    androidx.compose.runtime.DisposableEffect(controller) { onDispose { controller.cancel(); tts.stop() } }
    ShadowingPanel(ShadowingState(sentence, phase, controller.hasRecording), speaking, palette, live, lang,
        onPlayOriginal = ::play, onReplayMine = controller::replayMine, onRetry = { controller.retry(); play() },
        onNext = { if (index < sentences.lastIndex) index++ else onFinished() },
        onPressStart = { if (!modelReady()) false else if (!permission.granted) { permission.request(); false } else controller.listen() },
        onPressEnd = controller::finishRecording, onPressCancel = controller::cancel)
}
