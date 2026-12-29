package com.ziaee.zabankhan.learning

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RetellPromptTest {
    @Test
    fun promptIncludesLessonAndChoosesExplanationLanguage() {
        val lesson = DialoguePreviewLesson(
            id = "lesson.one", targetLanguage = "fr", titleFr = "Au marché", objectiveFr = "Acheter des fruits",
            turns = (1..6).map { DialogueTurn("t$it", if (it % 2 == 0) "Marie" else "Paul", "Line $it is good", "خط $it") },
            vocabulary = (1..4).map { VocabularyPair("mot$it", "واژه$it") }, usageNoteFa = "یادداشت",
            questions = listOf(
                DialogueQuestion("q1", reorder = ReorderExercise("q1", "Line 1 is good", listOf("is", "Line", "1", "good"), mapOf("fa" to "مرتب"))),
                DialogueQuestion("q2", reorder = ReorderExercise("q2", "Line 2 is good", listOf("is", "Line", "2", "good"), mapOf("fa" to "مرتب"))),
            ), generation = "llm", status = "draft", unitId = "unit.one", order = 1,
        )

        val persian = retellPrompt(lesson, "fa-IR")
        assertTrue(persian.contains("Au marché"))
        lesson.turns.forEach { assertTrue(persian.contains("${it.speaker}: ${it.french}")) }
        assertTrue(persian.contains("Persian"))
        assertFalse(retellPrompt(lesson, "en").contains("Persian"))

        val withAnswer = retellPrompt(lesson, "fa-IR", " Paul achète des pommes ")
        assertTrue("Paul achète des pommes" in withAnswer && "Au marché" in withAnswer && "Persian" in withAnswer)
        assertFalse("Ask the learner" in withAnswer)
        assertFalse("Ask the learner" in retellContext(lesson))
    }
}
