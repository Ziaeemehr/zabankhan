package com.ziaee.zabankhan.watch

import com.ziaee.zabankhan.lang.LanguageSpec
import com.ziaee.zabankhan.lang.tokenizeSurface

/** Common phrases that have video clips, each with its rank (0 = in the most videos). */
class PronunciationPhrases(private val ranks: Map<String, Int>) {
    private class Word(val word: String, val start: Int, val end: Int)

    /** The best phrase of [text] that has clips, as a range of [text]: the longest one, then the most widespread. */
    fun suggest(text: String, lang: LanguageSpec): IntRange? {
        val words = buildList {
            for (token in tokenizeSurface(text, lang)) {
                for (w in normalizePronunciationText(token.text, lang.distinctAccents).split(' ')) if (w.isNotEmpty()) add(Word(w, token.start, token.end))
            }
        }
        var best: IntRange? = null
        var bestLength = 0
        var bestRank = Int.MAX_VALUE
        for (i in words.indices) {
            for (n in 2..4) {
                if (i + n > words.size) break
                // A phrase never runs across a sentence boundary.
                if ((i until i + n - 1).any { j -> (words[j].end <= words[j + 1].start) && text.substring(words[j].end, words[j + 1].start).any { it in SENTENCE_BREAKS } }) break
                val rank = ranks[(i until i + n).joinToString(" ") { words[it].word }] ?: continue
                if (n > bestLength || n == bestLength && rank < bestRank) {
                    best = words[i].start until words[i + n - 1].end
                    bestLength = n
                    bestRank = rank
                }
            }
        }
        return best
    }

    private companion object { const val SENTENCE_BREAKS = ".!?;:…\n" }
}
