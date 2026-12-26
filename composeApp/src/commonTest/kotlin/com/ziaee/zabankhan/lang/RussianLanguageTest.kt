package com.ziaee.zabankhan.lang

import com.ziaee.zabankhan.content.AnkiCard
import com.ziaee.zabankhan.content.mapAnkiCard
import com.ziaee.zabankhan.discover.ContentSources
import com.ziaee.zabankhan.discover.NewsSource
import com.ziaee.zabankhan.discover.WikiSource
import com.ziaee.zabankhan.learning.isolateLtrRuns
import com.ziaee.zabankhan.srs.looksLikeScript
import com.ziaee.zabankhan.translate.guessPartOfSpeech
import com.ziaee.zabankhan.watch.isSentenceEnd
import kotlin.test.*

class RussianLanguageTest {
    private val russian = Languages.RUSSIAN

    @Test fun russianSpecUsesRussianLocalesAndSpeechModels() {
        assertEquals(russian, Languages.byCode("RU"))
        assertTrue(russian in Languages.enabledLearning)
        assertTrue(russian.experimental)
        assertEquals(Script.CYRILLIC, russian.script)
        assertEquals(TextDir.LTR, russian.direction)
        assertEquals("ru-RU", russian.ttsLocale)
        assertEquals(listOf("ru-RU-SvetlanaNeural", "ru-RU-DmitryNeural"), russian.onlineVoices)
        assertEquals(46, russian.offlineSpeechModel?.downloadMb)
        assertEquals("ru_RU-irina-medium.onnx", russian.offlineTtsModel?.modelFile)
        assertEquals(67_153_308L, russian.offlineTtsModel?.sizeBytes)
        assertTrue(russian.ownDictionaryAvailable)
    }

    @Test fun cyrillicTextIsRecognisedTokenizedAndNormalized() {
        assertTrue(looksLikeScript("молоко\u0301 и ёж", Script.CYRILLIC))
        assertFalse(looksLikeScript("молоко", Script.LATIN))
        assertFalse(looksLikeScript("milk", Script.CYRILLIC))
        assertEquals(listOf("Кто-то", "пьёт", "молоко\u0301"), tokenize("Кто-то пьёт молоко\u0301.", russian).map { it.text })
        assertEquals("все молоко мой йод", normalizeForMatch("Всё молоко\u0301 мой и\u0306од", russian))
        assertNotEquals(normalizeForMatch("мои", russian), normalizeForMatch("мой", russian))
        assertEquals("verb", guessPartOfSpeech("Я пью воду.", "пью", "ru"))
    }

    @Test fun sentencesKeepRussianAbbreviationsTogether() {
        val sentences = listOf("В 2020 г. он жил на ул. Мира, д. 5.", "Книги, тетради и т. д. лежат тут.", "Это, т. е. всё.")
        val text = sentences.joinToString(" ")
        assertEquals(sentences, splitSentences(text, russian).map { text.substring(it) })
        assertFalse(isSentenceEnd("Это, т.", "е. всё", russian))
        assertFalse(isSentenceEnd("На ул.", "Мира тихо", russian))
        assertTrue(isSentenceEnd("Я дома.", "Потом уйду.", russian))
    }

    @Test fun persianRunsAndReversedAnkiCardsHandleCyrillic() {
        assertEquals("واژهٔ \u2066дом\u2069 یعنی خانه", isolateLtrRuns("واژهٔ дом یعنی خانه"))
        val card = assertNotNull(mapAnkiCard(AnkiCard("d", "خانه", "дом", 0, 0, 0, 0, 0), russian, "fa"))
        assertEquals("дом", card.word)
        assertEquals("خانه", card.meaning)
    }

    @Test fun discoveryIncludesRussianNewsAndWikis() {
        val sources = ContentSources.forLanguage(russian)
        val categories = sources.filterIsInstance<NewsSource>().flatMap { it.categories }
        assertTrue(categories.containsAll(listOf("sports", "cooking", "culture", "science")))
        assertEquals(setOf("ru.wikipedia.org", "ru.wikisource.org"), sources.filterIsInstance<WikiSource>().map { it.host }.toSet())
    }

    @Test fun allRussianDownloadsComeFromOneRepository() {
        val repo = "https://ziaeemehr.github.io/zabankhan-langs/"
        assertEquals(listOf(repo, repo, repo), listOf(russian.learnBase, russian.dictionaryBase, learnBase("ru")))
    }
}
