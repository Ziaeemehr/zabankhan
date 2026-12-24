package com.ziaee.zabankhan.lang

import com.ziaee.zabankhan.translate.guessPartOfSpeech
import com.ziaee.zabankhan.watch.isSentenceEnd
import kotlin.test.*

class SpanishLanguageTest {
    private val spanish = Languages.SPANISH

    @Test fun spanishSpecUsesSpainLocalesAndRegionalVoices() {
        assertEquals(spanish, Languages.byCode("ES"))
        assertTrue(spanish in Languages.enabledLearning)
        assertTrue(spanish.experimental)
        assertEquals("Spanish", spanish.englishName)
        assertEquals("Español", spanish.nativeName)
        assertEquals(Script.LATIN, spanish.script)
        assertEquals(TextDir.LTR, spanish.direction)
        assertTrue(spanish.elisionPrefixes.isEmpty())
        assertEquals("es-ES", spanish.ttsLocale)
        assertEquals("es-ES", spanish.sttLocale)
        assertEquals(8, spanish.onlineVoices.size)
        assertEquals(setOf("es-ES", "es-MX", "es-AR", "es-CO"),
            spanish.onlineVoices.map { it.substringBeforeLast('-') }.toSet())
        assertEquals("vosk-model-small-es-0.42", spanish.offlineSpeechModel?.name)
        assertEquals(39, spanish.offlineSpeechModel?.downloadMb)
        val tts = assertNotNull(spanish.offlineTtsModel)
        assertEquals("davefx", tts.voiceId)
        assertEquals("es_ES-davefx-medium.onnx", tts.modelFile)
        assertEquals(67_184_952L, tts.sizeBytes)
        assertTrue(spanish.ownDictionaryAvailable)
        assertNull(spanish.monolingualPackId)
        assertNull(spanish.learnerPackId)
    }

    @Test fun invertedPunctuationStartsTheNextSentenceAndAbbreviationsStayInside() {
        val sentences = listOf("Vi a la Sra. López en EE. UU. durante el verano.", "¿vino el Dr. Ruiz?",
            "¡Sí, habló con Ud. y Uds. también!", "P. ej. Madrid es una opción.")
        val text = sentences.joinToString(" ")
        assertEquals(sentences, splitSentences(text, spanish).map { text.substring(it) })
        assertEquals(listOf("Ya llegó.", "¡Por fin!"),
            "Ya llegó.¡Por fin!".let { adjacent -> splitSentences(adjacent, spanish).map { adjacent.substring(it) } })
        assertFalse(isSentenceEnd("Vi al Sr.", "Ruiz", spanish))
        assertFalse(isSentenceEnd("Vive en EE.", "UU.", spanish))
        assertFalse(isSentenceEnd("Vive en EE. UU.", "desde 2020", spanish))
        assertFalse(isSentenceEnd("Dijo p.", "ej. Madrid", spanish))
        assertTrue(isSentenceEnd("Vive en EE. UU.", "¿desde cuándo?", spanish))
        assertTrue(isSentenceEnd("Dijo que sí…", "¡qué alegría!", spanish))
    }

    @Test fun wordTokensIgnoreInvertedPunctuationAndGuillemets() {
        assertEquals(listOf("Qué", "pingüino", "niño"), tokenize("¿Qué «pingüino»? ¡niño!", spanish).map { it.text })
        assertEquals("año ano pinguino cancion", normalizeForMatch("AN\u0303O ano pingüino canción", spanish))
        assertEquals("niño", normalizeVocabWord("¡«niño»", spanish))
        assertEquals("verb", guessPartOfSpeech("Tú cantas muy bien.", "cantas", "es-ES"))
        assertEquals("noun", guessPartOfSpeech("Veo el banco.", "banco", "es"))
    }
}
