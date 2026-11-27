package com.ziaee.zabankhan.learning

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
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

/** Best number of correct answers per lesson id, kept in the app preferences DataStore. */
class LessonAnswerPrefs(private val store: DataStore<Preferences>) {
    private val serializer = MapSerializer(String.serializer(), Int.serializer())

    val best: Flow<Map<String, Int>> = store.data.map { read(it) }.distinctUntilChanged()

    suspend fun record(lessonId: String, correct: Int) {
        store.edit { prefs ->
            val current = read(prefs)
            if (correct > (current[lessonId] ?: 0)) prefs[key] = Json.encodeToString(serializer, current + (lessonId to correct))
        }
    }

    private fun read(prefs: Preferences): Map<String, Int> =
        runCatching { Json.decodeFromString(serializer, prefs[key] ?: "{}") }.getOrDefault(emptyMap())

    private companion object {
        val key = stringPreferencesKey("learning_lesson_best_correct")
    }
}
