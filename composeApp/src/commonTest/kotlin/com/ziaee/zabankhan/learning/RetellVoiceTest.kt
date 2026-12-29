package com.ziaee.zabankhan.learning

import com.ziaee.zabankhan.speech.RecognizedSpeech
import com.ziaee.zabankhan.speech.SpeechRecognizer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Like the real ones: the words come some time after [stop]. */
private class SlowRecognizer(val result: Result<String>) : SpeechRecognizer {
    private var stopped = CompletableDeferred<Unit>()
    override suspend fun listenOnce(langCode: String, maxMs: Long): Result<RecognizedSpeech> {
        stopped = CompletableDeferred()
        stopped.await()
        delay(2000)
        return result.map { RecognizedSpeech(it, 1000) }
    }
    override fun stop() { stopped.complete(Unit) }
}

@OptIn(ExperimentalCoroutinesApi::class)
class RetellVoiceTest {
    @Test fun wordsSpokenBeforeStopAreKept() = runTest {
        var text = ""
        val voice = RetellVoice(this, SlowRecognizer(Result.success(" Lina va au marché ")))
        voice.start("fr") { text = appendRetelling("Bonjour.", it) }
        advanceTimeBy(5000)
        assertEquals(RetellVoiceState.LISTENING, voice.state)
        voice.stop(); runCurrent()
        assertEquals(RetellVoiceState.WRITING, voice.state)
        advanceUntilIdle()
        assertEquals(RetellVoiceState.IDLE, voice.state)
        assertEquals("Bonjour. Lina va au marché", text)
    }

    @Test fun takeEndsByItselfAndStillGivesText() = runTest {
        var text = ""
        val voice = RetellVoice(this, SlowRecognizer(Result.success("fin")))
        voice.start("fr") { text = it }
        advanceUntilIdle()
        assertEquals("fin", text)
    }

    @Test fun silenceAndFailureAreToldApart() = runTest {
        for ((result, state) in listOf(Result.success(" ") to RetellVoiceState.NOT_HEARD, Result.failure<String>(IllegalStateException()) to RetellVoiceState.FAILED)) {
            val voice = RetellVoice(this, SlowRecognizer(result))
            voice.start("fr") { error("no text expected") }
            runCurrent(); voice.stop(); advanceUntilIdle()
            assertEquals(state, voice.state)
        }
    }

    @Test fun leavingTheScreenDropsTheTake() = runTest {
        for (stopFirst in listOf(false, true)) {
            val voice = RetellVoice(this, SlowRecognizer(Result.success("trop tard")))
            voice.start("fr") { error("no text expected") }
            runCurrent()
            if (stopFirst) { voice.stop(); runCurrent() }
            voice.cancel(); advanceUntilIdle()
            assertEquals(RetellVoiceState.IDLE, voice.state)
        }
    }
}
