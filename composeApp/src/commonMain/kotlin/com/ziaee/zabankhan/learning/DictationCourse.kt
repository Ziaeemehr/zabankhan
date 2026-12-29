package com.ziaee.zabankhan.learning

import com.ziaee.zabankhan.resources.Res
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A sentence chosen beforehand, with the piece of the video that says it. */
@Serializable
internal data class DictationCourseSentence(
    val text: String,
    val videoId: String,
    val startMs: Long,
    val endMs: Long,
    val meanings: Map<String, String> = emptyMap(),
) {
    fun toSentence(level: String, locale: String) = DictationSentence(
        text, meanings[locale].orEmpty(), level = level, videoId = videoId, startMs = startMs, endMs = endMs,
        meaningLocale = locale.takeIf { it in meanings },
    )
}

@Serializable
internal data class DictationLesson(
    val id: String,
    val level: String,
    val title: String,
    val titles: Map<String, String> = emptyMap(),
    val sentences: List<DictationCourseSentence>,
    /** They stand in for a sentence whose video is gone. */
    val spares: List<DictationCourseSentence> = emptyList(),
) {
    fun session(locale: String): DictationSession {
        val chosen = sentences.map { it.toSentence(level, locale) }
        return DictationSession(
            chosen, lessonId = id, spares = spares.map { it.toSentence(level, locale) }.filter { it.meaning.isNotBlank() },
            pendingMeanings = chosen.filter { it.meaning.isBlank() }.map { it.id }.toSet(),
        )
    }
}

@Serializable
internal data class DictationCourse(val lessons: List<DictationLesson> = emptyList()) {
    val levels: List<String> get() = lessons.map { it.level }.distinct()

    /** The level of the learner, or the nearest one below it that has lessons. */
    fun levelFor(level: String?): String? {
        val rank = learningLevels.indexOf(level)
        return levels.lastOrNull { learningLevels.indexOf(it) <= rank } ?: levels.firstOrNull()
    }

    /** The first lesson of the level that was not done yet. */
    fun suggested(level: String?, done: Set<String>): DictationLesson? = lessons.firstOrNull { it.level == level && it.id !in done }

    fun after(id: String): DictationLesson? {
        val index = lessons.indexOfFirst { it.id == id }
        return lessons.getOrNull(index + 1)?.takeIf { index >= 0 && it.level == lessons[index].level }
    }
}

private val courseJson = Json { ignoreUnknownKeys = true }

internal fun parseDictationCourse(text: String): DictationCourse = courseJson.decodeFromString(text)

/** Empty when the language has no prepared dictations. */
internal suspend fun loadDictationCourse(language: String): DictationCourse = try {
    parseDictationCourse(Res.readBytes("files/$language/dictation.json").decodeToString())
} catch (_: org.jetbrains.compose.resources.MissingResourceException) {
    DictationCourse()
}
