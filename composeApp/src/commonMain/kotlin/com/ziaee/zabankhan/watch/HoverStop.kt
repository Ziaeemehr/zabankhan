package com.ziaee.zabankhan.watch

/** Player positions arrive every 200 ms, so stopping later would let the next sentence begin. */
private const val NEXT_SENTENCE_LEAD_MS = 250L

/** Where a video held on sentence [index] stops: its end, but safely before the next sentence starts. */
internal fun hoverStopMs(sentences: List<SubtitleCue>, index: Int, rate: Float): Long? {
    val sentence = sentences.getOrNull(index) ?: return null
    val next = sentences.getOrNull(index + 1) ?: return sentence.endMs
    return minOf(sentence.endMs, next.startMs - (NEXT_SENTENCE_LEAD_MS * rate).toLong()).coerceAtLeast(sentence.startMs)
}
