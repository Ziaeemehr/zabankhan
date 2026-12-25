package com.ziaee.zabankhan.data

import com.ziaee.zabankhan.srs.VocabAnswer
import com.ziaee.zabankhan.srs.VocabSrs
import com.ziaee.zabankhan.ui.afterReview
import java.nio.file.Files
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class ReviewPersistenceTest {
    private suspend fun withDao(block: suspend (AppDatabase) -> Unit) {
        val directory = Files.createTempDirectory("zabankhan-review-").toFile()
        val database = desktopDatabase(directory.resolve("test.db").absolutePath)
        try { block(database) } finally { database.close(); directory.deleteRecursively() }
    }
    private fun log(card: VocabEntry, after: VocabEntry) =
        ReviewLogEntry(entryId = card.id, lang = "fr", timestampMs = 100, knew = true, boxBefore = card.leitnerBox, boxAfter = after.leitnerBox)

    /** A review session holds copies of its cards; sync may change the rows meanwhile. */
    @Test fun answeringAndUndoingAStaleCopyOnlyTouchesTheSchedule() = runTest { withDao { database ->
        val dao = database.vocab()
        val id = dao.insert(VocabEntry(lang = "fr", word = "mot", meaning = "old", leitnerBox = 2, lastReviewedAtMs = 1))
        val list = dao.insertList(VocabList(lang = "fr", name = "deck"))
        val stale = dao.getById(id)!!
        dao.editCard(stale.copy(meaning = "new")); dao.moveToList(listOf(id), list)
        val after = stale.afterReview(VocabAnswer.KNEW, 100, VocabSrs.DEFAULT_INTERVAL_DAYS)
        val logId = assertNotNull(dao.recordReview(after, log(stale, after)))
        dao.getById(id)!!.let { assertEquals(Triple("new", list, 3), Triple(it.meaning, it.listId, it.leitnerBox)) }
        dao.undoReview(stale, logId)
        dao.getById(id)!!.let { assertEquals(Triple("new", list, 2), Triple(it.meaning, it.listId, it.leitnerBox)) }
        assertTrue(dao.allReviews().isEmpty())
    } }

    @Test fun answeringADeletedCardLeavesNoTrace() = runTest { withDao { database ->
        val dao = database.vocab()
        val card = dao.getById(dao.insert(VocabEntry(lang = "fr", word = "mot")))!!
        dao.deleteRaw(card)
        val operations = database.sync().allOperations().size
        assertNull(dao.recordReview(card, log(card, card)))
        assertTrue(dao.allReviews().isEmpty())
        assertEquals(operations, database.sync().allOperations().size)
    } }
}
