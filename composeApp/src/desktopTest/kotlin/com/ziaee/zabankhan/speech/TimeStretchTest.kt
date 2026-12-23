package com.ziaee.zabankhan.speech

import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TimeStretchTest {
    @Test fun changesDurationWithoutChangingPitch() {
        val sampleRate = 16_000
        val frequency = 220
        val samples = ShortArray(sampleRate) { (12_000 * sin(2 * PI * frequency * it / sampleRate)).toInt().toShort() }
        for (rate in listOf(0.65f, 1.5f, 2f)) {
            val stretched = timeStretch(samples, sampleRate, 1, rate)
            assertEquals((sampleRate / rate).toInt(), stretched.size)
            val crossings = (1 until stretched.size).count { stretched[it - 1] <= 0 && stretched[it] > 0 }
            val measured = crossings.toDouble() * sampleRate / stretched.size
            assertTrue(kotlin.math.abs(measured - frequency) < 6, "Pitch at rate $rate was $measured Hz")
        }
    }

    @Test fun keepsInterleavedChannelsAligned() {
        val samples = ShortArray(8000) { if (it % 2 == 0) 1500 else -1500 }
        val stretched = timeStretch(samples, 16_000, 2, 1.4f)
        assertTrue(stretched.toList().chunked(2).all { it == listOf<Short>(1500, -1500) })
    }
}
