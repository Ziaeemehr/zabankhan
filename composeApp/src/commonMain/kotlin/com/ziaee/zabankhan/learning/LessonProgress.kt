package com.ziaee.zabankhan.learning

import androidx.room.immediateTransaction
import androidx.room.useWriterConnection
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.ziaee.zabankhan.data.AppDatabase
import com.ziaee.zabankhan.data.VocabList
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.lang.normalizeVocabWord
import com.ziaee.zabankhan.lang.VocabHighlighter
import com.ziaee.zabankhan.lang.SavedVocab
import com.ziaee.zabankhan.srs.VocabStatus
import com.ziaee.zabankhan.plan.DailyPlanPrefs
import com.ziaee.zabankhan.statistics.localToday
import com.ziaee.zabankhan.data.VocabEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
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

internal data class LessonVocabularySave(val added: Int, val examplesFilled: Int)

internal fun VocabEntry.canFillLessonExample(pair: VocabularyPair) =
    sentence.isBlank() && meaning == pair.persian && textId == null && meaningLang == Languages.PERSIAN.code

/** Writes the deck, cards and their sync journal entries together. */
internal suspend fun saveLessonVocabulary(
    database: AppDatabase,
    lesson: DialoguePreviewLesson,
    deckName: String,
): LessonVocabularySave {
    val language = requireNotNull(Languages.byCode(lesson.targetLanguage))
    val examples = LessonCardExamples.forLesson(lesson)
    fun key(word: String) = normalizeVocabWord(word, language)
    val words = lesson.vocabulary.associateBy { key(it.french) }
    val sentences = words.mapValues { (_, pair) ->
        examples[pair.french] ?: run {
            val matcher = VocabHighlighter(listOf(SavedVocab(pair.french, VocabStatus.NEW)), language)
            lesson.turns.firstOrNull { matcher.findMatches(it.french).isNotEmpty() }?.french.orEmpty()
        }
    }
    return database.useWriterConnection { connection ->
        connection.immediateTransaction {
            val vocab = database.vocab()
            val existing = vocab.getAll(language.code).groupBy { key(it.word) }
            val newWords = words.filterKeys { it !in existing }
            var filled = 0
            for ((wordKey, pair) in words) {
                val previous = existing[wordKey]?.singleOrNull() ?: continue
                val sentence = sentences.getValue(wordKey)
                if (previous.canFillLessonExample(pair) && sentence.isNotBlank()) {
                    vocab.editCard(previous.copy(sentence = sentence))
                    filled++
                }
            }
            if (newWords.isNotEmpty()) {
                val deckSyncId = "learning-vocabulary:${language.code}:${lesson.level}"
                val deckId = vocab.getListBySyncId(deckSyncId)?.id
                    ?: vocab.insertList(VocabList(lang = language.code, name = deckName, syncId = deckSyncId))
                for ((wordKey, pair) in newWords) {
                    vocab.insert(VocabEntry(
                        lang = language.code, word = pair.french, sentence = sentences.getValue(wordKey),
                        meaning = pair.persian, meaningLang = Languages.PERSIAN.code, listId = deckId,
                    ))
                }
            }
            LessonVocabularySave(newWords.size, filled)
        }
    }
}

/** Union of two best-score maps keeping the larger value per id. */
internal fun mergeBest(a: Map<String, Int>, b: Map<String, Int>): Map<String, Int> =
    (a.keys + b.keys).associateWith { maxOf(a[it] ?: 0, b[it] ?: 0) }

@Serializable
internal data class LessonQuestionDraft(
    val questionId: String? = null,
    val answers: Map<String, String> = emptyMap(),
    val checked: Boolean = false,
    val step: Int = 0,
) {
    /** Use question ids to restore the page, and tolerate changes to a downloaded lesson. */
    fun restoredFor(questions: List<DialogueQuestion>): LessonQuestionDraft {
        val validAnswers = questions.mapNotNull { question ->
            val answer = answers[question.id] ?: return@mapNotNull null
            val reorder = question.reorder
            val valid = if (reorder == null) {
                answer in question.choice.options
            } else {
                val tokens = reorder.chosen(answer)
                tokens.isNotEmpty() && tokens.distinct() == tokens && tokens.joinToString(",") == answer
            }
            if (valid) question.id to answer else null
        }.toMap()
        val requested = questions.indexOfFirst { it.id == questionId }
        val incomplete = questions.indexOfFirst { !it.answered(validAnswers[it.id]) }
        val position = when {
            requested < 0 -> if (incomplete >= 0) incomplete else questions.lastIndex
            incomplete in 0 until requested -> incomplete
            else -> requested
        }
        val current = questions.getOrNull(position)
        return LessonQuestionDraft(
            questionId = current?.id,
            answers = validAnswers,
            step = step,
            checked = checked && current != null && current.id == questionId && current.answered(validAnswers[current.id]),
        )
    }
}

/** Best number of correct answers per id (lesson id, or unit id for recaps), kept in the app preferences DataStore. */
class LessonAnswerPrefs(private val store: DataStore<Preferences>, keyName: String = "learning_lesson_best_correct") {
    private val key = stringPreferencesKey(keyName)
    private val serializer = MapSerializer(String.serializer(), Int.serializer())
    private val drafts = Mutex()

    val best: Flow<Map<String, Int>> = store.data.map { read(it) }.distinctUntilChanged()

    suspend fun record(lessonId: String, correct: Int) {
        store.edit { updateBest(it, lessonId, correct) }
    }

    internal fun hasDraft(language: String, level: String, lessonId: String): Flow<Boolean> {
        val key = draftKey(language, level, lessonId)
        return store.data.map { it[key] != null }.distinctUntilChanged()
    }

    internal suspend fun readDraft(language: String, level: String, lessonId: String): LessonQuestionDraft =
        drafts.withLock {
            val raw = store.data.first()[draftKey(language, level, lessonId)] ?: return@withLock LessonQuestionDraft()
            runCatching { Json.decodeFromString<LessonQuestionDraft>(raw) }.getOrDefault(LessonQuestionDraft())
        }

    internal suspend fun saveDraft(language: String, level: String, lessonId: String, draft: LessonQuestionDraft) {
        drafts.withLock {
            store.edit { prefs ->
                val key = draftKey(language, level, lessonId)
                if (draft.answers.isEmpty() && draft.step == 0) prefs.remove(key)
                else prefs[key] = Json.encodeToString(LessonQuestionDraft.serializer(), draft)
            }
        }
    }

    internal suspend fun finishPractice(language: String, level: String, lessonId: String, correct: Int) {
        drafts.withLock {
            store.edit { prefs ->
                updateBest(prefs, lessonId, correct)
                prefs.remove(draftKey(language, level, lessonId))
                DailyPlanPrefs.recordLesson(prefs, localToday().toString(), language, "$level:$lessonId")
            }
        }
    }

    private fun draftKey(language: String, level: String, lessonId: String) =
        stringPreferencesKey("${key.name}:draft:$language:$level:$lessonId")

    private fun updateBest(prefs: MutablePreferences, lessonId: String, correct: Int) {
        val current = read(prefs)
        if (correct > (current[lessonId] ?: 0)) prefs[key] = Json.encodeToString(serializer, current + (lessonId to correct))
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

internal data class LearningPathAccess(
    val lessons: Set<String>,
    val recaps: Set<String>,
    val midcourse: Boolean,
    val finalAssessment: Boolean,
)

internal fun DialoguePreviewBundle.pathAccess(
    language: String,
    level: String,
    lessonScores: Map<String, Int>,
    assessmentScores: Map<String, Int>,
): LearningPathAccess {
    val units = unitsFor(language, level)
    val lessons = mutableSetOf<String>()
    val recaps = mutableSetOf<String>()
    val midpoint = (units.size + 1) / 2
    val middleCount = levelAssessmentQuestions(this, language, level, midcourse = true).size
    var nextOpen = true
    var middleOpen = false
    units.forEachIndexed { index, unit ->
        lessonsIn(language, unit.id).forEach { lesson ->
            if (nextOpen) {
                lessons += lesson.id
                nextOpen = (lessonScores[lesson.id] ?: 0) >= lesson.questions.size
            }
        }
        if (nextOpen) {
            recaps += unit.id
            nextOpen = (assessmentScores[unitReviewScoreKey(language, unit.id)] ?: 0) >=
                unitReviewQuestions(this, language, unit).size
        }
        if (index + 1 == midpoint) {
            middleOpen = nextOpen
            nextOpen = nextOpen && (assessmentScores[levelAssessmentScoreKey(language, level, midcourse = true)] ?: 0) >= middleCount
        }
    }
    return LearningPathAccess(lessons, recaps, middleOpen, nextOpen)
}
