package com.ziaee.zabankhan.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.data.VocabEntry
import com.ziaee.zabankhan.data.AppSettings
import com.ziaee.zabankhan.assistant.AssistantFeedbackPanel
import com.ziaee.zabankhan.assistant.FeedbackKind
import com.ziaee.zabankhan.assistant.buildFeedbackSystemPrompt
import com.ziaee.zabankhan.assistant.buildSpeechFeedbackUser
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.srs.looksLikeScript
import com.ziaee.zabankhan.speech.holdToRecord
import com.ziaee.zabankhan.speech.ShadowPhase
import com.ziaee.zabankhan.speech.ShadowingState
import kotlin.math.roundToInt
import com.ziaee.zabankhan.ui.IconButton
import com.ziaee.zabankhan.ui.Icon

internal fun flashcardShadowText(entry: VocabEntry): String? =
    flashcardSentenceAudioText(entry)?.takeIf { sentence ->
        Languages.byCode(entry.lang)?.let { looksLikeScript(sentence, it.script) } == true
    } ?: flashcardWordAudioText(entry)

internal data class CardPronunciationStats(val matched: Int = 0, val total: Int = 0) {
    val accuracy: Int? get() = if (total == 0) null else (matched * 100f / total).roundToInt()
    fun after(matched: Int, total: Int) = CardPronunciationStats(this.matched + matched, this.total + total)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CardShadowingRow(
    state: ShadowingState,
    onPressStart: () -> Boolean,
    onPressEnd: () -> Unit,
    onPressCancel: () -> Unit,
    onReplayMine: () -> Unit,
    direction: LayoutDirection = LayoutDirection.Ltr,
    expected: String? = null,
    languageName: String = "",
    languageCode: String = "",
    meaningLang: String = "",
    settings: AppSettings? = null,
) {
    val matchedColor = Color(0xFF2E7D32)
    val missedColor = Color(0xFFC62828)
    Column(Modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(
            shape = CircleShape,
            color = if (state.phase == ShadowPhase.Recording) missedColor else MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(56.dp).holdToRecord(state.phase == ShadowPhase.Recording, onPressStart, onPressEnd, onPressCancel)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Mic, desktopStringResource(Res.string.shadowing_hold_to_speak, Res.string.shadowing_click_to_speak), tint = Color.White, modifier = Modifier.size(24.dp))
            }
        }
        Column(Modifier.weight(1f)) {
            val result = state.phase as? ShadowPhase.Result
            if (result != null) {
                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        result.alignment.words.forEach { word ->
                            Text(word.word, color = if (word.matched) matchedColor else missedColor,
                                style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            val status = when (val phase = state.phase) {
                ShadowPhase.Idle -> desktopStringResource(Res.string.shadowing_hold_to_speak, Res.string.shadowing_click_to_speak)
                ShadowPhase.Playing -> stringResource(Res.string.shadowing_waiting_for_audio)
                ShadowPhase.Recording -> stringResource(Res.string.shadowing_listening)
                ShadowPhase.Saving -> stringResource(Res.string.shadowing_recognizing)
                ShadowPhase.Recorded -> stringResource(Res.string.shadowing_replay_mine)
                is ShadowPhase.Result -> stringResource(Res.string.shadowing_score, phase.alignment.matched, phase.alignment.total)
                is ShadowPhase.Error -> stringResource(
                    if (phase.notHeard) Res.string.shadowing_not_heard else Res.string.shadowing_engine_failed)
            }
            Text(status, style = MaterialTheme.typography.labelMedium)
        }
        if (state.hasRecording) {
            IconButton(onClick = onReplayMine) {
                Icon(Icons.Default.Headphones, stringResource(Res.string.shadowing_replay_mine))
            }
        }
    }
    val result = state.phase as? ShadowPhase.Result
    if (result != null && result.heard.isNotBlank() && expected != null && settings != null) {
        AssistantFeedbackPanel(
            system = buildFeedbackSystemPrompt(FeedbackKind.SPEECH, languageName, meaningLang),
            user = buildSpeechFeedbackUser(expected, result.heard), languageCode = languageCode, settings = settings,
            buttonLabel = stringResource(com.ziaee.zabankhan.resources.Res.string.assistant_feedback_speech_button),
        )
    }
    }
}
