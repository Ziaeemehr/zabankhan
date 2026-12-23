package com.ziaee.zabankhan.watch

import kotlin.test.*

class ActiveClauseTest {
    private val source = "Ça serait l'objectif. Tout serait préparé."
    private val translation = "این هدف خواهد بود. همه چیز آماده می‌شود."

    @Test fun clauseFollowsTheElapsedTime() {
        assertEquals("Ça serait l'objectif.", source.substring(clauseRangeAt(source, 0f)))
        assertEquals("Tout serait préparé.", source.substring(clauseRangeAt(source, 1f)))
        assertEquals("Oui, merci", "Oui, merci".substring(clauseRangeAt("Oui, merci", .9f)))
    }

    @Test fun matchingSentencesMapToEachOther() {
        assertEquals("این هدف خواهد بود.", translation.substring(translationRange(source, clauseRangeAt(source, 0f), translation)!!))
        assertEquals("همه چیز آماده می‌شود.", translation.substring(translationRange(source, clauseRangeAt(source, 1f), translation)!!))
    }

    @Test fun cuesWithoutPunctuationPartitionTheTranslationAtWords() {
        val text = "one two three four five six"
        val meaning = "یک دو سه چهار پنج شش"
        val first = translationRange(text, 0 until 13, meaning)!!
        val second = translationRange(text, 14 until text.length, meaning)!!
        assertEquals(meaning, meaning.substring(first) + " " + meaning.substring(second))
    }

    @Test fun wholeSourceCoversWholeTranslationAndMissingTextHasNoRange() {
        assertEquals(translation.indices, translationRange(source, source.indices, translation))
        assertNull(translationRange(source, source.indices, " "))
        assertNull(translationRange("", IntRange.EMPTY, translation))
    }
}
