package com.ziaee.zabankhan.learning

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.sp
import com.ziaee.zabankhan.lang.LanguageSpec
import com.ziaee.zabankhan.lang.foldWithOffsets
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.speech.SoundClips
import com.ziaee.zabankhan.speech.createSoundClips
import com.ziaee.zabankhan.ui.contentStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import org.jetbrains.compose.resources.stringResource

/** Letters, digits and word joiners as the dictation check sees them; every other run is one space. */
private fun typingKeys(text: String, language: LanguageSpec): List<Pair<Char, Int>> {
    val folded = foldWithOffsets(text, language)
    return buildList {
        folded.text.forEachIndexed { index, char ->
            val offset = folded.originalOffsets[index]
            val joiner = (char == '\'' || char == '-') && lastOrNull()?.first?.isLetter() == true &&
                folded.text.getOrNull(index + 1)?.isLetter() != false
            when {
                char.isLetterOrDigit() || joiner -> add(char to offset)
                isNotEmpty() && last().first != ' ' -> add(' ' to offset)
            }
        }
    }
}

/**
 * Positions in [typed] that are wrong so far. The rest of [sentence] may still be missing.
 * A left-out letter or word has no position of its own, so the letter typed after it is marked.
 */
internal fun typingMistakes(typed: String, sentence: String, language: LanguageSpec): Set<Int> {
    if (matchesDictation(typed, sentence, language)) return emptySet()
    val entered = typingKeys(typed, language)
    val expected = typingKeys("$sentence ", language)
    val costs = Array(expected.size + 1) { IntArray(entered.size + 1) }
    for (i in expected.size downTo 0) for (j in entered.size - 1 downTo 0) {
        costs[i][j] = when {
            i == expected.size -> entered.size - j
            expected[i].first == entered[j].first -> costs[i + 1][j + 1]
            else -> 1 + minOf(costs[i + 1][j + 1], costs[i][j + 1], costs[i + 1][j])
        }
    }
    return buildSet {
        var i = 0
        var j = 0
        while (j < entered.size) {
            if (i < expected.size && expected[i].first == entered[j].first) { i++; j++; continue }
            // A red space cannot be seen, so its word's last letter shows the mistake.
            add(entered[if (entered[j].first == ' ' && j > 0) j - 1 else j].second)
            when {
                i < expected.size && costs[i][j] == 1 + costs[i + 1][j + 1] -> { i++; j++ }
                costs[i][j] == 1 + costs[i][j + 1] -> j++
                else -> i++
            }
        }
    }
}

private val keySounds = listOf("key-1", "key-2", "key-3", "key-space")

@Composable
private fun rememberKeySounds(enabled: Boolean): SoundClips? {
    var clips by remember { mutableStateOf<SoundClips?>(null) }
    LaunchedEffect(enabled) {
        if (!enabled) return@LaunchedEffect
        val loaded = try {
            createSoundClips(keySounds.map { lessonSoundPath(it) })
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return@LaunchedEffect // Typing works without its sound.
        }
        try {
            clips = loaded
            awaitCancellation()
        } finally {
            clips = null
            loaded.release()
        }
    }
    return clips
}

/** Types [sentence] from hearing: each key sounds like a typewriter and a wrong letter turns red at once. */
@Composable
internal fun TypewriterField(
    value: String,
    onValueChange: (String) -> Unit,
    sentence: String,
    language: LanguageSpec,
    direction: TextDirection,
    enabled: Boolean,
    sound: Boolean,
    modifier: Modifier = Modifier,
) {
    val clips = rememberKeySounds(sound && enabled)
    val mistakes = remember(value, sentence, language) { typingMistakes(value, sentence, language) }
    val red = MaterialTheme.colorScheme.error
    val ink = MaterialTheme.colorScheme.onSurface
    OutlinedTextField(
        value = value,
        onValueChange = { input ->
            val next = input.replace("\n", "")
            if (next != value) {
                val deleted = next.length < value.length
                val space = !deleted && next.endsWith(' ')
                clips?.play(if (space) keySounds.lastIndex else (0 until keySounds.lastIndex).random(), if (deleted) .4f else .8f)
                onValueChange(next)
            }
        },
        enabled = enabled,
        minLines = 2,
        label = { Text(stringResource(Res.string.learn_lesson_dictation_answer)) },
        placeholder = { Text(stringResource(Res.string.learn_lesson_dictation_hint)) },
        textStyle = contentStyle(sentence).copy(
            textDirection = direction, fontFamily = FontFamily.Monospace, fontSize = 20.sp, lineHeight = 30.sp,
        ),
        colors = OutlinedTextFieldDefaults.colors(disabledTextColor = ink),
        visualTransformation = { text ->
            TransformedText(
                AnnotatedString(
                    text.text,
                    mistakes.filter { it < text.length }.map {
                        AnnotatedString.Range(SpanStyle(color = red, textDecoration = TextDecoration.Underline), it, it + 1)
                    },
                ),
                OffsetMapping.Identity,
            )
        },
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done),
        modifier = modifier.fillMaxWidth(),
    )
}
