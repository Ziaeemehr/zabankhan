package com.ziaee.zabankhan.learning

import com.ziaee.zabankhan.resources.Res
import com.ziaee.zabankhan.resources.learn_step_takeaway
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class LessonStepsTest {
    @Test
    fun onlyPilotInterleavesExplanations() = runTest {
        val bundle = loadDialogueBundle({ readDialoguePreviewFixture(it) })
        val pilot = bundle.lessons.first { it.id == "fr.a1.meeting" }.copy(
            grammarTips = listOf(GrammarTip(tipFa = "نکته", examplesFr = listOf("Bonjour !"))),
        )
        val steps = lessonSteps(pilot, "fa")
        val questions = pilot.questions.indices.map { LessonStep.Question(it) }
        val explanations = steps.filterIsInstance<LessonStep.Explain>()

        assertIs<LessonStep.Explain>(steps.first())
        assertEquals(questions.last(), steps.last())
        assertEquals(questions, steps.filterIsInstance<LessonStep.Question>())
        assertTrue(steps.drop(1).dropLast(1).any { it is LessonStep.Explain })
        assertEquals(pilot.vocabulary.map { it.french } + "Bonjour !",
            explanations.flatMap { it.body }.filterNot { it.rtl }.map { it.text })
        assertEquals(pilot.vocabulary.map { it.persian } + listOf(pilot.usageNoteFa, "نکته"),
            explanations.flatMap { it.body }.filter { it.rtl }.map { it.text })

        val nonPilot = bundle.lessons.first { it.id != pilot.id }
        assertEquals(nonPilot.questions.indices.map { LessonStep.Question(it) }, lessonSteps(nonPilot, "fa"))
    }

    @Test
    fun explanationMeaningsUseTheSelectedLocaleAndPersianFallback() = runTest {
        val bundle = loadDialogueBundle({ readDialoguePreviewFixture(it) })
        val lesson = bundle.lessons.first { it.id == "fr.a1.meeting" }
        val pilot = lesson.copy(
            vocabulary = lesson.vocabulary.mapIndexed { index, pair ->
                pair.copy(persianI18n = if (index == 0) mapOf("en" to "Hello") else emptyMap())
            },
            usageNoteI18n = mapOf("en" to "Usage note"),
            grammarTips = listOf(GrammarTip(
                tipFa = "نکته",
                examplesFr = listOf("Bonjour !"),
                tipI18n = mapOf("en" to "Grammar tip"),
            )),
        )
        val lines = lessonSteps(pilot, "en").filterIsInstance<LessonStep.Explain>().flatMap { it.body }

        assertTrue(LessonStep.Line("Hello", rtl = false) in lines)
        assertTrue(LessonStep.Line(pilot.vocabulary[1].persian, rtl = true) in lines)
        assertTrue(LessonStep.Line("Usage note", rtl = false) in lines)
        assertTrue(LessonStep.Line("Grammar tip", rtl = false) in lines)
    }

    private val explanation = LessonStep.Explain(Res.string.learn_step_takeaway, emptyList())
    private val question = LessonStep.Question(0)
    private val ordered = listOf(
        DialogueQuestion("q1", reorder = ReorderExercise(
            "q1", "Je vais bien", listOf("bien", "Je", "vais"), mapOf("fa" to "مرتب کنید"),
        )),
        DialogueQuestion("q2", reorder = ReorderExercise(
            "q2", "Tu vas bien", listOf("bien", "Tu", "vas"), mapOf("fa" to "مرتب کنید"),
        )),
    )
    private val steps = listOf(explanation, question, explanation, LessonStep.Question(1))

    @Test
    fun resumesExplanationDraftWithNoQuestionId() {
        val draft = LessonQuestionDraft(answers = mapOf("q1" to "1,2,0"), step = 2)
        assertEquals(2, resolveStartStep(steps, ordered, draft.restoredFor(ordered), draft))

        val incomplete = draft.copy(answers = mapOf("q1" to "1"))
        assertEquals(1, resolveStartStep(steps, ordered, incomplete.restoredFor(ordered), incomplete))
    }

    @Test
    fun fallsBackToRestoredQuestionWhenStepIsPastEnd() {
        val draft = LessonQuestionDraft("q2", mapOf("q1" to "1,2,0"), step = steps.size)
        assertEquals(3, resolveStartStep(steps, ordered, draft.restoredFor(ordered), draft))
    }

    @Test
    fun checkedDraftResumesItsQuestionEvenWhenSavedStepIsAnExplanation() {
        val draft = LessonQuestionDraft("q1", mapOf("q1" to "1,2,0"), checked = true, step = 0)
        val restored = draft.restoredFor(ordered)
        assertTrue(restored.checked)
        assertEquals(1, resolveStartStep(steps, ordered, restored, draft))
    }

    @Test
    fun interleavesZeroExplanations() {
        assertEquals(listOf(question, LessonStep.Question(1)), interleaveLessonSteps(emptyList(), 2))
    }

    @Test
    fun interleavesMoreExplanationsThanQuestions() {
        val second = explanation.copy(body = listOf(LessonStep.Line("Second", rtl = false)))
        val third = explanation.copy(body = listOf(LessonStep.Line("Third", rtl = false)))
        assertEquals(
            listOf(explanation, second, question, third, LessonStep.Question(1)),
            interleaveLessonSteps(listOf(explanation, second, third), 2),
        )
    }

    @Test
    fun placesAllExplanationsBeforeTheOnlyQuestion() {
        assertEquals(
            listOf(explanation, explanation, question),
            interleaveLessonSteps(listOf(explanation, explanation), 1),
        )
    }

    @Test
    fun oldDraftDefaultsToFirstStep() {
        val draft = Json.decodeFromString<LessonQuestionDraft>(
            """{"questionId":"q1","answers":{"q1":"a"},"checked":true}""",
        )
        assertEquals(LessonQuestionDraft("q1", mapOf("q1" to "a"), checked = true, step = 0), draft)
    }
}
