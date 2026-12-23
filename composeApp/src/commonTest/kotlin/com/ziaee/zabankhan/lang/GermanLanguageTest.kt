package com.ziaee.zabankhan.lang

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GermanLanguageTest {
    @Test fun germanIsVisibleAndSelectableOnlyWhenTheDebugFlagIsSet() {
        val oldAssets = DebugPilot.assets
        val oldGermanEnabled = DebugPilot.germanEnabled
        try {
            DebugPilot.assets = { null }
            DebugPilot.germanEnabled = false
            assertTrue(Languages.GERMAN in Languages.all)
            assertTrue(Languages.GERMAN in Languages.learnable)
            assertEquals(listOf(Languages.FRENCH, Languages.ENGLISH), Languages.visibleLearning)
            assertEquals(Languages.visibleLearning, Languages.enabledLearning)

            DebugPilot.germanEnabled = true
            assertTrue(Languages.GERMAN in Languages.visibleLearning)
            assertTrue(Languages.GERMAN in Languages.enabledLearning)
            DebugPilot.assets = null
            assertEquals(listOf(Languages.FRENCH, Languages.GERMAN), Languages.enabledLearning)
        } finally {
            DebugPilot.assets = oldAssets
            DebugPilot.germanEnabled = oldGermanEnabled
        }
    }

    @Test fun germanSpecUsesGermanLocalesAndSpeechModels() {
        val german = Languages.GERMAN
        assertEquals(german, Languages.byCode("DE"))
        assertEquals("German", german.englishName)
        assertEquals("Deutsch", german.nativeName)
        assertEquals(Script.LATIN, german.script)
        assertEquals(TextDir.LTR, german.direction)
        assertEquals("de-DE", german.ttsLocale)
        assertEquals("de-DE", german.sttLocale)
        assertTrue(german.elisionPrefixes.isEmpty())
        assertEquals(setOf("de-DE", "de-AT", "de-CH"), german.onlineVoices.map { it.substringBeforeLast('-') }.toSet())
        assertEquals(46, german.offlineSpeechModel?.downloadMb)
        assertEquals("thorsten", german.offlineTtsModel?.voiceId)
        assertTrue(german.ownDictionaryAvailable)
        assertNull(german.monolingualPackId)
        assertNull(german.learnerPackId)
    }

    @Test fun germanOrdinalsDoNotEndASentence() {
        fun split(text: String) = splitSentences(text, Languages.GERMAN).map { text.substring(it) }
        for (sentence in listOf("Das war im 19. Jahrhundert.", "Sie wohnt im 2. Stock.", "Heute ist der 3. Mai.")) {
            assertEquals(listOf(sentence), split(sentence))
        }
        assertEquals(listOf("Ich bin 19.", "Du bist 20."), split("Ich bin 19. Du bist 20."))
    }
}
