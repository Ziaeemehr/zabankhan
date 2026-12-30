package com.ziaee.zabankhan.sync

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class SpacedSyncTest {
    private class Fixture(scope: TestScope) {
        val starts = mutableListOf<Long>()
        var endedAt = -1_000L
        val spaced = SpacedSync(scope, 100, { scope.currentTime }, { endedAt }) {
            starts += scope.currentTime
            delay(30)
            endedAt = scope.currentTime
        }
    }

    @Test fun manyFocusChangesShareOneLaterSync() = runTest {
        val f = Fixture(this)
        f.spaced.request()
        advanceTimeBy(10)
        repeat(20) { f.spaced.request(); advanceTimeBy(3) }
        advanceUntilIdle()
        assertEquals(listOf(0L, 130L), f.starts)
    }

    @Test fun startsAtOnceAfterAQuietTime() = runTest {
        val f = Fixture(this)
        f.spaced.request(); advanceUntilIdle()
        advanceTimeBy(500)
        val at = currentTime
        f.spaced.request(); advanceUntilIdle()
        assertEquals(listOf(0L, at), f.starts)
    }

    @Test fun waitsAgainWhenAnotherTriggerSyncedMeanwhile() = runTest {
        val f = Fixture(this)
        f.endedAt = 0
        f.spaced.request()
        advanceTimeBy(50)
        f.endedAt = currentTime
        advanceUntilIdle()
        assertEquals(listOf(150L), f.starts)
    }
}
