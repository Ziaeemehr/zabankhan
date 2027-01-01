package com.ziaee.zabankhan.watch

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HoverStopTest {
    private val sentences = listOf(SubtitleCue(0, 2_000, "a"), SubtitleCue(3_000, 5_000, "b"), SubtitleCue(4_900, 7_000, "c"))

    @Test fun aPauseAfterTheSentenceLetsItFinish() = assertEquals(2_000, hoverStopMs(sentences, 0, 1f))
    @Test fun adjoiningSentencesStopBeforeTheNextOne() {
        assertEquals(4_650, hoverStopMs(sentences, 1, 1f))
        assertEquals(4_400, hoverStopMs(sentences, 1, 2f))
    }
    @Test fun theLastSentencePlaysToItsEnd() = assertEquals(7_000, hoverStopMs(sentences, 2, 1f))
    @Test fun noSentenceNoStop() = assertNull(hoverStopMs(sentences, -1, 1f))
}
