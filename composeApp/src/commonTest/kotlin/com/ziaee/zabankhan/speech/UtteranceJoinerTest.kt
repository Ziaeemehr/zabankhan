package com.ziaee.zabankhan.speech

import kotlin.test.Test
import kotlin.test.assertEquals

class UtteranceJoinerTest {
    private fun join(vararg results: Pair<String, Boolean>) = UtteranceJoiner().apply { results.forEach { (text, ended) -> add(text, ended) } }.text

    @Test fun restartAfterAPauseKeepsTheFirstSentence() {
        assertEquals("Lina va au marché Elle achète", join("Lina va" to false, "Lina va au marché" to true, "Elle" to false, "Elle achète" to false))
        assertEquals("Lina va au marché Elle achète", join("Lina va au marché" to false, "Elle" to false, "Elle achète" to false))
    }

    @Test fun growingTranscriptionIsNotRepeated() {
        assertEquals("Lina va au marché. Elle achète", join("Lina va au marché" to true, "Lina va au marché. Elle achète" to false))
        assertEquals("Lina va au marché", join("Lina va au" to false, "Lina va au marché" to true, "Lina va au marché" to true))
    }
}
