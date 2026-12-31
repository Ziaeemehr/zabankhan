package com.ziaee.zabankhan.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.data.VocabEntry
import com.ziaee.zabankhan.lang.LanguageSpec
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.srs.looksLikeScript
import com.ziaee.zabankhan.speech.LiveSpeech
import com.ziaee.zabankhan.speech.RecordIcon
import com.ziaee.zabankhan.speech.tapToRecord
import com.ziaee.zabankhan.speech.ShadowPhase
import com.ziaee.zabankhan.speech.ShadowingState
import com.ziaee.zabankhan.ui.reader.LiveShadowing
import com.ziaee.zabankhan.ui.reader.ShadowingAlignment
import com.ziaee.zabankhan.ui.reader.ShadowingStatus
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

@Composable
internal fun CardShadowingRow(
    state: ShadowingState,
    live: LiveSpeech,
    lang: LanguageSpec,
    expected: String,
    onPressStart: () -> Boolean,
    onPressEnd: () -> Unit,
    onPressCancel: () -> Unit,
    onReplayMine: () -> Unit,
) {
    val recording = state.phase == ShadowPhase.Recording
    val busy = recording || state.phase == ShadowPhase.Saving
    val result = state.phase as? ShadowPhase.Result
    Column(Modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    // The sentence itself stays readable on the card above, so the frame only holds the voice and the words.
    if (busy || result != null) Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Box(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            if (result != null) ShadowingAlignment(result.alignment) else LiveShadowing(live, expected, lang)
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(
            shape = CircleShape,
            color = if (recording) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(56.dp).tapToRecord(recording, onPressStart, onPressEnd, onPressCancel)
        ) {
            Box(contentAlignment = Alignment.Center) {
                RecordIcon(recording, Modifier.size(24.dp), if (recording) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary)
            }
        }
        Box(Modifier.weight(1f)) { ShadowingStatus(state.phase, expected) }
        if (state.hasRecording) {
            IconButton(onClick = onReplayMine) {
                Icon(Icons.Default.Headphones, stringResource(Res.string.shadowing_replay_mine))
            }
        }
    }
    }
}
