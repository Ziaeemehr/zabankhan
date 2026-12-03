package com.ziaee.zabankhan.learning

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.ziaee.zabankhan.data.VocabDao
import com.ziaee.zabankhan.data.VocabEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/** Lesson score 0..100: half reading percent, half share of correctly answered questions. */
internal fun lessonScore(readingPercent: Int, correctAnswers: Int, questionCount: Int): Int {
    val answered = if (questionCount <= 0) 0 else correctAnswers.coerceIn(0, questionCount) * 50 / questionCount
    return readingPercent.coerceIn(0, 100) / 2 + answered
}

internal fun lessonComplete(readingPercent: Int, correctAnswers: Int, questionCount: Int): Boolean =
    readingPercent >= 100 && correctAnswers >= questionCount

internal data class LessonState(val score: Int, val complete: Boolean)

internal data class GroupProgress(val score: Int, val completed: Int, val total: Int) {
    val fraction get() = score / 100f
}

internal fun groupProgress(states: List<LessonState>) = GroupProgress(
    score = if (states.isEmpty()) 0 else states.sumOf { it.score } / states.size,
    completed = states.count { it.complete },
    total = states.size,
)

internal data class LevelProgress(val lessons: GroupProgress, val units: GroupProgress)

internal fun DialoguePreviewBundle.levelProgress(
    language: String,
    level: String,
    stateOf: (DialoguePreviewLesson) -> LessonState,
): LevelProgress {
    val unitProgress = unitsFor(language, level).map { unit -> groupProgress(lessonsIn(language, unit.id).map(stateOf)) }
    return LevelProgress(
        lessons = groupProgress(forLanguage(language).filter { it.level == level }.map(stateOf)),
        units = GroupProgress(
            score = unitProgress.map { it.score }.let { if (it.isEmpty()) 0 else it.sum() / it.size },
            completed = unitProgress.count { it.completed == it.total },
            total = unitProgress.size,
        ),
    )
}

/** Lessons of one level in study order: units by order, lessons by order inside each unit. */
internal fun DialoguePreviewBundle.orderedLessons(language: String, level: String): List<DialoguePreviewLesson> =
    unitsFor(language, level).flatMap { lessonsIn(language, it.id) }

/** First incomplete lesson; one already started but not fully read wins over the next untouched one. */
internal fun resumeLesson(
    ordered: List<DialoguePreviewLesson>,
    readingOf: (DialoguePreviewLesson) -> Int,
    stateOf: (DialoguePreviewLesson) -> LessonState,
): DialoguePreviewLesson? {
    val open = ordered.filterNot { stateOf(it).complete }
    return open.firstOrNull { readingOf(it) in 1..99 } ?: open.firstOrNull()
}

internal fun nextLessonAfter(ordered: List<DialoguePreviewLesson>, lessonId: String): DialoguePreviewLesson? =
    ordered.indexOfFirst { it.id == lessonId }.takeIf { it >= 0 }?.let { ordered.getOrNull(it + 1) }

internal const val LEARNING_REVIEW_SCORE_VERSION = "learning:review:v2"
internal const val LEARNING_ASSESSMENT_SCORE_VERSION = "learning:assessment:v1"
internal fun unitReviewScoreKey(language: String, unitId: String) = "$LEARNING_REVIEW_SCORE_VERSION:$language:$unitId"
internal fun levelAssessmentScoreKey(language: String, level: String, midcourse: Boolean = false): String {
    val version = if (midcourse) "learning:midcourse:v1" else LEARNING_ASSESSMENT_SCORE_VERSION
    return "$version:$language:${level.uppercase()}"
}

internal fun unitReviewQuestions(bundle: DialoguePreviewBundle, language: String, unit: DialoguePreviewUnit): List<DialogueQuestion> =
    unit.reviewQuestions.ifEmpty { bundle.lessonsIn(language, unit.id).flatMap { it.questions } }

internal fun levelAssessmentQuestions(
    bundle: DialoguePreviewBundle,
    language: String,
    level: String,
    midcourse: Boolean = false,
): List<DialogueQuestion> = bundle.unitsFor(language, level).flatMap {
    if (midcourse) it.midcourseQuestions else it.assessmentQuestions
}

/** Saves the lesson's vocabulary through the same VocabDao.insert the dictionary uses; words already saved are skipped. Returns the number added. */
internal suspend fun saveLessonVocabulary(vocab: VocabDao, lang: String, lesson: DialoguePreviewLesson): Int {
    val known = vocab.getAll(lang).mapTo(mutableSetOf()) { it.word.lowercase() }
    var added = 0
    lesson.vocabulary.forEach { pair ->
        if (known.add(pair.french.lowercase())) {
            val sentence = lesson.turns.firstOrNull { pair.french in it.french }?.french.orEmpty()
            vocab.insert(VocabEntry(lang = lang, word = pair.french, sentence = sentence, meaning = pair.persian, meaningLang = "fa"))
            added++
        }
    }
    return added
}

/** Union of two best-score maps keeping the larger value per id. */
internal fun mergeBest(a: Map<String, Int>, b: Map<String, Int>): Map<String, Int> =
    (a.keys + b.keys).associateWith { maxOf(a[it] ?: 0, b[it] ?: 0) }

/** Best number of correct answers per id (lesson id, or unit id for recaps), kept in the app preferences DataStore. */
class LessonAnswerPrefs(private val store: DataStore<Preferences>, keyName: String = "learning_lesson_best_correct") {
    private val key = stringPreferencesKey(keyName)
    private val serializer = MapSerializer(String.serializer(), Int.serializer())

    val best: Flow<Map<String, Int>> = store.data.map { read(it) }.distinctUntilChanged()

    suspend fun record(lessonId: String, correct: Int) {
        store.edit { prefs ->
            val current = read(prefs)
            if (correct > (current[lessonId] ?: 0)) prefs[key] = Json.encodeToString(serializer, current + (lessonId to correct))
        }
    }

    /** Backup restore: keeps the larger score per id between the restored [prefs] and the [current] device scores. */
    internal fun mergeInto(prefs: MutablePreferences, current: Map<String, Int>) {
        prefs[key] = Json.encodeToString(serializer, mergeBest(read(prefs), current))
    }

    private fun read(prefs: Preferences): Map<String, Int> =
        runCatching { Json.decodeFromString(serializer, prefs[key] ?: "{}") }.getOrDefault(emptyMap())
}

/** Levels shown on Learn home in A1..C2 order: those with lessons (true) plus catalog-only ones to download (false). */
internal fun learnLevelRows(withLessons: Collection<String>, inCatalog: Collection<String>): List<Pair<String, Boolean>> =
    learningLevels.mapNotNull { level ->
        when {
            level in withLessons -> level to true
            level in inCatalog -> level to false
            else -> null
        }
    }
