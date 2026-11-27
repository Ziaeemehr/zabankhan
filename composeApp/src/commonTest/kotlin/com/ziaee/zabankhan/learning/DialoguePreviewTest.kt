package com.ziaee.zabankhan.learning

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal expect fun readDialoguePreviewFixture(): String

class DialoguePreviewTest {
    private suspend fun bundle() = DialoguePreviewBundle.fromJson(
        readDialoguePreviewFixture()
    )

    @Test
    fun bundledPreviewHasValidDraftLessonsAndFiltersByTargetLanguage() = kotlinx.coroutines.test.runTest {
        val bundle = bundle()
        assertTrue(bundle.lessons.isNotEmpty())
        assertTrue(bundle.lessons.all { it.generation == "llm" && it.status == "draft" })
        assertEquals(bundle.lessons.count { it.targetLanguage == "fr" }, bundle.forLanguage("fr").size)
        assertTrue(bundle.forLanguage("fr").all { it.targetLanguage == "fr" })
        assertTrue(bundle.forLanguage("de").isEmpty())
        bundle.lessons.forEach { lesson ->
            assertTrue(lesson.turns.size in 6..10)
            assertEquals(lesson.turns.size, lesson.turns.map { it.id }.toSet().size)
            assertTrue(lesson.turns.all { it.speaker.isNotBlank() && it.french.isNotBlank() && it.persian.isNotBlank() })
            assertTrue(lesson.vocabulary.size in 4..6)
            assertEquals(2, lesson.questions.size)
            assertTrue(lesson.usageNoteFa.isNotBlank())
            lesson.questions.forEach { question ->
                val exercise = question.exercise
                assertEquals(lesson.targetLanguage, exercise.targetLanguage)
                assertTrue(lesson.turns.any { exercise.stimulus in it.french })
                assertEquals(1, exercise.options.keys.count { exercise.evaluate(it)?.isCorrect == true })
                assertTrue(exercise.options.keys.all { requireNotNull(exercise.evaluate(it)).feedback.isNotBlank() })
            }
        }
    }

    @Test
    fun rejectsInvalidEvidenceAndAcceptedOptionKeysAndScoresWithFeedback() = kotlinx.coroutines.test.runTest {
        val raw = readDialoguePreviewFixture()
        val valid = bundle().lessons.first().questions.first()
        val correct = valid.exercise.options.keys.first { valid.exercise.evaluate(it)?.isCorrect == true }
        assertTrue(requireNotNull(valid.exercise.evaluate(correct)).feedback.isNotBlank())
        assertNull(valid.exercise.evaluate("unknown"))
        val wrong = valid.exercise.options.keys.first { valid.exercise.evaluate(it)?.isCorrect == false }
        assertFalse(requireNotNull(valid.exercise.evaluate(wrong)).isCorrect)
        assertFailsWith<IllegalArgumentException> {
            DialoguePreviewBundle.fromJson(raw.replaceFirst(Regex("\"acceptedOptionIds\"\\s*:\\s*\\[\\s*\""), "\"acceptedOptionIds\":[\"missing_"))
        }
        val evidence = Regex("\"evidence\"\\s*:\\s*\"([^\"]+)\"").find(raw)?.groupValues?.get(1)
        assertTrue(evidence != null)
        assertFailsWith<IllegalArgumentException> {
            DialoguePreviewBundle.fromJson(raw.replaceFirst(Regex("\"evidence\"\\s*:\\s*\"${Regex.escape(evidence!!)}\""), "\"evidence\":\"not present in dialogue\""))
        }
    }

    @Test
    fun groupsLessonsIntoUnitsAndRejectsUnknownUnit() = kotlinx.coroutines.test.runTest {
        val bundle = bundle()
        val units = bundle.unitsFor("fr", "A1")
        assertTrue(units.isNotEmpty())
        assertEquals(bundle.forLanguage("fr").size, units.sumOf { bundle.lessonsIn("fr", it.id).size })
        assertEquals(bundle.lessonsIn("fr", units.first().id).map { it.order }.sorted(), bundle.lessonsIn("fr", units.first().id).map { it.order })
        assertFailsWith<IllegalArgumentException> {
            DialoguePreviewBundle.fromJson(readDialoguePreviewFixture().replaceFirst("\"unitId\": \"fr.a1.u1\"", "\"unitId\": \"fr.a1.nope\""))
        }
    }

    @Test
    fun lessonMarkdownStartsWithCoverImageOnlyWhenCoverIsSet() = kotlinx.coroutines.test.runTest {
        val lesson = bundle().lessons.first { it.cover != null }
        assertTrue(lesson.asMarkdown().startsWith("![](epubimg:lessoncover:${lesson.cover})"))
        assertFalse(lesson.copy(cover = null).asMarkdown().contains("!["))
    }

    @Test
    fun lessonScoreCombinesReadingAndAnswers() = kotlinx.coroutines.test.runTest {
        assertEquals(0, lessonScore(0, 0, 2))
        assertEquals(25, lessonScore(0, 1, 2))
        assertEquals(50, lessonScore(100, 0, 2))
        assertEquals(75, lessonScore(50, 2, 2))
        assertEquals(100, lessonScore(100, 2, 2))
        assertEquals(50, lessonScore(100, 9, 2).let { it - 50 })
        assertFalse(lessonComplete(100, 1, 2))
        assertFalse(lessonComplete(99, 2, 2))
        assertTrue(lessonComplete(100, 2, 2))
        assertEquals(GroupProgress(50, 1, 2), groupProgress(listOf(LessonState(100, true), LessonState(0, false))))
    }

    @Test
    fun scoresSelectedAnswers() = kotlinx.coroutines.test.runTest {
        val questions = bundle().lessons.first().questions
        val right = questions.associate { q -> q.id to q.exercise.options.keys.first { q.exercise.evaluate(it)?.isCorrect == true } }
        val wrong = questions.associate { q -> q.id to q.exercise.options.keys.first { q.exercise.evaluate(it)?.isCorrect == false } }
        assertEquals(2, scoreAnswers(questions, right))
        assertEquals(0, scoreAnswers(questions, wrong))
        assertEquals(1, scoreAnswers(questions, right - questions.last().id))
    }

    @Test
    fun rejectsInconsistentUnitStructure() = kotlinx.coroutines.test.runTest {
        val b = bundle()
        val unit = b.units.first()
        val inUnit = b.lessons.filter { it.unitId == unit.id }
        assertFailsWith<IllegalArgumentException> {
            DialoguePreviewBundle(b.units.map { if (it.id == unit.id) it.copy(level = "A2") else it }, b.lessons)
        }
        assertFailsWith<IllegalArgumentException> {
            DialoguePreviewBundle(b.units, b.lessons.map { if (it.id == inUnit[1].id) it.copy(order = inUnit[0].order) else it })
        }
        assertFailsWith<IllegalArgumentException> {
            DialoguePreviewBundle(b.units, b.lessons.filter { it.unitId != unit.id })
        }
        assertFailsWith<IllegalArgumentException> {
            DialoguePreviewBundle(b.units + unit.copy(id = unit.id), b.lessons)
        }
    }

    @Test
    fun levelProgressAggregatesUnitsAndLessons() = kotlinx.coroutines.test.runTest {
        val b = bundle()
        val firstUnit = b.units.first().id
        val progress = b.levelProgress("fr", "A1") { lesson ->
            if (lesson.unitId == firstUnit) LessonState(100, true) else LessonState(0, false)
        }
        val inFirst = b.lessons.count { it.unitId == firstUnit }
        assertEquals(inFirst, progress.lessons.completed)
        assertEquals(b.lessons.size, progress.lessons.total)
        assertEquals(1, progress.units.completed)
        assertEquals(b.units.size, progress.units.total)
        assertEquals(100 * inFirst / b.lessons.size, progress.lessons.score)
        assertEquals(GroupProgress(0, 0, 0), groupProgress(emptyList()))
    }
}
