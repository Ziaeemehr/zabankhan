package com.ziaee.zabankhan.learning

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.sp
import com.ziaee.zabankhan.lang.LanguageSpec
import com.ziaee.zabankhan.lang.foldWithOffsets
import com.ziaee.zabankhan.lang.normalizeForMatch
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.speech.SoundClips
import com.ziaee.zabankhan.speech.createSoundClips
import com.ziaee.zabankhan.ui.contentStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withContext
import kotlin.random.Random
import org.jetbrains.compose.resources.stringResource

private class TypingKey(val char: Char, val offset: Int, val end: Int, val written: String? = null, val optional: Boolean = false, val upper: Boolean = false) {
    /** Where the comma after this letter is, or null. */
    var comma: Int? = null
}

internal fun dictationInputLimit(sentence: String): Int = maxOf(300, sentence.length)

/** Positions in the typed text: [wrong] letters, right letters with a missing or different accent, and right words with a missing or extra comma. */
internal data class TypingMarks(val wrong: Set<Int>, val accents: Set<Int>, val commas: Set<Int> = emptySet())

private fun LanguageSpec.dictationLanguage(): LanguageSpec {
    if (matchDistinctAccents.isEmpty()) return this
    val relaxed = copy(matchDistinctAccents = "")
    // Keep distinct letters such as ñ and й while relaxing vowel accents for dictation only.
    val distinctLetters = matchDistinctAccents.filter { letter ->
        normalizeForMatch(letter.toString(), relaxed).singleOrNull()?.let { it !in "aeiouy" } ?: true
    }
    return if (distinctLetters == matchDistinctAccents) this else copy(matchDistinctAccents = distinctLetters)
}

/** An apostrophe inside a word is part of its spelling. A hyphen there can match a word boundary or be omitted. Other punctuation separates words. */
private fun typingKeys(text: String, language: LanguageSpec): List<TypingKey> {
    val folded = foldWithOffsets(text, language)
    fun written(index: Int): String? {
        val start = folded.originalOffsets[index]
        // One letter written as two (œ, ß) has no accent to miss.
        if (folded.originalOffsets.getOrNull(index - 1) == start || folded.originalOffsets.getOrNull(index + 1) == start) return null
        return normalizeLearningNfc(text.substring(start, folded.originalEndOffsets[index])).lowercase()
    }
    return buildList {
        folded.text.forEachIndexed { index, char ->
            val offset = folded.originalOffsets[index]
            if (char == ',' || char == '،') lastOrNull { it.char.isLetterOrDigit() }?.comma = offset
            val end = folded.originalEndOffsets[index]
            val next = folded.text.getOrNull(index + 1)
            val joins = lastOrNull()?.char?.isLetter() == true && next?.isLetter() != false
            when {
                char.isLetterOrDigit() -> add(TypingKey(char, offset, end, written(index), upper = text[offset].isUpperCase()))
                // At the end of the text it may be a closing quote as well.
                joins && char == '\'' -> add(TypingKey(char, offset, end, optional = next == null))
                joins && char in "-‐‑" -> add(TypingKey(' ', offset, end, optional = true))
                isNotEmpty() && last().char != ' ' -> add(TypingKey(' ', offset, end))
            }
        }
    }
}

private data class TypingAlignment(val costs: Array<IntArray>, val entered: List<TypingKey>, val expected: List<TypingKey>) {
    fun walk(
        matched: (TypingKey, TypingKey) -> Unit,
        wrong: (Int) -> Unit = {},
    ) {
        var i = 0
        var j = 0
        while (j < entered.size) {
            val left = entered[j]
            val right = expected.getOrNull(i)
            val cost = costs[i][j]
            when {
                right?.char == left.char && cost == costs[i + 1][j + 1] -> {
                    matched(left, right)
                    i++; j++
                }
                left.optional && cost == costs[i][j + 1] -> j++
                right?.optional == true && cost == costs[i + 1][j] -> i++
                else -> {
                    // A red space cannot be seen, so its word's last letter shows the mistake.
                    wrong(entered[if (left.char == ' ' && j > 0) j - 1 else j].offset)
                    when {
                        right != null && cost == 1 + costs[i + 1][j + 1] -> { i++; j++ }
                        cost == 1 + costs[i][j + 1] -> j++
                        else -> i++
                    }
                }
            }
        }
    }
}

private fun alignTyping(typed: String, sentence: String, language: LanguageSpec, complete: Boolean): TypingAlignment {
    val matching = language.dictationLanguage()
    fun List<TypingKey>.withoutTrailingSpace() = if (lastOrNull()?.char == ' ') dropLast(1) else this
    val entered = typingKeys(typed.take(dictationInputLimit(sentence)), matching).let { if (complete) it.withoutTrailingSpace() else it }
    val expected = if (complete) typingKeys(sentence, matching).withoutTrailingSpace() else typingKeys("$sentence ", matching)
    val costs = Array(expected.size + 1) { IntArray(entered.size + 1) }
    for (i in expected.size downTo 0) for (j in entered.size downTo 0) {
        val right = expected.getOrNull(i)
        val left = entered.getOrNull(j)
        costs[i][j] = when {
            left == null -> if (!complete || right == null) 0 else costs[i + 1][j] + if (right.optional) 0 else 1
            right == null -> costs[i][j + 1] + if (left.optional) 0 else 1
            else -> minOf(
                costs[i + 1][j + 1] + if (left.char == right.char) 0 else 1,
                costs[i + 1][j] + if (right.optional) 0 else 1,
                costs[i][j + 1] + if (left.optional) 0 else 1,
            )
        }
    }
    return TypingAlignment(costs, entered, expected)
}

/** Marks the typed prefix. The rest of the sentence may still be missing. With [strictCase] a small letter for a capital is wrong. */
internal fun typingMarks(typed: String, sentence: String, language: LanguageSpec, strictCase: Boolean = false): TypingMarks {
    val wrong = mutableSetOf<Int>()
    val accents = mutableSetOf<Int>()
    val commas = mutableSetOf<Int>()
    val alignment = alignTyping(typed, sentence, language, complete = false)
    alignment.walk(
        matched = { entered, expected ->
            if (strictCase && entered.upper != expected.upper) wrong += entered.offset
            if (entered.written != null && expected.written != null && entered.written != expected.written) accents += entered.offset
            // The comma of the word that is being typed can still come.
            if ((entered.comma == null) != (expected.comma == null) && entered !== alignment.entered.last()) {
                var start = entered.offset
                while (start > 0 && typed[start - 1].isLetterOrDigit()) start--
                commas += start..entered.offset
                entered.comma?.let { commas += it }
            }
        },
        wrong = { wrong += it },
    )
    return TypingMarks(wrong, accents, commas)
}

/** Accents count only with [strictAccents], capital letters only with [strictCase], commas only with [strictCommas]; other punctuation never does. */
internal fun dictationCorrect(typed: String, sentence: String, language: LanguageSpec, strictAccents: Boolean, strictCase: Boolean = false, strictCommas: Boolean = false): Boolean {
    val alignment = alignTyping(typed, sentence, language, complete = true)
    if (alignment.expected.isEmpty() || alignment.costs[0][0] != 0) return false
    var slip = false
    alignment.walk(matched = { entered, expected ->
        if (strictAccents && entered.written != null && expected.written != null && entered.written != expected.written) slip = true
        if (strictCase && entered.upper != expected.upper) slip = true
        if (strictCommas && (entered.comma == null) != (expected.comma == null)) slip = true
    })
    return !slip
}

/** Group a spaced spelling with the same word that was written with a joiner. A word keeps its comma. */
internal fun dictationWordPairs(typed: String, sentence: String, language: LanguageSpec): Pair<List<String>, List<String>> {
    val alignment = alignTyping(typed, sentence, language, complete = true)
    val enteredJoiners = mutableSetOf<Int>()
    val expectedJoiners = mutableSetOf<Int>()
    alignment.walk(matched = { entered, expected ->
        if (entered.char == ' ') {
            if (expected.optional) enteredJoiners += entered.offset
            if (entered.optional) expectedJoiners += expected.offset
        }
    })
    fun words(text: String, keys: List<TypingKey>, joiners: Set<Int>): List<String> = buildList {
        var start: Int? = null
        var end = 0
        var comma = false
        fun word(from: Int) = text.substring(from, end) + if (comma) "," else ""
        for (key in keys) {
            if (key.char == ' ') {
                if (!key.optional && key.offset !in joiners) {
                    start?.let { add(word(it)) }
                    start = null
                }
            } else {
                if (start == null) start = key.offset
                end = key.end
                comma = key.comma != null
            }
        }
        start?.let { add(word(it)) }
    }
    return words(typed, alignment.entered, enteredJoiners) to words(sentence, alignment.expected, expectedJoiners)
}

@Composable
internal fun rememberKeySounds(sound: KeySound): SoundClips? {
    var clips by remember(sound) { mutableStateOf<SoundClips?>(null) }
    LaunchedEffect(sound) {
        if (sound == KeySound.OFF) return@LaunchedEffect
        val loaded = try {
            val paths = (sound.clips + "typewriter-bell").map { lessonSoundPath(it) }
            withContext(NonCancellable + Dispatchers.Default) { createSoundClips(paths) }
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

/** The same key is never hit twice with the same strength. */
internal fun SoundClips.playKey(char: Char?) = play(keyClip(char, Random.nextBoolean()), (if (char == null) .5f else .8f) * (.8f + .2f * Random.nextFloat()))
internal fun SoundClips.playBell() = play(KEY_CLIPS, .7f)

private fun String.typingInput(sentence: String) = replace("\n", "").take(dictationInputLimit(sentence))

/** Applies an edit from the keyboard with the sound of its key. */
internal fun typeWithSound(value: String, next: String, clips: SoundClips?, onValueChange: (String) -> Unit) {
    if (next == value) return
    clips?.playKey(if (next.length < value.length) null else next[next.commonPrefixWith(value).length.coerceAtMost(next.lastIndex)])
    onValueChange(next)
}

/** Wrong letters are red; an accent or a comma slip is orange, or red too when it counts. */
@Composable
private fun markedTyping(marks: TypingMarks, options: DictationOptions, red: Color, orange: Color) = VisualTransformation { text ->
    fun ranges(positions: Set<Int>, color: Color) = positions.filter { it < text.length }.map {
        AnnotatedString.Range(SpanStyle(color = color, textDecoration = TextDecoration.Underline), it, it + 1)
    }
    val wrong = marks.wrong + (if (options.strictAccents) marks.accents else emptySet()) + (if (options.strictCommas) marks.commas else emptySet())
    TransformedText(
        AnnotatedString(text.text, ranges(wrong, red) + ranges(marks.accents + marks.commas - wrong, orange)),
        OffsetMapping.Identity,
    )
}

internal val typewriterLine = 32.sp

private val typingKeyboard = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done)

@Composable
internal fun typewriterStyle(sentence: String, direction: TextDirection) = contentStyle(sentence).copy(
    textDirection = direction, fontFamily = FontFamily.Monospace, fontSize = 20.sp, lineHeight = typewriterLine,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None), // Every line fills its ruled row.
)

/** Types [sentence] from hearing: each key sounds like a typewriter and a wrong letter turns red at once. */
@Composable
internal fun TypewriterField(
    value: String,
    onValueChange: (String) -> Unit,
    sentence: String,
    language: LanguageSpec,
    direction: TextDirection,
    enabled: Boolean,
    options: DictationOptions,
    modifier: Modifier = Modifier,
) {
    val clips = rememberKeySounds(if (enabled) options.sound else KeySound.OFF)
    val marks = remember(value, sentence, language, options.strictCase) { typingMarks(value, sentence, language, options.strictCase) }
    val ink = MaterialTheme.colorScheme.onSurface
    OutlinedTextField(
        value = value,
        onValueChange = { typeWithSound(value, it.typingInput(sentence), clips, onValueChange) },
        enabled = enabled,
        minLines = 2,
        label = { Text(stringResource(Res.string.learn_lesson_dictation_answer)) },
        placeholder = { Text(stringResource(Res.string.learn_lesson_dictation_hint)) },
        textStyle = typewriterStyle(sentence, direction),
        colors = OutlinedTextFieldDefaults.colors(disabledTextColor = ink),
        visualTransformation = markedTyping(marks, options, MaterialTheme.colorScheme.error, interactiveLessonColors().orangeInk),
        keyboardOptions = typingKeyboard,
        modifier = modifier.fillMaxWidth(),
    )
}

/** The same typing without a frame, for the sheet of paper in the typewriter. */
@Composable
internal fun PaperTypingField(
    value: String,
    onValueChange: (String) -> Unit,
    sentence: String,
    direction: TextDirection,
    marks: TypingMarks,
    options: DictationOptions,
    clips: SoundClips?,
    ink: Color,
    red: Color,
    orange: Color,
    placeholder: String,
    onDone: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(Res.string.learn_lesson_dictation_answer)
    var field by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    // Text that did not come from the keyboard, such as a shown word, leaves the cursor behind it.
    val shown = if (field.text == value) field else TextFieldValue(value, TextRange(value.length))
    BasicTextField(
        value = shown,
        onValueChange = {
            field = it.copy(text = it.text.typingInput(sentence))
            typeWithSound(value, field.text, clips, onValueChange)
        },
        minLines = 3,
        textStyle = typewriterStyle(sentence, direction).copy(color = ink),
        cursorBrush = SolidColor(lessonBlue),
        visualTransformation = markedTyping(marks, options, red, orange),
        keyboardOptions = typingKeyboard,
        keyboardActions = KeyboardActions { if (onDone != null) onDone() else defaultKeyboardAction(ImeAction.Done) },
        // The keyboard of a computer has no "done" key, so Enter does its work.
        modifier = modifier.fillMaxWidth().onPreviewKeyEvent { event ->
            (onDone != null && event.type == KeyEventType.KeyDown && (event.key == Key.Enter || event.key == Key.NumPadEnter)).also { if (it) onDone?.invoke() }
        }.semantics { contentDescription = label },
        decorationBox = { input ->
            // The text keeps the full width, or a left-to-right line would start in the middle of a right-to-left screen.
            Box(propagateMinConstraints = true) {
                if (value.isEmpty()) Text(
                    placeholder, Modifier.fillMaxWidth().clearAndSetSemantics {}, color = ink.copy(alpha = .5f), maxLines = 1,
                    style = contentStyle(placeholder).copy(fontSize = 16.sp, lineHeight = typewriterLine),
                )
                input()
            }
        },
    )
}
