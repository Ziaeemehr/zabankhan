package com.ziaee.zabankhan.watch

import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.translate.InMemoryKeyValueCache
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WatchHistoryTest {
    @Test fun shadowPracticeIsLanguageScopedAndRoundTripsSeparately() = runTest {
        val history = WatchHistory(InMemoryKeyValueCache())
        val entry = RecentVideo("abc", "Clip", "Channel", 4200, subs = "captions.srt")
        history.recordShadow(Languages.FRENCH, entry)
        assertEquals(entry, history.readShadow(Languages.FRENCH))
        assertNull(history.readShadow(Languages.ENGLISH))
        assertEquals(emptyList(), history.read(Languages.FRENCH))
    }

    @Test fun unplayableVideoLeavesHistoryAndShadowPractice() = runTest {
        val history = WatchHistory(InMemoryKeyValueCache())
        val gone = RecentVideo("gone", "Gone", "Channel", 10)
        val other = RecentVideo("other", "Other", "Channel", 20)
        history.record(Languages.FRENCH, gone); history.record(Languages.FRENCH, other)
        history.recordShadow(Languages.FRENCH, other)
        history.removeUnplayable(Languages.FRENCH, RecentVideo("gone", "", "", 0))
        assertEquals(listOf(other), history.read(Languages.FRENCH))
        assertEquals(other, history.readShadow(Languages.FRENCH))
        history.recordShadow(Languages.FRENCH, gone)
        history.removeUnplayable(Languages.FRENCH, RecentVideo("gone", "", "", 0))
        assertNull(history.readShadow(Languages.FRENCH))
    }
}
