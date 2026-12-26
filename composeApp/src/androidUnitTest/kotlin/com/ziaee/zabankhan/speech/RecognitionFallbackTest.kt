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

    @Test fun readsVoskAlternatives() {
        val json = """{"alternatives":[{"confidence":90.1,"text":"le chat d'or"},{"confidence":89.0,"text":" le chat dort"},{"confidence":80.0,"text":""}]}"""
        assertEquals(listOf("le chat d'or", "le chat dort"), parseVoskAlternatives(json))
        assertEquals(emptyList(), parseVoskAlternatives("""{"alternatives":[{"confidence":1.0,"text":""}]}"""))
        assertEquals(emptyList(), parseVoskAlternatives("broken"))
    }
}
