package com.ziaee.zabankhan.learning

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class AdaptivePracticeTest {
    private suspend fun lesson() = loadDialogueBundle({ readDialoguePreviewFixture(it) }).lessons.first { it.id == "fr.a1.meeting" }

    @Test
    fun pilotGrammarQuestionsParseWithNoteIds() = runTest {
        val grammar = lesson().questions.filter { it.noteId != null }
        assertEquals(3, grammar.size)
        assertTrue(grammar.all { it.isGrammar && it.noteId == "interrogation" })
    }

    @Test
    fun noteIdNeedsGrammarSkill() = runTest {
        val q = lesson().questions.first { it.noteId != null }
        assertFailsWith<IllegalArgumentException> { q.copy(skill = SKILL_COMPREHENSION) }
        assertFailsWith<IllegalArgumentException> { q.copy(noteId = " ") }
    }

    @Test
    fun weakTopicsCountWrongGrammarAnswersOnly() = runTest {
        val lesson = lesson()
        val questions = lesson.questions.sortedBy { it.isGrammar }
        val steps = lessonSteps(lesson, "fa")
        val grammarSteps = steps.withIndex().filter { (_, s) -> s is LessonStep.Comprehension && questions[s.index].noteId != null }.map { it.index }
        val otherWrong = steps.indexOfFirst { it is LessonStep.Comprehension && questions[it.index].noteId == null }
        val none = steps.indices.associateWith { true }
        assertEquals(emptyList(), weakTopics(steps, none, questions))
        val wrong = none + grammarSteps.take(2).associateWith { false } + (otherWrong to false)
        assertEquals(listOf(WeakTopic("interrogation", 2)), weakTopics(steps, wrong, questions))
    }

    @Test
    fun practiceSetPrefersOtherLessonsDropsRepeatedIdsAndCapsAtFive() = runTest {
        val own = lesson().questions.filter { it.noteId == "interrogation" }
        assertEquals(own.map { it.id }, practiceSet("interrogation", emptyList(), own).map { it.id })
        assertEquals(emptyList(), practiceSet("other", own, own))
        assertEquals(own.size, practiceSet("interrogation", own, own).size)
        assertTrue(practiceSet("interrogation", own + own, own).size <= PRACTICE_SET_SIZE)
    }
}
