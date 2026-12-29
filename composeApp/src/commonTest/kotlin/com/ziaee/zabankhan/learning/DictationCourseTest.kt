package com.ziaee.zabankhan.learning

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DictationCourseTest {
    private fun sentence(id: String) = DictationCourseSentence("Phrase $id.", id, 1000, 2000, mapOf("fa" to "جمله"))
    private fun lesson(id: String, level: String) = DictationLesson(id, level, id, sentences = listOf(sentence("$id-1"), sentence("$id-2")), spares = listOf(sentence("$id-3")))
    private val course = DictationCourse(listOf(lesson("a", "A1"), lesson("b", "A1"), lesson("c", "B1")))

    @Test fun suggestsTheFirstLessonLeftInTheLevel() {
        assertEquals("a", course.suggested("A1", emptySet())?.id)
        assertEquals("b", course.suggested("A1", setOf("a"))?.id)
        assertNull(course.suggested("A1", setOf("a", "b")))
        assertEquals("b", course.after("a")?.id)
        assertNull(course.after("b"), "the next lesson stays in the level")
    }

    @Test fun usesTheNearestLevelBelow() {
        assertEquals("A1", course.levelFor("A2"))
        assertEquals("B1", course.levelFor("C1"))
        assertEquals("A1", course.levelFor(null))
        assertNull(DictationCourse().levelFor("A1"))
    }

    @Test fun aSpareReplacesAnUnplayableVideoOnlyBeforeWriting() {
        val session = course.lessons.first().session("fa")
        assertEquals(listOf("a-3", "a-2"), session.replaceUnplayable().sentences.map { it.videoId })
        assertEquals(emptyList(), session.replaceUnplayable().spares)
        val writing = session.next(true).next(true)
        assertEquals(DictationRound.HEAR, writing.round)
        assertEquals(writing, writing.replaceUnplayable())
    }

    @Test fun waitsForAMeaningThatIsNotPrepared() {
        assertEquals(emptySet(), course.lessons.first().session("fa").pendingMeanings)
        assertEquals(2, course.lessons.first().session("en").pendingMeanings.size)
    }
}
