package com.ziaee.zabankhan.ui

import com.ziaee.zabankhan.data.VocabEntry
import com.ziaee.zabankhan.data.VocabList
import com.ziaee.zabankhan.data.deckSubtreeIds
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.srs.excludeSuspendedLessons
import kotlin.test.Test
import kotlin.test.assertEquals

class ReviewScopeTest {
    private val entries = listOf(
        VocabEntry(id = 1, lang = "fr", word = "bonjour", listId = 7),
        VocabEntry(id = 2, lang = "fr", word = "merci", listId = 8),
        VocabEntry(id = 3, lang = "fr", word = "salut"),
    )

    @Test fun parentReviewIncludesChildAndHonorsPreviousLessonSuspension() {
        val root = VocabList(id = 7, lang = Languages.FRENCH.code, name = "Book", syncId = "book")
        val lesson = root.copy(id = 8, name = "Lesson 12", syncId = "lesson-12", parentSyncId = "book", datasetLesson = "12")
        val child = root.copy(id = 9, name = "Examples", syncId = "examples", parentSyncId = "lesson-12")
        val nestedCard = entries[1].copy(id = 4, listId = child.id, leitnerBox = 3, nextReviewAtMs = 1234)
        val decks = listOf(root, lesson, child)
        val scoped = scopeReviewEntries(entries + nestedCard, root.id, null, decks)
        assertEquals(listOf(1L, 2L, 4L), scoped.map { it.id })
        assertEquals(listOf(1L), excludeSuspendedLessons(scoped, decks, Languages.FRENCH, mapOf("book" to setOf(12))).map { it.id })
        assertEquals(scoped, excludeSuspendedLessons(scoped, decks, Languages.FRENCH, emptyMap()))
    }

    @Test fun unresolvedOrCyclicParentDoesNotHideADeck() {
        val root = VocabList(id = 7, lang = Languages.FRENCH.code, name = "Book", syncId = "book", parentSyncId = "child")
        val child = root.copy(id = 8, name = "Child", syncId = "child", parentSyncId = "book")
        assertEquals(setOf(7L), deckSubtreeIds(7, listOf(root, child)))
        assertEquals(setOf(8L), deckSubtreeIds(8, listOf(root, child)))
        assertEquals(setOf(8L), deckSubtreeIds(8, listOf(child)))
    }

    @Test fun nullIdsKeepsWholeSelectedDeck() {
        assertEquals(listOf(1L), scopeReviewEntries(entries, 7L, null).map { it.id })
    }

    @Test fun selectedIdsStayInsideSelectedDeck() {
        assertEquals(listOf(1L), scopeReviewEntries(entries, 7L, setOf(1L, 2L)).map { it.id })
    }

    @Test fun emptyIdsNeverFallsBackToWholeDeck() {
        assertEquals(emptyList(), scopeReviewEntries(entries, 7L, emptySet()).map { it.id })
    }

    @Test fun selectedIdsCanLimitUnfiledCards() {
        assertEquals(listOf(3L), scopeReviewEntries(entries, VOCAB_SCOPE_UNFILED, setOf(3L)).map { it.id })
    }
}
