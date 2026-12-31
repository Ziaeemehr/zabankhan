package com.ziaee.zabankhan.speech

import kotlinx.coroutines.delay
import kotlin.math.abs

private const val TARGET_PEAK = 16_000 // about half of full scale, leaves headroom
private const val MAX_GAIN = 8

/** The VOICE_RECOGNITION mic source has no AGC: on real phones speech peaks around 5-8% of full
 * scale, so quiet speech reaches the recognizers near the noise floor. Boost it (capped). */
fun normalizeGain(pcm: ShortArray): ShortArray {
    val peak = pcm.maxOfOrNull { abs(it.toInt()) } ?: return pcm
    if (peak == 0 || peak >= TARGET_PEAK) return pcm
    val gain = gainFor(peak)
    return ShortArray(pcm.size) { i -> (pcm[i] * gain).toInt().coerceIn(-32_768, 32_767).toShort() }
}

internal fun gainFor(peak: Int): Double = (TARGET_PEAK.toDouble() / peak).coerceIn(1.0, MAX_GAIN.toDouble())

/** Feeds audio in chunks with short pauses: Google's recognizer overflows its buffer
 * (MICROPHONE_AUDIO_BUFFER_OVERFLOW) when a whole recording arrives at once. */
suspend fun writePaced(bytes: ByteArray, chunkBytes: Int, pauseMs: Long, write: (ByteArray) -> Unit) {
    var start = 0
    while (start < bytes.size) {
        val end = minOf(start + chunkBytes, bytes.size)
        write(bytes.copyOfRange(start, end))
        start = end
        if (start < bytes.size) delay(pauseMs)
    }
}

private const val FRAME = SAMPLE_RATE * 30 / 1000
private const val PAUSE_FRAMES = 20 // 600 ms
private const val VOICED_FRAMES = 5

/** The spoken parts of a long recording, cut in the middle of its pauses. A system recognizer returns only what comes before the first pause. */
internal fun splitAtPauses(pcm: ShortArray): List<ShortArray> {
    val levels = DoubleArray(pcm.size / FRAME) { f -> (f * FRAME until (f + 1) * FRAME).sumOf { abs(pcm[it].toInt()).toDouble() } / FRAME }
    if (levels.isEmpty()) return listOf(pcm)
    val limit = maxOf(levels.sorted()[(levels.size - 1) * 9 / 10] * 0.12, 60.0)
    val parts = mutableListOf<ShortArray>()
    var start = 0; var voiced = 0; var quiet = 0
    levels.forEachIndexed { f, level ->
        if (level < limit) { quiet++; return@forEachIndexed }
        if (quiet >= PAUSE_FRAMES && voiced >= VOICED_FRAMES) {
            val cut = (f - quiet / 2) * FRAME
            parts += pcm.copyOfRange(start, cut)
            start = cut; voiced = 0
        }
        quiet = 0; voiced++
    }
    if (voiced >= VOICED_FRAMES || parts.isEmpty()) parts += pcm.copyOfRange(start, pcm.size)
    return parts
}
