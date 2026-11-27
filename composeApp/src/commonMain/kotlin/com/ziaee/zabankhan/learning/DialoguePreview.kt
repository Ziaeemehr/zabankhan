package com.ziaee.zabankhan.learning

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class DialoguePreviewBundle(val lessons: List<DialoguePreviewLesson>) {
    init {
        require(lessons.isNotEmpty())
        require(lessons.map { it.id }.toSet().size == lessons.size)
    }

    fun forLanguage(language: String) = lessons.filter { it.targetLanguage == language }

    companion object {
        fun fromJson(text: String): DialoguePreviewBundle = Json {
            ignoreUnknownKeys = false
            isLenient = false
        }.decodeFromString(text)
    }
}

@Serializable
internal data class DialoguePreviewLesson(
    val id: String,
    val targetLanguage: String,
    val titleFr: String,
    val objectiveFr: String,
    val turns: List<DialogueTurn>,
    val vocabulary: List<VocabularyPair>,
    val usageNoteFa: String,
    val questions: List<DialogueQuestion>,
    val generation: String,
    val status: String,
) {
    init {
        require(id.isNotBlank() && targetLanguage.isNotBlank())
        require(titleFr.isNotBlank() && objectiveFr.isNotBlank())
        require(turns.size in 6..10 && turns.map { it.id }.toSet().size == turns.size)
        require(turns.all { it.speaker.isNotBlank() && it.french.isNotBlank() && it.persian.isNotBlank() })
    require(vocabulary.size in 4..6 && vocabulary.all { it.french.isNotBlank() && it.persian.isNotBlank() })
        require(usageNoteFa.isNotBlank() && questions.size == 2)
        require(generation == "llm" && status == "draft")
    }

    fun asMarkdown(): String = buildString {
        append("# ").appendLine(titleFr)
        appendLine()
        appendLine("<span style=\"color: #6875D8\">**Objectif**</span>")
        appendLine("<span style=\"color: #344054\">$objectiveFr</span>")
        appendLine()
        appendLine("## Dialogue")
        appendLine()
        turns.forEach { turn ->
            append("<span style=\"color: #6875D8\">**").append(turn.speaker).append("**</span>  ")
            appendLine(turn.french)
            appendLine()
        }
        appendLine("## Vocabulaire et expressions")
        appendLine()
        appendLine("| Français | Sens |")
        appendLine("| --- | --- |")
        vocabulary.forEach { pair -> append("| <span style=\"color: #168A78\">**").append(pair.french).append("**</span> | _برای دیدن معنی، ترجمهٔ بالای صفحه را بزنید_ |").appendLine() }
        appendLine()
        appendLine("## À retenir")
        appendLine()
        appendLine(usageNoteFa)
    }
}

@Serializable
internal data class DialogueTurn(val id: String, val speaker: String, val french: String, val persian: String)

internal fun DialoguePreviewLesson.spokenParagraphs(): List<String> = turns.map { it.french } + vocabulary.map { it.french }

@Serializable
internal data class VocabularyPair(val french: String, val persian: String)

@Serializable
internal data class DialogueQuestion(val id: String, val exercise: LearningReadingExercise) {
    init { require(id.isNotBlank() && id == exercise.id) }
}
