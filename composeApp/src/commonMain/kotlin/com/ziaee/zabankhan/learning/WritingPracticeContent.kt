package com.ziaee.zabankhan.learning

import com.ziaee.zabankhan.exams.ExamQuestionSet
import com.ziaee.zabankhan.exams.ExamQuestionItem
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

internal const val DAILY_WRITING_DAYS = 30
internal val dailyWritingStart = LocalDate(2026, 11, 30)

internal fun dailyWritingDayIndex(date: LocalDate): Int {
    val elapsed = date.toEpochDays() - dailyWritingStart.toEpochDays()
    // Dates before the expanded plan still use the original Monday–Sunday prompts.
    return if (elapsed < 0) date.dayOfWeek.ordinal else (elapsed % DAILY_WRITING_DAYS).toInt()
}

@Serializable
internal data class DailyWritingEntry(val titleFr: String, val task: LearningProductionTask) {
    init { require(titleFr.isNotBlank()) }
}

@Serializable
internal data class PictureWritingEntry(
    val image: String,
    val titleFr: String,
    val task: LearningProductionTask,
) {
    init { require(image.isNotBlank() && titleFr.isNotBlank()) }
}

internal fun writingWordCount(text: String): Int = text.splitToSequence(Regex("\\s+"))
    .count { word -> word.any(Char::isLetterOrDigit) }

internal fun ExamQuestionSet.writingTasks() = tasks
    .filter { it.skill == "EE" && it.task in 1..3 }
    .sortedBy { it.task }

internal fun tcfWritingWordRange(task: Int): IntRange = when (task) {
    1 -> 60..120
    2 -> 120..150
    3 -> 120..180
    else -> error("Unknown TCF writing task: $task")
}

internal fun tcfWritingFeedbackCriteria(task: Int): List<String> = when (task) {
    1 -> listOf("Je réponds à toutes les demandes de la consigne.", "J’adapte mon message à son destinataire.")
    2 -> listOf("Je développe mon expérience ou mon opinion avec des détails.", "J’organise mon texte pour le support demandé.")
    3 -> listOf("Je reformule et je compare les points de vue des deux documents.", "Je défends mon avis avec des raisons ou des exemples.")
    else -> error("Unknown TCF writing task: $task")
}

@Serializable
internal data class WritingPath(
    val id: String,
    val titleFr: String,
    val image: String,
    val steps: List<LearningProductionTask>,
) {
    init { require(id.isNotBlank() && titleFr.isNotBlank() && image.isNotBlank() && steps.size == 3) }
}

@Serializable
internal data class TcfWritingModel(val checklist: List<String>, val answer: String) {
    init { require(checklist.isNotEmpty() && checklist.all(String::isNotBlank) && answer.isNotBlank()) }
}

internal fun String.writingSearchKey(): String = lowercase().map {
    when (it) {
        'à', 'â', 'ä' -> 'a'
        'é', 'è', 'ê', 'ë' -> 'e'
        'î', 'ï' -> 'i'
        'ô', 'ö' -> 'o'
        'ù', 'û', 'ü' -> 'u'
        'ç' -> 'c'
        'ي', 'ى' -> 'ی'
        'ك' -> 'ک'
        '‌' -> ' '
        else -> it
    }
}.joinToString("")

internal fun List<ExamQuestionItem>.searchWritingTopics(query: String): List<ExamQuestionItem> {
    val terms = query.writingSearchKey().split(Regex("""\s+""")).filter(String::isNotEmpty)
    if (terms.isEmpty()) return this
    return filter { item ->
        val text = item.texts.joinToString(" ") { "${it.fr} ${it.fa}" }.writingSearchKey()
        terms.all { it in text }
    }
}
