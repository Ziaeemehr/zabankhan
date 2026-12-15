package com.ziaee.zabankhan.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.ziaee.zabankhan.lang.Languages
import kotlinx.coroutines.test.runTest
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
class OrphanedDatasetLessonsTest {
    @Test
    fun removesOnlyEmptyGeneratedLeavesOfDeletedParents() = runTest {
        val db = buildDatabase(Room.inMemoryDatabaseBuilder<AppDatabase>(ApplicationProvider.getApplicationContext()))
        try {
            val dao = db.vocab()
            val lang = Languages.FRENCH.code
            val deleted = VocabList(lang = lang, name = "Deleted dataset")
            dao.deleteList(dao.insertList(deleted))
            val active = VocabList(lang = lang, name = "Installed dataset")
            val activeId = dao.insertList(active)
            fun lesson(parent: String, number: String) = VocabList(
                lang = lang,
                name = "Lesson $number",
                parentSyncId = parent,
                datasetLesson = number,
                syncId = datasetLessonSyncId(parent, number),
            )

            val empty = dao.insertListRaw(lesson(deleted.syncId, "01"))
            val occupied = dao.insertListRaw(lesson(deleted.syncId, "02"))
            val cardId = dao.insert(VocabEntry(lang = lang, word = "bonjour", listId = occupied, leitnerBox = 3))
            val branch = lesson(deleted.syncId, "03")
            val branchId = dao.insertListRaw(branch)
            val child = dao.insertList(VocabList(lang = lang, name = "Custom child", parentSyncId = branch.syncId))
            val installed = dao.insertList(lesson(active.syncId, "01"))
            val unknown = dao.insertListRaw(lesson("not-synced-yet", "01"))
            val personal = dao.insertList(VocabList(lang = lang, name = "Empty personal deck"))
            val lookalike = dao.insertListRaw(lesson(deleted.syncId, "04").copy(syncId = "legacy-non-generated-id"))

            dao.removeEmptyOrphanedDatasetLessons()
            dao.removeEmptyOrphanedDatasetLessons()

            assertNull(dao.getListById(empty))
            assertEquals(occupied, dao.getById(cardId)?.listId)
            assertEquals(3, dao.getById(cardId)?.leitnerBox)
            assertEquals(
                setOf(activeId, occupied, branchId, child, installed, unknown, personal, lookalike),
                dao.allLists().map { it.id }.toSet(),
            )

            dao.removeEmptyOrphanedDatasetLessons("not-synced-yet")
            assertNull(dao.getListById(unknown))
        } finally {
            db.close()
        }
    }
}
