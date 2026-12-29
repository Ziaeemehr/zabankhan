package com.ziaee.zabankhan.learning

import com.ziaee.zabankhan.lang.Languages
import kotlin.test.Test
import kotlin.test.assertEquals

class TypingMistakesTest {
    private val sentence = "Non, j’habite à Lyon."
    private fun red(typed: String, expected: String = sentence) =
        typingMistakes(typed, expected, Languages.FRENCH).sorted().map { typed[it] }.joinToString("")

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
}
