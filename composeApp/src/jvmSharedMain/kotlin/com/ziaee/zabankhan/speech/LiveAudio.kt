package com.ziaee.zabankhan.speech

import kotlin.math.abs
import kotlinx.coroutines.channels.Channel

/** Carries microphone chunks to a recognizer that runs during the take, and draws the wave. */
internal class LiveAudio(private val live: LiveSpeech) {
    val chunks = Channel<ShortArray>(Channel.UNLIMITED)
    private var peak = 1

    /** Called on the microphone thread; [chunk] is reused by the caller. */
    fun feed(chunk: ShortArray, count: Int) {
        for (i in 0 until count) peak = maxOf(peak, abs(chunk[i].toInt()))
        // The gain of normalizeGain, with the loudest sample so far because the rest is not spoken yet.
        val gain = gainFor(peak)
        val boosted = ShortArray(count) { (chunk[it] * gain).toInt().coerceIn(-32_768, 32_767).toShort() }
        live.audio(count, SAMPLE_RATE) { boosted[it] / 32_768f }
        chunks.trySend(boosted)
    }
}
