package com.ziaee.zabankhan.learning

import com.ziaee.zabankhan.lang.isRtlText
import com.ziaee.zabankhan.resources.*
import org.jetbrains.compose.resources.StringResource

internal sealed class LessonStep {
    data class Explain(val title: StringResource, val body: List<Line>) : LessonStep()
    data class Line(val text: String, val rtl: Boolean)

    /** Index in the question screen's stable, grammar-last order. */
    data class Question(val index: Int) : LessonStep()
}

internal val interactivePilotLessonIds = setOf("fr.a1.meeting")

internal fun lessonSteps(lesson: DialoguePreviewLesson, meaningLocale: String): List<LessonStep> {
    if (lesson.id !in interactivePilotLessonIds) return lesson.questions.indices.map { LessonStep.Question(it) }

    fun meaningLine(persian: String, translations: Map<String, String>): LessonStep.Line {
        val text = meaningText(persian, translations, meaningLocale)
        return LessonStep.Line(text, rtl = isRtlText(text))
    }

    val explanations = buildList {
        lesson.vocabulary.chunked(3).forEach { group ->
            add(LessonStep.Explain(Res.string.learn_dialogue_vocabulary, group.flatMap {
                listOf(LessonStep.Line(it.french, rtl = false), meaningLine(it.persian, it.persianI18n))
            }))
        }
        val usage = meaningLine(lesson.usageNoteFa, lesson.usageNoteI18n)
        if (usage.text.isNotBlank()) {
            add(LessonStep.Explain(Res.string.learn_step_takeaway, listOf(usage)))
        }
        lesson.grammarTips.forEach { tip ->
            val meaning = meaningLine(tip.tipFa, tip.tipI18n)
            if (meaning.text.isNotBlank()) {
                add(LessonStep.Explain(
                    Res.string.learn_grammar,
                    listOf(meaning) + tip.examplesFr.map { LessonStep.Line(it, rtl = false) },
                ))
            }
        }
    }
    return interleaveLessonSteps(explanations, lesson.questions.size)
}

internal fun interleaveLessonSteps(explanations: List<LessonStep.Explain>, questionCount: Int): List<LessonStep> =
    buildList {
        var start = 0
        repeat(questionCount) { index ->
            val end = ((index + 1) * explanations.size + questionCount - 1) / questionCount
            addAll(explanations.subList(start, end))
            add(LessonStep.Question(index))
            start = end
        }
    }

internal fun resolveStartStep(
    steps: List<LessonStep>?,
    ordered: List<DialogueQuestion>,
    restored: LessonQuestionDraft?,
    practice: LessonQuestionDraft?,
): Int {
    val restoredPage = ordered.indexOfFirst { it.id == restored?.questionId }.coerceAtLeast(0)
    if (steps == null) return restoredPage

    val savedStep = restored?.step ?: 0
    val valid = when (val step = steps.getOrNull(savedStep)) {
        is LessonStep.Explain -> practice?.questionId == null && steps
            .take(savedStep).filterIsInstance<LessonStep.Question>()
            .all { (index) ->
                val question = ordered[index]
                question.answered(restored?.answers?.get(question.id))
            }
        is LessonStep.Question -> step.index == restoredPage
        null -> false
    }
    return if (valid) savedStep else steps.indexOf(LessonStep.Question(restoredPage)).coerceAtLeast(0)
}
