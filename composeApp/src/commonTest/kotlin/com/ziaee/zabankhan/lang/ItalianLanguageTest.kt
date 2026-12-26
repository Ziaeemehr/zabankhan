package com.ziaee.zabankhan.lang

import com.ziaee.zabankhan.discover.ContentSources
import com.ziaee.zabankhan.discover.NewsSource
import com.ziaee.zabankhan.discover.WikiSource
import com.ziaee.zabankhan.translate.guessPartOfSpeech
import com.ziaee.zabankhan.watch.IdiomEntry
import com.ziaee.zabankhan.watch.IdiomMatcher
import com.ziaee.zabankhan.watch.InMemoryIdiomLexicon
import com.ziaee.zabankhan.watch.isSentenceEnd
import kotlin.test.*

class ItalianLanguageTest {
    private val italian = Languages.ITALIAN

    @Test fun italianSpecUsesItalyLocalesAndSpeechModels() {
        assertEquals(italian, Languages.byCode("IT"))
        assertTrue(italian in Languages.enabledLearning)
        assertTrue(italian.experimental)
        assertEquals("Italian", italian.englishName)
        assertEquals("Italiano", italian.nativeName)
        assertEquals(Script.LATIN, italian.script)
        assertEquals(TextDir.LTR, italian.direction)
        assertEquals("it-IT", italian.ttsLocale)
        assertEquals("it-IT", italian.sttLocale)
        assertEquals(listOf("it-IT-IsabellaNeural", "it-IT-DiegoNeural", "it-IT-ElsaNeural", "it-IT-GiuseppeMultilingualNeural"), italian.onlineVoices)
        assertEquals("vosk-model-small-it-0.22", italian.offlineSpeechModel?.name)
        assertEquals(48, italian.offlineSpeechModel?.downloadMb)
        val tts = assertNotNull(italian.offlineTtsModel)
        assertEquals("vits-piper-it_IT-paola-medium", tts.dirName)
        assertEquals("it_IT-paola-medium.onnx", tts.modelFile)
        assertEquals(67_221_173L, tts.sizeBytes)
        assertTrue(italian.ownDictionaryAvailable)
        assertNull(italian.monolingualPackId)
        assertNull(italian.learnerPackId)
    }

    @Test fun elisionsResolveToContentWordsWithOriginalOffsets() {
        for (apostrophe in listOf('\'', '’')) {
            val text = "l${apostrophe}amico un${apostrophe}amica dell${apostrophe}acqua c${apostrophe}è dov${apostrophe}è quest${apostrophe}anno"
            val tokens = tokenize(text, italian)
            assertEquals(listOf("amico", "amica", "acqua", "è", "è", "anno"), tokens.map { it.text })
            assertEquals(tokens.map { it.text }, tokens.map { text.substring(it.start, it.end) })
            assertEquals(tokens, tokenizeSurface(text, italian).map { wordAt(text, it.start, italian) })
        }
        assertEquals("è é à ì ò ù", normalizeForMatch("E\u0300 E\u0301 A\u0300 I\u0300 O\u0300 U\u0300", italian))
        assertEquals("noun", guessPartOfSpeech("Bevo l’acqua.", "acqua", "it"))
        assertEquals("verb", guessPartOfSpeech("Io parto oggi.", "parto", "it-IT"))
    }

    @Test fun sentencesKeepAbbreviationsTogether() {
        val sentences = listOf("La sig.ra Bianchi parla col dott. Rossi.", "Vedi p.es. l’art. 3.", "Era il 44 a.C. a Roma.")
        val text = sentences.joinToString(" ")
        assertEquals(sentences, splitSentences(text, italian).map { text.substring(it) })
        assertFalse(isSentenceEnd("La sig.", "ra Bianchi", italian))
        assertFalse(isSentenceEnd("Pensa p.", "es. a Roma", italian))
        assertFalse(isSentenceEnd("Nel 44 a.", "C. a Roma", italian))
        assertFalse(isSentenceEnd("Nel 44 a.C.", "a Roma", italian))
        assertTrue(isSentenceEnd("Fu scritto a Roma.", "Poi sparì.", italian))
    }

    @Test fun idiomsAllowAnItalianAdverbBetweenVerbAndObject() {
        val lexicon = InMemoryIdiomLexicon(listOf(IdiomEntry("prendere tempo", "verb", "buy time", italian)))
        val matcher = IdiomMatcher(lexicon, italian)
        assertEquals("prendere tempo", matcher.match("Devo prendere ancora tempo.").single().expression)
        assertTrue(matcher.match("Devo prendere altro tempo.").isEmpty())
    }

    @Test fun discoveryIncludesItalianNewsAndWikis() {
        val sources = ContentSources.forLanguage(italian)
        val news = sources.filterIsInstance<NewsSource>()
        assertTrue(setOf("ANSA", "Il Post", "Rai News").all { name -> news.any { it.name == name } })
        assertTrue(news.flatMap { it.categories }.containsAll(listOf("sports", "cooking", "culture", "science")))
        assertEquals(setOf("it.vikidia.org", "it.wikipedia.org", "it.wikisource.org"), sources.filterIsInstance<WikiSource>().map { it.host }.toSet())
    }

    @Test fun allItalianDownloadsComeFromOneRepository() {
        val repo = "https://ziaeemehr.github.io/zabankhan-langs/"
        assertEquals(listOf(repo, repo, repo), listOf(italian.learnBase, italian.dictionaryBase, learnBase("it")))
        assertEquals("https://ziaeemehr.github.io/zabankhan-learn/", Languages.SPANISH.learnBase)
        assertEquals("https://ziaeemehr.github.io/zabankhan-dict/", Languages.SPANISH.dictionaryBase)
        assertEquals("https://ziaeemehr.github.io/zabankhan-learn/", learnBase("a2"))
    }
}
