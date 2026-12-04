package com.ziaee.zabankhan.data

import kotlin.test.Test
import kotlin.test.assertEquals

class ArchivedDecksTest {
    private val decks = listOf(
        VocabList(id = 1, lang = "de", name = "Archived", syncId = "root", archived = true),
        VocabList(id = 2, lang = "de", name = "Child", syncId = "child", parentSyncId = "root"),
        VocabList(id = 3, lang = "de", name = "Grandchild", syncId = "grandchild", parentSyncId = "child"),
        VocabList(id = 4, lang = "de", name = "Sibling", syncId = "sibling"),
    )

    @Test
    fun archivedDeckIdsIncludeDescendants() {
        assertEquals(setOf(1L, 2L, 3L), archivedDeckIds(decks))
    }

    @Test
    fun excludeArchivedCardsKeepsActiveAndUnfiledCards() {
        val entries = (decks.map { it.id } + listOf(null)).mapIndexed { index, listId ->
            VocabEntry(id = index + 1L, lang = "de", word = "eins", listId = listId)
        }

        assertEquals(entries.takeLast(2), excludeArchivedCards(entries, decks))
    }
}
