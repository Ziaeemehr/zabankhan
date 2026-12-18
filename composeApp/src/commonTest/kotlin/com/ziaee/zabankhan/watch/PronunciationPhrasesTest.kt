package com.ziaee.zabankhan.watch

import com.ziaee.zabankhan.lang.Languages
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PronunciationPhrasesTest {
    private val phrases = PronunciationPhrases(mapOf("en fait" to 5, "je ne sais pas" to 9, "sais pas" to 2, "chair de" to 7))

    @Test fun picksTheLongestPhraseAndReturnsItsSourceRange() {
        val text = "Alors, je ne sais pas vraiment."
        val range = phrases.suggest(text, Languages.FRENCH)!!
        assertEquals("je ne sais pas", text.substring(range))
    }

    @Test fun matchesAcrossAccentsAndCase() {
        val text = "EN FAIT, c'est bon"
        assertEquals("EN FAIT", text.substring(phrases.suggest(text, Languages.FRENCH)!!))
    }

    @Test fun neverCrossesASentenceBoundary() {
        assertNull(phrases.suggest("C'est en. Fait nouveau", Languages.FRENCH))
    }
}
