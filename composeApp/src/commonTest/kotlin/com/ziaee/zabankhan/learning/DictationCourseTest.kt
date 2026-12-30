package com.ziaee.zabankhan.learning

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DictationCourseTest {
    private fun sentence(id: String) = DictationCourseSentence("Phrase $id.", id, 1000, 2000, mapOf("fa" to "جمله"))
    private fun lesson(id: String, level: String) = DictationLesson(id, level, id, sentences = listOf(sentence("$id-1"), sentence("$id-2")))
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

    @Test fun everySentenceHasARecordingEvenAnOlderSavedMistake() {
        val sentence = course.lessons.first().session("fa").sentences[1]
        assertEquals("a.2", sentence.clip)
        assertEquals("a.2", course.withRecording(sentence.copy(clip = "")).clip)
        val other = sentence.copy(videoId = "unknown", clip = "")
        assertEquals(other, course.withRecording(other))
    }

    @Test fun waitsForAMeaningThatIsNotPrepared() {
        assertEquals(emptySet(), course.lessons.first().session("fa").pendingMeanings)
        assertEquals(2, course.lessons.first().session("en").pendingMeanings.size)
    }

    @Test fun lessonsOnWordsThatSoundAlikeCountAccents() {
        assertEquals(true, DictationOptions().forLesson("fr.a1.trap.a").strictAccents)
        assertEquals(false, DictationOptions().forLesson("fr.a1.greet").strictAccents)
        assertEquals(true, DictationOptions(strictAccents = true).forLesson("fr.a1.greet").strictAccents)
    }

    @Test fun everyLetterHasItsOwnKeySound() {
        assertEquals(26, ('a'..'z').map { keyClip(it) }.toSet().size)
        assertEquals(32, ('а'..'я').map { keyClip(it) }.toSet().size)
        assertEquals(keyClip('e'), keyClip('E'))
        val others = listOf(keyClip(' '), keyClip(' ', even = true), keyClip(null))
        assertEquals(listOf(32, 33, 34), others)
    }
}
