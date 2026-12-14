package com.ziaee.zabankhan.lang

import kotlin.test.Test
import kotlin.test.assertEquals

class EnglishReadingTest {
    private val en = Languages.ENGLISH
    private fun words(t: String) = tokenizeSurface(t, en).map { it.text }
    private fun sentences(t: String) = splitSentences(t, en).map { t.substring(it) }

    @Test fun keepsContractionsWhole() {
        assertEquals(listOf("don't", "it's"), words("don't it's"))
    }

    @Test fun keepsCurlyApostrophes() {
        assertEquals(listOf("don’t", "it’s"), words("don’t it’s"))
    }

    @Test fun keepsHyphenatedWords() {
        assertEquals(listOf("well-known", "state-of-the-art", "idea"), words("well-known state-of-the-art idea"))
    }

    @Test fun abbreviationDotsAreNotWordPart() {
        assertEquals(listOf("U", "S"), words("U.S."))
    }

    @Test fun doesNotSplitAfterTitleAbbreviation() {
        assertEquals(listOf("Dr. Smith went home.", "He didn't stay."), sentences("Dr. Smith went home. He didn't stay."))
    }

    @Test fun doesNotSplitInsideUsAbbreviation() {
        assertEquals(listOf("He lives in the U.S. now.", "Fine."), sentences("He lives in the U.S. now. Fine."))
    }

    @Test fun splitsPlainSentencesWithCurlyQuotes() {
        assertEquals(listOf("She said “no.”", "Then left."), sentences("She said “no.” Then left."))
    }

    @Test fun chunksEnglishParagraphs() {
        assertEquals(listOf("Dr. Smith went home. He didn't stay.", "It’s well-known."),
            TextChunker.chunk("Dr. Smith went home. He didn't stay.\n\nIt’s well-known.", en))
    }
}
