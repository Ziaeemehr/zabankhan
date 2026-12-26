package com.ziaee.zabankhan.learning

import com.ziaee.zabankhan.lang.Languages
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AlphabetTest {
    private val codes = listOf("ru", "it", "es", "de", "fr", "en")
    private fun lesson(code: String) = parseAlphabetLesson(readDialoguePreviewFixture("../alphabet/$code/lesson.json"))

    @Test
    fun everyLessonIsCompleteAndEveryQuizIsAnswerable() {
        codes.forEach { code ->
            assertTrue(hasAlphabetLesson(code))
            val lesson = lesson(code)
            assertEquals(if (code == "ru") 4 else 1, lesson.stations.size, code)
            lesson.stations.flatten().forEach { card ->
                assertNotNull(alphabetHighlight(card), "$code ${card.upper} is not in ${card.word}")
                listOf(card.fa, card.en).forEach { assertTrue(it.sound.isNotBlank() && it.meaning.isNotBlank(), "$code ${card.upper}") }
            }
            lesson.stations.forEach { station ->
                repeat(50) { seed ->
                    val rounds = alphabetQuiz(station, Random(seed))
                    assertEquals(ALPHABET_ROUNDS, rounds.map { it.answer.quizAnswer }.toSet().size)
                    rounds.forEach { round ->
                        assertEquals(4, round.options.map { it.quizAnswer }.toSet().size)
                        assertTrue(round.answer in round.options)
                        assertTrue(round.options.none { it.upper == "Щ" })
                    }
                }
            }
        }
        assertEquals("абвгдеёжзийклмнопрстуфхцчшщъыьэюя".toList(), lesson("ru").letters.map { it.letter.last() })
    }

    @Test
    fun highlightsTheTaughtSpelling() {
        fun part(code: String, upper: String) = lesson(code).stations.flatten().first { it.upper == upper }
            .let { it.word.substring(assertNotNull(alphabetHighlight(it))) }
        assertEquals("sc", part("it", "SC + e, i"))
        assertEquals("tt", part("it", "TT, NN, LL"))
        assertEquals("an", part("fr", "AN, EN"))
        assertEquals("Ä", part("de", "Ä"))
        assertEquals("ь", part("ru", "Ь"))
    }

    @Test
    fun persianIsNeverTaught() = assertNull(Languages.PERSIAN.code.takeIf(::hasAlphabetLesson))
}
