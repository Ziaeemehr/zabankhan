package com.ziaee.zabankhan.speech

import com.ziaee.zabankhan.lang.Languages
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class LiveSpeechTest {
    @Test fun barsFollowTimeAndLoudness() {
        val live = LiveSpeech()
        repeat(10) { live.audio(160, 16_000) { 0f } } // 100 ms of silence in small buffers
        live.audio(800, 16_000) { if (it % 2 == 0) 0.9f else -0.9f }
        assertEquals(listOf(0f, 0f, 1f), live.levels.value)
        live.audio(16_000 * 10, 16_000) { 0f }
        assertEquals(WAVE_BARS, live.levels.value.size)
    }
    @Test fun anEmptyGuessKeepsTheWords() {
        val live = LiveSpeech()
        live.heard("le chat"); live.heard(" ")
        assertEquals("le chat", live.text.value)
    }
    @Test fun aNewTakeStartsEmptyAndGetsWordsBeforeTheResult() = runTest {
        val live = LiveSpeech()
        live.heard("old words"); live.level(1f)
        val recognizer = object : SpeechRecognizer {
            override var live: LiveSpeech? = null
            override suspend fun listenOnce(langCode: String, maxMs: Long): Result<RecognizedSpeech> {
                assertEquals("", live!!.text.value); assertTrue(live!!.levels.value.isEmpty())
                live!!.heard("le")
                return Result.success(RecognizedSpeech("le chat", 1000))
            }
            override fun stop() = Unit
        }
        val c = ShadowingController(this, recognizer, {}, live = live)
        c.target(Languages.FRENCH, null, "le chat"); c.listen(); advanceUntilIdle()
        assertEquals("le", live.text.value)
        assertIs<ShadowPhase.Result>(c.phase.value)
    }
    @Test fun resultWordsAreFoundInTheSentence() {
        val text = "L'ami de l'ami dort, enfin."
        val ranges = TranscriptAligner.align(text, "l'ami dort enfin", Languages.FRENCH).rangesIn(text)
        assertEquals(listOf("L'", "ami", "de", "l'", "ami", "dort", "enfin"), ranges.map { text.substring(it.first) })
        assertEquals(listOf("dort", "enfin"), ranges.takeLast(2).filter { it.second }.map { text.substring(it.first) })
    }
}
