package com.ziaee.zabankhan.learning

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.random.Random

@Serializable
internal class LearningReadingExercise private constructor(
    val id: String,
    val revision: Int,
    val level: String,
    val targetLanguage: String,
    val objective: Map<String, String>,
    val stimulus: String,
    val prompt: Map<String, String>,
    val options: Map<String, String>,
    private val acceptedOptionIds: List<String>,
    val evidence: String,
    private val feedback: Map<String, String>,
    private val distractorFeedback: Map<String, String>,
    private val distractorFeedbackI18n: Map<String, Map<String, String>> = emptyMap(),
) {
    init {
        require(id.isNotBlank() && revision > 0 && level.isNotBlank() && targetLanguage.isNotBlank())
        require(listOf(objective, prompt, feedback).all { translations ->
            !translations["fa"].isNullOrBlank() &&
                translations.all { (locale, text) -> locale.isNotBlank() && text.isNotBlank() }
        })
        require(evidence.isNotBlank())
        require(options.size >= 2 && options.all { (key, text) -> key.isNotBlank() && text.isNotBlank() })
        require(options.values.toSet().size == options.size)
        require(acceptedOptionIds.size == 1 && acceptedOptionIds.single() in options)
        require(distractorFeedback.keys.containsAll(options.keys - acceptedOptionIds.single()) && distractorFeedback.keys.all { it in options })
        require(distractorFeedback.values.none { it.isBlank() })
        require(distractorFeedbackI18n.all { (optionId, translations) ->
            optionId in distractorFeedback && validMeaningTranslations(translations)
        })
    }

    fun evaluate(optionId: String, locale: String = "fa"): LearningReadingResult? {
        if (optionId !in options) return null
        val correct = optionId == acceptedOptionIds.single()
        val explanation = if (correct) {
            meaningText(feedback.getValue("fa"), feedback, locale)
        } else {
            meaningText(distractorFeedback.getValue(optionId), distractorFeedbackI18n[optionId].orEmpty(), locale)
        }
        return LearningReadingResult(correct, explanation)
    }

    companion object {
        fun fromJson(text: String): LearningReadingExercise = Json.decodeFromString(text)
    }
}

internal data class LearningReadingResult(val isCorrect: Boolean, val feedback: String)


// Keep the presentation order stable while a draft is resumed or an answer is reviewed.
internal fun Map<String, String>.lessonChoiceOrder(questionId: String): List<Map.Entry<String, String>> =
    entries.sortedBy { it.key }.shuffled(Random(questionId.hashCode()))
