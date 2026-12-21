package com.ziaee.zabankhan.learning

import com.ziaee.zabankhan.lang.LanguageSpec
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.lang.normalizeForMatch
import com.ziaee.zabankhan.lang.tokenize
import com.ziaee.zabankhan.lang.tokenizeSurface
import kotlin.random.Random

internal sealed interface LessonStep {
    data class Dialogue(val from: Int, val to: Int) : LessonStep
    data class Exercise(val spec: LessonExercise) : LessonStep

    /** Index in the question screen's stable, grammar-last order. */
    data class Comprehension(val index: Int) : LessonStep
    data class RepeatSentence(val turn: DialogueTurn) : LessonStep
    data object Summary : LessonStep
}

internal sealed interface LessonExercise {
    val turnId: String
    val why: List<String>
    val reviewWords: List<String>

    data class MeaningChoice(
        override val turnId: String,
        val french: String,
        val options: List<String>,
        val correct: Int,
        override val why: List<String>,
        override val reviewWords: List<String>,
    ) : LessonExercise

    data class FillBlank(
        override val turnId: String,
        val template: String,
        val options: List<String>,
        val correct: Int,
        val word: String,
        override val why: List<String>,
        override val reviewWords: List<String> = listOf(word),
    ) : LessonExercise

    data class BuildSentence(
        override val turnId: String,
        val sentence: String,
        val tokens: List<String>,
        override val why: List<String>,
        override val reviewWords: List<String>,
    ) : LessonExercise

    data class Dictation(
        override val turnId: String,
        val sentence: String,
        override val why: List<String>,
        override val reviewWords: List<String>,
    ) : LessonExercise
}

// B1+ turns are paragraph-long (median ~29 words), too long for dictation and sentence building.
internal fun DialoguePreviewLesson.isInteractive() = level == "A1" || level == "A2"

internal const val LESSON_EXERCISE_BLANK = "_____"
internal const val ACTIVE_ANSWER = "answer"

internal fun lessonSteps(
    lesson: DialoguePreviewLesson,
    meaningLocale: String,
    onSkip: (String) -> Unit = {},
): List<LessonStep> {
    fun turnMeaning(turn: DialogueTurn) = meaningText(turn.persian, turn.persianI18n, meaningLocale)
    fun reviewWords(turn: DialogueTurn) = lesson.vocabulary.mapNotNull { pair ->
        pair.french.takeIf { turn.french.findWord(it) != null }
    }.distinct()
    fun seed(turn: DialogueTurn, kind: String) = Random((lesson.id + turn.id + kind).hashCode())

    if (lesson.exerciseSpecs.isNotEmpty()) return buildList {
        lesson.turns.chunked(2).forEachIndexed { index, turns ->
            add(LessonStep.Dialogue(index * 2, index * 2 + turns.size))
        }
        lesson.exerciseSpecs.forEach { spec ->
            val type = spec.type.lowercase()
            if (type !in setOf("choice", "multiple_choice", "meaning_choice", "fill_blank") ||
                spec.options.size < 2
            ) return@forEach
            val correct = spec.options.indexOfFirst { option -> option in spec.acceptedAnswers }
            if (correct < 0) return@forEach
            val turnId = spec.sourceTurnIds.firstOrNull() ?: lesson.turns.first().id
            add(LessonStep.Exercise(LessonExercise.MeaningChoice(
                turnId = turnId,
                french = spec.prompt,
                options = spec.options,
                correct = correct,
                why = listOfNotNull(spec.feedback),
                reviewWords = spec.reviewOf,
            )))
        }
        val repeat = lesson.turns.filter { it.french.trim().split(Regex("\\s+")).size in 2..8 }
            .minByOrNull { it.french.trim().split(Regex("\\s+")).size }
        if (repeat != null) add(LessonStep.RepeatSentence(repeat)) else onSkip("repeat")
        lesson.questions.sortedBy { it.isGrammar }.forEachIndexed { index, question ->
            if (question.reorder != null || question.correctChoice() != null) add(LessonStep.Comprehension(index))
        }
        add(LessonStep.Summary)
    }

    val meanings = lesson.turns.map(::turnMeaning).distinct()
    fun meaningChoice(turn: DialogueTurn): LessonExercise.MeaningChoice? {
        if (meanings.size < 3) return null
        val meaning = turnMeaning(turn)
        val distractors = meanings.filter { it != meaning }
        val random = seed(turn, "meaning")
        val options = (distractors.shuffled(random).take(2) + meaning).shuffled(random)
        return LessonExercise.MeaningChoice(
            turn.id, turn.french, options, options.indexOf(meaning), listOf(turn.french, meaning), reviewWords(turn),
        )
    }

    fun fillBlank(turns: List<DialogueTurn>): LessonExercise.FillBlank? {
        val language = Languages.byCode(lesson.targetLanguage) ?: return null
        val dialogueWords = lesson.turns.flatMap { tokenize(it.french, language) }.map { it.text }
        for ((turn, vocabulary, range, verbatim) in lessonBlanks(turns, lesson.vocabulary, language)) {
            val word = turn.french.substring(range)
            val random = seed(turn, "fill")
            val distractors = lesson.vocabulary.asSequence().filter { it != vocabulary }.map { pair ->
                if (verbatim) pair.french else {
                    val stem = pair.stemWord(language)
                    dialogueWords.firstOrNull { it.isSingleWord() && it.matchesStem(stem) } ?: stem
                }
            }.filter { it.isSingleWord() && !it.equals(word, ignoreCase = true) }
                .distinctBy { it.lowercase() }.map { it.matchCapitalization(word) }.toList().shuffled(random).take(2)
            if (distractors.size < 2) continue
            val options = (distractors + word).shuffled(random)
            val meaning = meaningText(vocabulary.persian, vocabulary.persianI18n, meaningLocale)
            return LessonExercise.FillBlank(
                turn.id, turn.french.replaceRange(range, LESSON_EXERCISE_BLANK), options, options.indexOf(word), word,
                listOf(vocabulary.french, meaning),
            )
        }
        return null
    }

    fun buildSentence(turns: List<DialogueTurn>): LessonExercise.BuildSentence? {
        val reorder = lesson.questions.firstNotNullOfOrNull { question ->
            question.reorder?.takeIf { exercise -> turns.any { it.french == exercise.sentence } }
        }
        for (turn in turns) {
            if (reorder != null && reorder.sentence != turn.french) continue
            val original = turn.french.split(' ')
            if (original.size < 3 || original.any { it.isBlank() } || original.distinct().size < 2) continue
            val tokens = reorder?.tokens ?: original.shuffled(seed(turn, "build")).let { shuffled ->
                if (shuffled != original) shuffled
                else {
                    val split = original.indexOfFirst { it != original.first() }
                    original.drop(split) + original.take(split)
                }
            }
            return LessonExercise.BuildSentence(
                turn.id, turn.french, tokens, listOf(turn.french, turnMeaning(turn)), reviewWords(turn),
            )
        }
        return null
    }

    fun dictation(turns: List<DialogueTurn>): LessonExercise.Dictation? {
        val language = Languages.byCode(lesson.targetLanguage) ?: return null
        val turn = turns.firstOrNull { tokenizeSurface(it.french, language).size >= 2 } ?: return null
        return LessonExercise.Dictation(turn.id, turn.french, listOf(turn.french, turnMeaning(turn)), reviewWords(turn))
    }

    val kinds = listOf("meaning", "fill", "dictation", "build")
    val used = mutableSetOf<String>()
    return buildList {
        lesson.turns.chunked(2).forEachIndexed { index, turns ->
            val start = index * 2
            add(LessonStep.Dialogue(start, start + turns.size))
            // Rotation order from this chunk, but types already placed go last so a skip does not repeat one.
            val order = kinds.indices.map { kinds[(index + it) % kinds.size] }.sortedBy { it in used }
            for (kind in order) {
                val exercise = when (kind) {
                    "meaning" -> meaningChoice(turns.first())
                    // Turns already shown count too, so a blank never spoils a later chunk.
                    "fill" -> fillBlank(turns) ?: fillBlank(lesson.turns.take(start + turns.size))
                    "dictation" -> dictation(turns)
                    else -> buildSentence(turns)
                }
                if (exercise != null) {
                    add(LessonStep.Exercise(exercise))
                    used += kind
                    break
                }
                onSkip("chunk$index:$kind")
            }
        }
        val repeat = lesson.turns.filter { it.french.trim().split(Regex("\\s+")).size in 2..8 }
            .minByOrNull { it.french.trim().split(Regex("\\s+")).size }
        if (repeat != null) add(LessonStep.RepeatSentence(repeat)) else onSkip("repeat")
        lesson.questions.sortedBy { it.isGrammar }.forEachIndexed { index, question ->
            if (question.reorder != null || question.correctChoice() != null) add(LessonStep.Comprehension(index))
        }
        add(LessonStep.Summary)
    }
}

private fun dictationWords(text: String, language: LanguageSpec): List<String> =
    tokenizeSurface(text, language).map { it.text.trimEnd('\'', '’', 'ʼ') }

private fun String.dictationKey(language: LanguageSpec): String =
    normalizeForMatch(normalizeLearningNfc(this), language)

internal fun matchesDictation(answer: String, sentence: String, language: LanguageSpec): Boolean {
    val expected = dictationWords(sentence, language)
    return expected.isNotEmpty() && dictationWords(answer, language).map { it.dictationKey(language) } ==
        expected.map { it.dictationKey(language) }
}

internal data class DictationWord(val entered: String?, val expected: String?, val matches: Boolean = false)

internal fun dictationDiff(answer: String, sentence: String, language: LanguageSpec): List<DictationWord> {
    val entered = dictationWords(answer, language)
    val expected = dictationWords(sentence, language)
    val enteredKeys = entered.map { it.dictationKey(language) }
    val expectedKeys = expected.map { it.dictationKey(language) }
    // Minimum edits from each pair of suffixes keep later matching words aligned after an omission or insertion.
    val costs = Array(expected.size + 1) { IntArray(entered.size + 1) }
    for (i in expected.size downTo 0) {
        for (j in entered.size downTo 0) {
            costs[i][j] = when {
                i == expected.size -> entered.size - j
                j == entered.size -> expected.size - i
                expectedKeys[i] == enteredKeys[j] -> costs[i + 1][j + 1]
                else -> 1 + minOf(costs[i + 1][j + 1], costs[i + 1][j], costs[i][j + 1])
            }
        }
    }
    return buildList {
        var i = 0
        var j = 0
        while (i < expected.size || j < entered.size) {
            val cost = costs[i][j]
            when {
                i < expected.size && j < entered.size &&
                    (expectedKeys[i] == enteredKeys[j] || cost == 1 + costs[i + 1][j + 1]) -> {
                    add(DictationWord(entered[j], expected[i], enteredKeys[j] == expectedKeys[i]))
                    i++
                    j++
                }
                i < expected.size && cost == 1 + costs[i + 1][j] -> add(DictationWord(null, expected[i++]))
                else -> add(DictationWord(entered[j++], null))
            }
        }
    }
}

internal fun DialogueQuestion.correctChoice(): Map.Entry<String, String>? =
    exercise?.options?.entries?.firstOrNull { isCorrect(it.key) }

private data class LessonBlank(
    val turn: DialogueTurn,
    val vocabulary: VocabularyPair,
    val range: IntRange,
    val verbatim: Boolean,
)

private fun lessonBlanks(turns: List<DialogueTurn>, vocabulary: List<VocabularyPair>, language: LanguageSpec): List<LessonBlank> {
    val stems = vocabulary.associateWith { it.stemWord(language) }
    val candidates = turns.flatMap { turn ->
        val words = tokenize(turn.french, language).filter { it.text.isSingleWord() }
        val counts = words.groupingBy { it.text.lowercase() }.eachCount()
        words.filter { counts[it.text.lowercase()] == 1 }.mapNotNull { token ->
            val range = token.start until token.end
            val exact = vocabulary.firstOrNull { token.text.equals(it.french, ignoreCase = true) }
            if (exact != null) LessonBlank(turn, exact, range, true)
            else stems.entries.firstOrNull { token.text.matchesStem(it.value) }
                ?.let { LessonBlank(turn, it.key, range, false) }
        }
    }
    return candidates.sortedWith(compareBy<LessonBlank> { !it.verbatim }
        .thenBy { if (it.verbatim) vocabulary.indexOf(it.vocabulary) else it.range.last - it.range.first })
}

private fun String.normalizedWord() = replace('’', '\'').lowercase()

private fun String.findWord(word: String): IntRange? {
    val source = replace('’', '\'')
    val target = word.replace('’', '\'')
    var start = source.indexOf(target, ignoreCase = true)
    while (start >= 0) {
        val end = start + target.length
        if (getOrNull(start - 1)?.isLetterOrDigit() != true && getOrNull(end)?.isLetterOrDigit() != true) {
            return start until end
        }
        start = source.indexOf(target, start + 1, ignoreCase = true)
    }
    return null
}

private fun String.isSingleWord() = lastOrNull()?.isLetter() == true && all { it.isLetter() }

private fun String.matchCapitalization(word: String): String = when {
    word.all { it.isUpperCase() } -> uppercase()
    word.first().isUpperCase() -> lowercase().replaceFirstChar { it.titlecase() }
    else -> lowercase()
}

private fun VocabularyPair.stemWord(language: LanguageSpec) = tokenize(french, language).singleOrNull()
    ?.takeIf { french.firstOrNull()?.isLetter() == true && it.end == french.length && it.text.isSingleWord() }
    ?.text.orEmpty()

// LanguageSpec supplies elisions through tokenize. It has no stemming rule for this prefix heuristic.
private fun String.matchesStem(word: String) = word.length >= 5 && startsWith(word.take(5), ignoreCase = true)

internal fun resolveStartStep(stepCount: Int, draft: LessonQuestionDraft?): Int {
    val summary = (stepCount - 1).coerceAtLeast(0)
    val saved = (draft?.step ?: 0).coerceIn(0, summary)
    return if (saved == summary) 0 else saved
}

internal fun stepResults(draft: LessonQuestionDraft): Map<Int, Boolean> =
    draft.answers.mapNotNull { (key, value) ->
        val index = key.takeIf { it.startsWith("r") }?.drop(1)?.toIntOrNull() ?: return@mapNotNull null
        if (index < 0 || key != "r$index" || (value != "0" && value != "1")) return@mapNotNull null
        index to (value == "1")
    }.toMap()

private fun LessonStep.isGradeable() = this is LessonStep.Exercise || this is LessonStep.Comprehension

private fun LessonStep.isScored(result: Boolean?) = isGradeable() || this is LessonStep.RepeatSentence && result == true

internal fun restoreInteractiveDraft(steps: List<LessonStep>, draft: LessonQuestionDraft): LessonQuestionDraft {
    val step = resolveStartStep(steps.size, draft)
    if (step != draft.step || draft.questionId != null) return LessonQuestionDraft()

    val results = stepResults(draft)
    val expected = (0 until step).filter { steps[it].isScored(results[it]) }.toSet()
    val answer = draft.answers[ACTIVE_ANSWER]
    val hasAnswer = answer != null
    val activeStep = steps.getOrNull(step)
    if (hasAnswer && (activeStep?.isGradeable() != true || answer.isBlank())) return LessonQuestionDraft()
    if (draft.checked && !hasAnswer && !(activeStep is LessonStep.RepeatSentence && results[step] == true)) {
        return LessonQuestionDraft()
    }
    val expectedResults = if (draft.checked) expected + step else expected
    val savedResultCount = if (hasAnswer) draft.answers.size - 1 else draft.answers.size
    if (results.keys != expectedResults || results.size != savedResultCount) return LessonQuestionDraft()
    return draft
}

internal fun shouldFinish(recorded: Boolean, atSummary: Boolean): Boolean = atSummary && !recorded

internal data class LessonScore(val correct: Int, val total: Int, val comprehensionCorrect: Int) {
    val points get() = correct * 10
}

internal fun score(steps: List<LessonStep>, results: Map<Int, Boolean>): LessonScore = LessonScore(
    correct = steps.indices.count { results[it] == true && steps[it].isScored(results[it]) },
    total = steps.indices.count { steps[it].isScored(results[it]) },
    comprehensionCorrect = steps.indices.count { steps[it] is LessonStep.Comprehension && results[it] == true },
)

internal fun streakBefore(steps: List<LessonStep>, results: Map<Int, Boolean>, stepIndex: Int): Int =
    (stepIndex.coerceIn(0, steps.size) - 1 downTo 0).asSequence()
        .filter { steps[it].isScored(results[it]) }.takeWhile { results[it] == true }.count()

internal fun wrongWords(steps: List<LessonStep>, results: Map<Int, Boolean>): List<String> =
    steps.flatMapIndexed { index, step ->
        if (step is LessonStep.Exercise && results[index] == false) step.spec.reviewWords else emptyList()
    }.distinctBy { it.normalizedWord() }

/** A lesson unlocks the next stage once at least 70% of its questions are answered correctly. */
internal fun passesLesson(correct: Int, total: Int): Boolean = total == 0 || correct * 10 >= total * 7

internal fun lessonProgressFraction(stepIndex: Int, stepCount: Int): Float =
    if (stepCount <= 1) 0f else stepIndex.coerceIn(0, stepCount - 1).toFloat() / (stepCount - 1)
