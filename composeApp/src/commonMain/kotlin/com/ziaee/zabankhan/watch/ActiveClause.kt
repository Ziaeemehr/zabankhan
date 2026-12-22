package com.ziaee.zabankhan.watch

import kotlin.math.abs

private const val CLAUSE_PUNCTUATION = ".!?…;:,،؛؟"
private const val MIN_CLAUSE_LENGTH = 10

/** Starts of the sentences and clauses in [text]; very short pieces stay attached to their neighbour. */
internal fun clauseStarts(text: String): List<Int> {
    val starts = mutableListOf(0)
    for (index in 1 until text.length) {
        if (text[index - 1].isWhitespace() && !text[index].isWhitespace() &&
            text.substring(0, index).trimEnd().lastOrNull()?.let { it in CLAUSE_PUNCTUATION } == true &&
            index - starts.last() >= MIN_CLAUSE_LENGTH && text.length - index >= MIN_CLAUSE_LENGTH) starts += index
    }
    return starts
}

/** The clause being spoken, estimated from how much of the cue's time has passed. */
internal fun clauseRangeAt(text: String, fraction: Float): IntRange {
    val starts = clauseStarts(text)
    val index = starts.indexOfLast { it <= fraction.coerceIn(0f, 1f) * text.length }.coerceAtLeast(0)
    val end = starts.getOrNull(index + 1) ?: text.length
    return starts[index] until text.substring(0, end).trimEnd().length
}

/**
 * The part of [translation] that roughly matches [range] of [source]. Translations carry no word alignment, so
 * edges follow matching clauses when both texts have the same number, otherwise the relative position.
 */
internal fun translationRange(source: String, range: IntRange, translation: String): IntRange? {
    if (source.isEmpty() || translation.isBlank()) return null
    val sourceClauses = clauseStarts(source)
    val clauses = clauseStarts(translation)
    val words = translation.indices.filter { it > 0 && translation[it - 1].isWhitespace() && !translation[it].isWhitespace() }
    fun edge(offset: Int): Int {
        var position = offset
        while (position < source.length && source[position].isWhitespace()) position++
        if (position <= 0) return 0
        if (position >= source.length) return translation.length
        val clause = sourceClauses.indexOf(position)
        if (clause > 0 && sourceClauses.size == clauses.size) return clauses[clause]
        val target = position * translation.length / source.length
        return clauses.drop(1).minByOrNull { abs(it - target) }?.takeIf { abs(it - target) <= translation.length / 6 }
            ?: words.minByOrNull { abs(it - target) } ?: translation.length
    }
    val start = edge(range.first)
    val end = translation.substring(0, edge(range.last + 1)).trimEnd().length
    return (start until end).takeIf { start < end }
}
