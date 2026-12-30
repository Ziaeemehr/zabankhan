package com.ziaee.zabankhan.speech

import android.speech.SpeechRecognizer
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class RecognitionFallbackTest {
    @Test fun missingOfflinePackIsRetriedOnline() = runTest {
        val attempts = mutableListOf<Boolean>()
        val text = recognizeWithOnlineRetry(preferOffline = true) { offline ->
            attempts += offline
            if (offline) throw SpeechServiceException(SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE) else "guten Tag"
        }
        assertEquals("guten Tag", text)
        assertEquals(listOf(true, false), attempts)
    }

    @Test fun lastingFailureIsReported() = runTest {
        var attempts = 0
        assertFailsWith<SpeechServiceException> {
            recognizeWithOnlineRetry(preferOffline = true) { attempts++; throw SpeechServiceException(SpeechRecognizer.ERROR_NETWORK) }
        }
        assertEquals(3, attempts)
    }

    @Test fun silenceIsNotAFailureButServiceErrorsAre() {
        assertEquals("", TranscriptCollector().onError(SpeechRecognizer.ERROR_NO_MATCH).getOrThrow())
        assertEquals("", TranscriptCollector().onError(SpeechRecognizer.ERROR_SPEECH_TIMEOUT).getOrThrow())
        assertTrue(TranscriptCollector().onError(SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE).isFailure)
        val heard = TranscriptCollector().apply { onPartial(listOf("bonjour")) }
        assertEquals("bonjour", heard.onError(SpeechRecognizer.ERROR_CLIENT).getOrThrow())
    }

    @Test fun wordsBeforeAPauseAreKept() {
        fun heard(vararg partials: String) = TranscriptCollector().apply { partials.forEach { onPartial(listOf(it)) } }
        val paused = arrayOf("", "le petit", "le petit chat", "", "", "sur", "sur la chaise")
        assertEquals("le petit chat sur la chaise", heard(*paused).final(null))
        assertEquals("le petit chat sur la chaise bleue", heard(*paused).final(listOf("sur la chaise bleue")))
        assertEquals("le petit chat sur la chaise", heard(*paused).final(listOf("le petit chat sur la chaise")))
        assertEquals("le petit chat", heard("le petit", "", "le petit chat").final(listOf("")))
    }

    @Test fun readsVoskAlternatives() {
        val json = """{"alternatives":[{"confidence":90.1,"text":"le chat d'or"},{"confidence":89.0,"text":" le chat dort"},{"confidence":80.0,"text":""}]}"""
        assertEquals(listOf("le chat d'or", "le chat dort"), parseVoskAlternatives(json))
        assertEquals(emptyList(), parseVoskAlternatives("""{"alternatives":[{"confidence":1.0,"text":""}]}"""))
        assertEquals(emptyList(), parseVoskAlternatives("broken"))
    }
}
