package com.ziaee.zabankhan.speech

import kotlin.math.sqrt

/** Waveform-similarity overlap/add. Windows are copied at the original sample rate. */
internal fun timeStretch(input: ShortArray, sampleRate: Int, channels: Int, rate: Float): ShortArray {
    if (rate == 1f || input.isEmpty()) return input
    val frames = input.size / channels
    val length = (frames / rate).toInt().coerceAtLeast(1)
    val result = ShortArray(length * channels)
    val overlap = (sampleRate / 100).coerceIn(1, maxOf(1, frames / 2))
    val window = minOf(frames, overlap * 2)
    val search = sampleRate / 125
    input.copyInto(result, endIndex = minOf(window, length) * channels)
    var output = overlap
    while (output < length && window > overlap) {
        val expected = (output * rate).toInt().coerceAtMost(frames - window)
        var best = expected
        var bestScore = Double.NEGATIVE_INFINITY
        val blend = minOf(overlap, length - output)
        for (candidate in maxOf(0, expected - search)..minOf(frames - window, expected + search)) {
            var dot = 0.0
            var energy = 0.0
            // The first channel gives the alignment for all channels.
            for (i in 0 until blend step 3) {
                val previous = result[(output + i) * channels].toDouble()
                val next = input[(candidate + i) * channels].toDouble()
                dot += previous * next
                energy += next * next
            }
            val score = dot / sqrt(energy + 1.0) - kotlin.math.abs(candidate - expected) * 0.0001
            if (score > bestScore) { best = candidate; bestScore = score }
        }
        for (i in 0 until minOf(window, length - output)) {
            val weight = if (i < overlap) i.toFloat() / overlap else 1f
            for (channel in 0 until channels) {
                val destination = (output + i) * channels + channel
                val sample = input[(best + i) * channels + channel]
                result[destination] = (result[destination] * (1f - weight) + sample * weight).toInt().toShort()
            }
        }
        output += overlap
    }
    // A one-frame clip has no overlap, but must still play for the requested duration.
    if (window <= overlap && length > frames) {
        for (frame in frames until length) input.copyInto(result, frame * channels, 0, channels)
    }
    return result
}
