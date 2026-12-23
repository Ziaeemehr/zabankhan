package com.ziaee.zabankhan.pdf

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One entry of the document's own table of contents; [page] is null for a heading without a place. */
data class PdfOutlineItem(val title: String, val page: Int?, val level: Int)

internal const val PDF_OUTLINE_LIMIT = 5000
internal const val PDF_SEARCH_LIMIT = 5000

/** A search result: words [first]..[last] of a page, with some text around them. */
internal data class PdfHit(val page: Int, val first: Int, val last: Int, val before: String, val match: String, val after: String)

private const val ACCENTED = "àáâãäåāçćčèéêëēęìíîïīñńòóôõöøōùúûüūýÿžźżšśłيىكأإآٱ"
private const val PLAIN =    "aaaaaaaccceeeeeeiiiiinnooooooouuuuuyyzzzsslییکاااا"

/** Lower case without accents, so "fenetre" finds "fenêtre". Spaces stay where they are. */
internal fun foldForSearch(text: String): String = buildString(text.length) {
    for (raw in text) {
        val c = raw.lowercaseChar()
        val plain = ACCENTED.indexOf(c)
        when {
            plain >= 0 -> append(PLAIN[plain])
            c == 'œ' -> append("oe")
            c == 'æ' -> append("ae")
            c == 'ß' -> append("ss")
            c == '’' || c == '‘' -> append('\'')
            c in '\u0300'..'\u036f' || c in '\u064b'..'\u0652' || c == '\u200c' -> Unit
            c.isLetterOrDigit() || c == '\'' || c == ' ' -> append(c)
        }
    }
}

/** [foldForSearch] with punctuation as a separator: "Peut-être : oui" becomes "peut etre oui". */
internal fun foldQuery(query: String): String =
    foldForSearch(query.map {
        if (it.isLetterOrDigit() || it in "'’‘\u200c" || it.category == CharCategory.NON_SPACING_MARK) it else ' '
    }.joinToString("")).split(' ').filter(String::isNotEmpty).joinToString(" ")

/** The words of a page as one folded text that remembers which word each position came from. */
internal class PdfPageText(private val words: List<String>) {
    private val starts = mutableListOf<Int>()
    private val sources = mutableListOf<Int>()
    private val folded = buildString {
        words.forEachIndexed { index, word ->
            val plain = foldQuery(word)
            // Recognized text can contain punctuation as a word of its own.
            if (plain.isNotEmpty()) {
                if (isNotEmpty()) append(' ')
                starts += length; sources += index
                append(plain)
            }
        }
    }
    private fun wordAt(position: Int) = sources[starts.binarySearch(position).let { if (it >= 0) it else -it - 2 }]

    /** [query] comes from [foldQuery]. */
    fun find(page: Int, query: String): List<PdfHit> {
        if (query.isEmpty()) return emptyList()
        val hits = mutableListOf<PdfHit>()
        var at = folded.indexOf(query)
        while (at >= 0) {
            val first = wordAt(at)
            val last = wordAt(at + query.length - 1)
            // Two matches inside one word are one result.
            if (hits.lastOrNull()?.last != last) hits += PdfHit(page, first, last,
                words.subList((first - 6).coerceAtLeast(0), first).joinToString(" "),
                words.subList(first, last + 1).joinToString(" "),
                words.subList(last + 1, (last + 9).coerceAtMost(words.size)).joinToString(" "))
            at = folded.indexOf(query, at + query.length)
        }
        return hits
    }
}

/** Page texts read so far, so a changed query does not read the document again. */
internal class PdfSearchIndex(private val layout: PdfPageWords) {
    private val pages = mutableMapOf<Int, PdfPageText>()
    /** Null for a page without text, such as a scan that was not recognized yet. */
    suspend fun text(page: Int): PdfPageText? = pages[page]
        ?: layout.readable(page)?.let { words -> withContext(Dispatchers.Default) { PdfPageText(words.map { it.text }) } }?.also { pages[page] = it }
}

/** The chapter that contains [page]. */
internal fun currentOutlineIndex(items: List<PdfOutlineItem>, page: Int): Int =
    items.indices.filter { items[it].page?.let { start -> start <= page } == true }.maxByOrNull { items[it].page!! * items.size.toLong() + it } ?: -1
