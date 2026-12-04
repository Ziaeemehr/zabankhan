package com.ziaee.zabankhan.content

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.ziaee.zabankhan.data.AppDatabase
import com.ziaee.zabankhan.data.buildDatabase
import com.ziaee.zabankhan.lang.Languages
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

@RunWith(RobolectricTestRunner::class)
class DatasetRefreshTest {
    @Test fun reinstallRefreshesTextButKeepsProgress() = runTest {
        val db = buildDatabase(Room.inMemoryDatabaseBuilder<AppDatabase>(ApplicationProvider.getApplicationContext()))
        try {
            val context = ApplicationProvider.getApplicationContext<android.content.Context>()
            com.ziaee.zabankhan.pdf.initializePdf(context)
            val pack = DatasetDeckPack("t", "T", "A1", "vocab", "decks/t.json", 2, source = DatasetSource.Remote("fr"))
            val file = java.io.File(context.filesDir, "dataset_packs/fr/decks/t.json").apply { parentFile!!.mkdirs() }
            file.writeText("""[{"w":"un","m":"one","s":"Un chat.","l":"13"},{"w":"deux","m":"two","s":"Deux chats.","l":"14"}]""")
            val repository = DatasetRepository(db, Languages.FRENCH, "fa")
            // Skip the bundled/remote manifest lookup, which needs Compose resources and network.
            DatasetRepository::class.java.getDeclaredField("manifest").apply { isAccessible = true }
                .set(repository, DatasetManifest(1, emptyList(), emptyList()))
            val first = repository.installDeck(pack)
            val dao = db.vocab()
            val all = dao.getAll(Languages.FRENCH.code)
            val card = all.first { it.word == "un" }
            val lesson = assertNotNull(card.listId?.let { dao.getListById(it) })
            assertEquals("13", lesson.datasetLesson)
            val root = assertNotNull(lesson.parentSyncId?.let { dao.getListBySyncId(it) })
            dao.update(card.copy(listId = root.id, leitnerBox = 4, nextReviewAtMs = 12345L))
            val manifest = DatasetManifest(1, listOf(pack), emptyList())
            repository.organizeInstalledDecks(manifest)
            assertEquals(lesson.id, dao.getById(card.id)?.listId)
            dao.update(assertNotNull(dao.getById(card.id)).copy(sentence = "old", meaning = "old"))
            dao.delete(all.first { it.word == "deux" })
            val second = repository.installDeck(pack)
            assertEquals(1, second.added)
            assertEquals(1, second.updated)
            val after = assertNotNull(dao.getById(card.id))
            assertEquals(card.sentence, after.sentence)
            assertEquals(card.meaning, after.meaning)
            assertEquals(4, after.leitnerBox)
            assertEquals(12345L, after.nextReviewAtMs)
            assertEquals(first.added, dao.getAll(Languages.FRENCH.code).size)
        } finally { db.close() }
    }
}
