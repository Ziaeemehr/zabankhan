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
}
