package com.ziaee.zabankhan.speech

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LiveAudioTest {
    @Test fun quietSpeechIsBoostedAndLoudSpeechIsNot() {
        val audio = LiveAudio(LiveSpeech())
        val chunk = shortArrayOf(100, -100, 9)
        audio.feed(chunk, 2)
        chunk[0] = 32_000
        audio.feed(chunk, 1)
        assertContentEquals(shortArrayOf(800, -800), audio.chunks.tryReceive().getOrNull())
        assertContentEquals(shortArrayOf(32_000), audio.chunks.tryReceive().getOrNull())
    }
    @Test fun onlyAWholeTakeIsUsedAsTheResult() {
        assertEquals("le chat", wholeTakeText("le chat", endedEarly = false))
        assertNull(wholeTakeText("le chat", endedEarly = true))
        assertNull(wholeTakeText("", endedEarly = false))
    }
}
