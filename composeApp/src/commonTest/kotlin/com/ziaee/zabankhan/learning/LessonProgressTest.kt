package com.ziaee.zabankhan.learning

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LessonProgressTest {
    // The built-in starter has two lessons; a third copy keeps the ordering cases meaningful.
    private suspend fun ordered() = loadDialogueBundle({ readDialoguePreviewFixture(it) }).orderedLessons("fr", "A1")
        .let { it + it.last().copy(id = "${it.last().id}.extra", order = it.last().order + 1) }

    @Test
    fun resumePrefersStartedLessonThenFirstOpenOne() = kotlinx.coroutines.test.runTest {
        val lessons = ordered()
        assertTrue(lessons.size >= 3)
        val done = LessonState(100, true)
        val open = LessonState(0, false)
        assertEquals(lessons[0].id, resumeLesson(lessons, { 0 }) { open }?.id)
        assertEquals(lessons[1].id, resumeLesson(lessons, { 0 }) { if (it.id == lessons[0].id) done else open }?.id)
        assertEquals(lessons[2].id, resumeLesson(lessons, { if (it.id == lessons[2].id) 40 else 0 }) { open }?.id)
        assertNull(resumeLesson(lessons, { 100 }) { done })
    }

    @Test
    fun learningPathRequiresAPerfectScoreBeforeTheNextLesson() = kotlinx.coroutines.test.runTest {
        val bundle = loadDialogueBundle({ readDialoguePreviewFixture(it) })
        val lessons = bundle.orderedLessons("fr", "A1")
        val first = lessons.first()
        val second = lessons[1]
        assertTrue(second.id !in bundle.pathAccess("fr", "A1", emptyMap(), emptyMap()).lessons)
        val scores = mapOf(first.id to first.questions.size)
        val unit = bundle.unitsFor("fr", "A1").first()
        val recaps = if (first.unitId == second.unitId) emptyMap() else mapOf(
            unitReviewScoreKey("fr", unit.id) to unitReviewQuestions(bundle, "fr", unit).size,
            levelAssessmentScoreKey("fr", "A1", midcourse = true) to levelAssessmentQuestions(bundle, "fr", "A1", midcourse = true).size,
        )
        assertTrue(second.id in bundle.pathAccess("fr", "A1", scores, recaps).lessons)
    }

    @Test
    fun nextLessonFollowsOrderAndEndsAtLast() = kotlinx.coroutines.test.runTest {
        val lessons = ordered()
        assertEquals(lessons[1].id, nextLessonAfter(lessons, lessons[0].id)?.id)
        assertNull(nextLessonAfter(lessons, lessons.last().id))
        assertNull(nextLessonAfter(lessons, "missing"))
    }
}

class MergeBestTest {
    @Test
    fun keepsMaxPerIdAndUnionsKeys() {
        assertEquals(mapOf("a" to 2, "b" to 3, "c" to 1), mergeBest(mapOf("a" to 2, "b" to 1), mapOf("a" to 1, "b" to 3, "c" to 1)))
        assertEquals(emptyMap(), mergeBest(emptyMap(), emptyMap()))
    }
}

class LearnLevelRowsTest {
    @kotlin.test.Test
    fun ordersLevelsAndMarksCatalogOnly() {
        kotlin.test.assertEquals(
            listOf("A1" to true, "A2" to false, "B1" to true),
            learnLevelRows(setOf("B1", "A1"), setOf("B1", "A2", "C2").minus("C2")),
        )
        kotlin.test.assertEquals(emptyList(), learnLevelRows(emptySet(), emptySet()))
    }
}
