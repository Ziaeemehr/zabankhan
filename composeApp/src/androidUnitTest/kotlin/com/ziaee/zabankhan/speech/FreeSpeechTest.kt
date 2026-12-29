package com.ziaee.zabankhan.speech

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class FreeSpeechTest {
    private fun voice(ms: Int) = ShortArray(SAMPLE_RATE * ms / 1000) { if (it / 40 % 2 == 0) 8000 else -8000 }
    private fun quiet(ms: Int) = ShortArray(SAMPLE_RATE * ms / 1000) { if (it % 2 == 0) 30 else -30 }

    @Test fun longPausesSeparatePartsAndNoVoiceIsLost() {
        val pcm = quiet(900) + voice(2000) + quiet(300) + voice(1000) + quiet(1200) + voice(1500) + quiet(2000)
        val parts = splitAtPauses(pcm)
        assertEquals(2, parts.size)
        assertEquals(voice(4500).size, parts.sumOf { part -> part.count { it.toInt() == 8000 || it.toInt() == -8000 } })
    }

    @Test fun silenceStaysOnePart() { assertEquals(1, splitAtPauses(quiet(3000)).size); assertEquals(1, splitAtPauses(ShortArray(0)).size) }

    @Test fun failedPartLeavesAVisibleGap() = runBlocking {
        val parts = listOf(voice(100), voice(200), voice(300))
        val text = recognizeParts(parts) { if (it.size == parts[1].size) throw SpeechServiceException(5) else "a${it.size}" }
        assertTrue(text.matches(Regex("a\\d+ … a\\d+")))
        val other = recognizeParts(parts) { if (it.size == parts[0].size) error("odd") else "ok" }
        assertEquals("… ok ok", other)
        assertFailsWith<SpeechServiceException> { recognizeParts(parts) { throw SpeechServiceException(5) } }
        Unit
    }
}
