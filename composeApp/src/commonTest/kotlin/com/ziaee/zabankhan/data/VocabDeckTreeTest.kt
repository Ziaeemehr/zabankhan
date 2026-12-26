package com.ziaee.zabankhan.data

import kotlin.test.Test
import kotlin.test.assertEquals

class VocabDeckTreeTest {
    private val decks = listOf(
        VocabList(id = 1, lang = "de", name = "Pack", syncId = "pack"),
        VocabList(id = 2, lang = "de", name = "Lesson 10", syncId = "ten", parentSyncId = "pack", datasetLesson = "10"),
        VocabList(id = 3, lang = "de", name = "Lesson 2", syncId = "two", parentSyncId = "pack", datasetLesson = "2"),
        VocabList(id = 4, lang = "de", name = "Practice", syncId = "practice", parentSyncId = "two"),
        VocabList(id = 5, lang = "de", name = "Standalone", syncId = "standalone", parentSyncId = "missing"),
    )
    private val counts = mapOf(
        1L to DeckCardCounts(due = 1, total = 2),
        2L to DeckCardCounts(new = 2, total = 2),
        4L to DeckCardCounts(due = 3, new = 1, total = 5),
    )

    @Test
    fun collapsedParentsIncludeAllDescendantsInTheirCounts() {
        val rows = flattenVocabDeckTree(decks, emptySet(), counts)
        assertEquals(
            listOf(
                DeckTreeRow(decks[0], 0, true, false, DeckCardCounts(due = 4, new = 3, total = 9)),
                DeckTreeRow(decks[4], 0, false, false, DeckCardCounts()),
            ),
            rows,
        )
    }

    @Test
    fun emptyDecksAreLeftOutButParentsOfCardsStay() {
        val kept = decksWithCards(decks, mapOf(4L to DeckCardCounts(total = 5), 2L to DeckCardCounts()))
        assertEquals(listOf(1L, 3L, 4L), kept.map { it.id })
    }

    @Test
    fun expansionShowsChildrenInLessonOrderWithoutChangingCounts() {
        val rows = flattenVocabDeckTree(decks, setOf(1L, 3L, 4L), counts)
        assertEquals(listOf(1L, 3L, 4L, 2L, 5L), rows.map { it.deck.id })
        assertEquals(listOf(0, 1, 2, 1, 0), rows.map { it.depth })
        assertEquals(listOf(true, true, false, false, false), rows.map { it.expanded })
        assertEquals(counts.getValue(4L), rows[1].counts)
        assertEquals(DeckCardCounts(due = 4, new = 3, total = 9), rows[0].counts)
    }

    @Test
    fun cardCountsExcludePausedAndLearnedCardsFromDueAndNew() {
        val due = VocabEntry(id = 1, lang = "de", word = "eins", listId = 1, lastReviewedAtMs = 5, nextReviewAtMs = 10)
        val entries = listOf(
            due,
            due.copy(id = 2, nextReviewAtMs = 11),
            due.copy(id = 3, lastReviewedAtMs = null),
            due.copy(id = 4, learned = true),
            due.copy(id = 5),
            due.copy(id = 6, listId = null),
        )
        assertEquals(
            mapOf(1L to DeckCardCounts(due = 1, new = 1, total = 5)),
            countVocabDeckCards(entries, entries.filterNot { it.id == 5L }, nowMs = 10),
        )
    }
}
