package com.ziaee.zabankhan.learning

import com.ziaee.zabankhan.resources.Res
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable

@Serializable
internal data class LessonTextCorrection(val before: String, val after: String, val examples: List<String>? = null)

@Serializable
internal data class LessonEditorialCorrection(
    val tips: List<LessonTextCorrection> = emptyList(),
    val takeaway: LessonTextCorrection? = null,
    val sampleAnswer: LessonTextCorrection? = null,
) {
    fun applyTo(lesson: DialoguePreviewLesson): DialoguePreviewLesson {
        val replacements = mutableMapOf<String, String>()
        fun rememberNote(before: String, after: String) {
            replacements[lessonNoteMarkdown(before)] = lessonNoteMarkdown(after)
            replacements[before] = lessonNoteMarkdown(after)
        }
        val revisedTips = lesson.grammarTips.map { tip ->
            val edit = tips.firstOrNull { it.before == tip.tipFa } ?: return@map tip
            rememberNote(tip.tipFa, edit.after)
            edit.examples?.let { revised ->
                require(revised.size == tip.examplesFr.size)
                tip.examplesFr.zip(revised).forEach { (before, after) ->
                    if (before != after) replacements["- $before"] = "- $after"
                }
            }
            tip.copy(tipFa = edit.after, examplesFr = edit.examples ?: tip.examplesFr)
        }
        val revisedTakeaway = takeaway?.takeIf { it.before == lesson.usageNoteFa }?.let {
            rememberNote(it.before, it.after)
            it.after
        } ?: lesson.usageNoteFa
        val revisedStudy = lesson.study?.let { study ->
            val edit = sampleAnswer?.takeIf { it.before == study.production.sampleAnswer }
            if (edit == null) study else study.copy(production = study.production.copy(sampleAnswer = edit.after))
        }
        return lesson.copy(grammarTips = revisedTips, usageNoteFa = revisedTakeaway,
            study = revisedStudy, correctedBlocks = replacements)
    }
}

internal object LessonEditorialCorrections {
    private val lock = Mutex()
    private var textCorrections: Map<String, LessonEditorialCorrection>? = null
    private var questionCorrections: QuestionEditorialCorrections? = null

    suspend fun applyTo(bundle: DialoguePreviewBundle): DialoguePreviewBundle {
        val (text, questions) = lock.withLock {
            val text = textCorrections ?: strictJson.decodeFromString<Map<String, LessonEditorialCorrection>>(
                Res.readBytes("files/learning/editorial-corrections.json").decodeToString(),
            ).also { textCorrections = it }
            val questions = questionCorrections ?: strictJson.decodeFromString<QuestionEditorialCorrections>(
                Res.readBytes("files/learning/question-editorial-corrections.json").decodeToString(),
            ).also { questionCorrections = it }
            text to questions
        }
        return questions.applyTo(bundle.copy(lessons = bundle.lessons.map { text[it.id]?.applyTo(it) ?: it }))
    }
}

@Serializable
internal data class ListeningEditorialCorrection(val before: String, val after: LearningListeningTask)

@Serializable
internal data class QuestionEditorialCorrections(
    val questions: Map<String, DialogueQuestion>,
    val listening: Map<String, ListeningEditorialCorrection>,
) {
    fun applyTo(bundle: DialoguePreviewBundle): DialoguePreviewBundle {
        fun revise(original: DialogueQuestion): DialogueQuestion {
            val current = original.exercise ?: return original
            val replacement = questions[original.id] ?: return original
            val revised = replacement.exercise ?: return original
            // A newer pack may already have its own revision of this question.
            return replacement.takeIf {
                revised.revision == current.revision + 1 &&
                    revised.targetLanguage == current.targetLanguage && revised.level == current.level
            } ?: original
        }
        return bundle.copy(
            units = bundle.units.map { unit ->
                unit.copy(
                    reviewQuestions = unit.reviewQuestions.map(::revise),
                    assessmentQuestions = unit.assessmentQuestions.map(::revise),
                    midcourseQuestions = unit.midcourseQuestions.map(::revise),
                )
            },
            lessons = bundle.lessons.map { lesson ->
                val study = lesson.study
                val edit = listening[lesson.id]
                val updatedStudy = if (study != null && edit != null &&
                    edit.before == study.listening.promptFr &&
                    edit.after.turnIds == study.listening.turnIds
                ) study.copy(listening = edit.after) else study
                lesson.copy(questions = lesson.questions.map(::revise), study = updatedStudy)
            },
        )
    }
}
