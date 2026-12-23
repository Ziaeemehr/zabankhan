package com.ziaee.zabankhan.pdf

import kotlin.test.*

class PdfSearchTest {
    private fun findInPage(page: Int, text: String, query: String) = PdfPageText(text.split(' ')).find(page, query)
    private val page = "Le petit chat. Regarde la Fenêtre l’œuvre du chat"

    @Test fun accentTableIsAligned() {
        assertEquals("aeiounycoess'", foldForSearch("ÀéîöÛñÿçœß’"))
        assertEquals("ازادی کتاب", foldForSearch("آزادي كتاب"))
        assertEquals("zslie", foldForSearch("žšłīę"))
    }

    @Test fun findsWordsWithoutAccentsAcrossPunctuation() {
        val hit = findInPage(3, page, foldQuery("fenetre")).single()
        assertEquals(listOf(3, 5, 5), listOf(hit.page, hit.first, hit.last))
        assertEquals("Fenêtre", hit.match)
        val phrase = findInPage(0, page, foldQuery(" CHAT, regarde ")).single()
        assertEquals(2 to 3, phrase.first to phrase.last)
        // The ligature becomes two letters; word positions must not move.
        assertEquals(6, findInPage(0, page, foldQuery("l'oeuvre")).single().first)
        assertEquals(listOf(2, 8), findInPage(0, page, "chat").map { it.first })
    }

    @Test fun nothingToFind() {
        assertTrue(findInPage(0, page, foldQuery(" ,. ")).isEmpty())
        assertTrue(findInPage(0, "", "chat").isEmpty())
        assertEquals(1, findInPage(0, "banana", "an").size)
    }

    @Test fun currentChapterIsTheLastOneStarted() {
        val items = listOf(PdfOutlineItem("1", 0, 0), PdfOutlineItem("1.1", 4, 1), PdfOutlineItem("1.2", 4, 1), PdfOutlineItem("Part", null, 0), PdfOutlineItem("2", 9, 0))
        assertEquals(2, currentOutlineIndex(items, 6))
        assertEquals(4, currentOutlineIndex(items, 9))
        assertEquals(-1, currentOutlineIndex(emptyList(), 2))
    }

    @Test fun recognizedTextWithPunctuationInsideOrBetweenWords() {
        val scan = "Bonjour : tu viens peut-être « demain »"
        val phrase = findInPage(0, scan, foldQuery("bonjour tu")).single()
        assertEquals(0 to 2, phrase.first to phrase.last)
        for (query in listOf("peut-être", "peut etre", "etre")) findInPage(0, scan, foldQuery(query)).single().let { assertEquals(4 to 4, it.first to it.last) }
        assertEquals(6, findInPage(0, scan, "demain").single().first)
        assertEquals("رحمن", foldQuery("رحم\u0670ن"))
    }

    @Test fun stepsStartAtTheOpenPageAndWrap() {
        val state = PdfSearchState().apply { hits = listOf(1, 4, 4, 8).map { PdfHit(it, 0, 0, "", "", "") } }
        assertEquals(listOf(1, 0, 0, 3), listOf(state.next(1, 3), state.next(-1, 3), state.next(1, 9), state.next(-1, 0)))
        state.current = 3
        assertEquals(0 to 2, state.next(1, 0) to state.next(-1, 0))
    }
}
