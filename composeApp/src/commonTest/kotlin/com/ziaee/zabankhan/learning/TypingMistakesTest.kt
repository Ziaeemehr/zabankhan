package com.ziaee.zabankhan.learning

import com.ziaee.zabankhan.lang.Languages
import kotlin.test.Test
import kotlin.test.assertEquals

class TypingMistakesTest {
    private val sentence = "Non, j’habite à Lyon."
    private fun red(typed: String, expected: String = sentence) =
        typingMarks(typed, expected, Languages.FRENCH).wrong.sorted().map { typed[it] }.joinToString("")

    @Test fun everyCorrectPrefixStaysClean() {
        listOf(sentence, "non j'habite a lyon ", "NON, J'HABITE À LYON").forEach { typed ->
            for (end in 0..typed.length) assertEquals("", red(typed.take(end)), typed.take(end))
        }
    }

    @Test fun aWrongLetterIsMarkedAtOnceAndOnlyThatLetter() {
        assertEquals("p", red("Nop"))
        assertEquals("o", red("Non j'hobite"))
        assertEquals("o", red("Non j'hobite à Lyon"))
    }

    @Test fun leftOutAndExtraLettersAreMarked() {
        assertEquals("t", red("Non j'habt"))
        assertEquals("t", red("Non j'habte à Lyon"))
        assertEquals("b", red("Non j'habbite à Lyon"))
        assertEquals("n", red("Non j'habite à Lyonn"))
        assertEquals("t", red("Non j'habit à Lyon"))
    }

    @Test fun aSkippedWordDoesNotTurnTheRestRed() {
        assertEquals("L", red("Non, j'habite Lyon"))
    }

    @Test fun ligaturesAndHyphensFollowTheCheck() {
        assertEquals("", red("Ma soeur", "Ma sœur est là"))
        assertEquals("", red("Allez-", "Allez-vous bien ?"))
    }

    @Test fun digitsAreMarkedAndHyphensAreOptional() {
        assertEquals("3", red("Il a 13 pommes", "Il a 12 pommes."))
        assertEquals("p", red("Il a pommes", "Il a 12 pommes."))
        assertEquals("", red("Allez vous bien", "Allez-vous bien ?"))
    }

    @Test fun aMissingOrExtraApostropheIsMarkedAtOnce() {
        val name = "Comment tu t’appelles ?"
        for (typed in listOf("Comment tu t'appelles", "comment tu t’appelles ?")) {
            for (end in 0..typed.length) assertEquals("", red(typed.take(end), name), typed.take(end))
        }
        assertEquals("a", red("Comment tu ta", name))
        assertEquals("a", red("Comment tu tappelles", name))
        assertEquals("t", red("Comment tu t appelles", name))
        assertEquals("'", red("Comment t'u", name))
        assertEquals(setOf(5), typingMarks("I dont know", "I don't know", Languages.ENGLISH).wrong)
    }

    @Test fun aMissingOrExtraCommaMarksItsWordOnceTheNextOneBegins() {
        fun orange(typed: String) = typingMarks(typed, sentence, Languages.FRENCH).also { assertEquals(emptySet(), it.wrong) }
            .commas.sorted().map { typed[it] }.joinToString("")
        for (end in 0..sentence.length) assertEquals("", orange(sentence.take(end)))
        assertEquals("", orange("Non"))
        assertEquals("Non", orange("Non "))
        assertEquals("Non", orange("Non j'habite à Lyon"))
        assertEquals("habite,", orange("Non, j'habite, à Lyon"))
    }

    @Test fun vowelAccentsAreOrangeAndDistinctLettersAreWrong() {
        for (typed in listOf("citta", "cittá", "citta\u0301")) {
            val marks = typingMarks(typed, "città", Languages.ITALIAN)
            assertEquals(emptySet(), marks.wrong)
            assertEquals(setOf(4), marks.accents)
        }
        assertEquals(setOf(1), typingMarks("ano", "año", Languages.SPANISH).wrong)
        assertEquals(setOf(2), typingMarks("маи", "май", Languages.RUSSIAN).wrong)
        assertEquals(setOf(3), typingMarks("schon", "schön", Languages.GERMAN).accents)
    }
}
