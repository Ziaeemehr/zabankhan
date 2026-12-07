package com.ziaee.zabankhan.content

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.ziaee.zabankhan.data.AppDatabase
import com.ziaee.zabankhan.data.buildDatabase
import com.ziaee.zabankhan.lang.Languages
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.http.encodedPath
import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import okio.FileSystem
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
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
        var http: HttpClient? = null
        try {
            val context = ApplicationProvider.getApplicationContext<android.content.Context>()
            com.ziaee.zabankhan.pdf.initializePdf(context)
            val pack = DatasetDeckPack("t", "T", "A1", "vocab", "decks/t.json", 2, source = DatasetSource.Remote("fr"))
            val file = java.io.File(context.filesDir, "dataset_packs/fr/decks/t.json").apply { parentFile!!.mkdirs() }
            file.writeText("""[{"w":"un","m":"one","s":"Un chat.","l":"13"},{"w":"deux","m":"two","s":"Deux chats.","l":"14"}]""")
            val clip = deckClipName("Un chat.")
            val audio = ByteArrayOutputStream().also { bytes ->
                val data = byteArrayOf(1, 2, 3)
                ZipOutputStream(bytes).use { zip ->
                    zip.putNextEntry(ZipEntry(clip).apply {
                        method = ZipEntry.STORED
                        size = data.size.toLong()
                        crc = CRC32().apply { update(data) }.value
                    })
                    zip.write(data)
                }
            }.toByteArray()
            var audioRequests = 0
            val client = HttpClient(MockEngine { request ->
                assertEquals("/zabankhan-learn/packs/fr/dataset/audio/t.zip", request.url.encodedPath)
                audioRequests++
                if (audioRequests == 1) respond("", HttpStatusCode.ServiceUnavailable) else respond(audio)
            })
            http = client
            val repository = DatasetRepository(db, Languages.FRENCH, "fa", client)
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
            dao.update(card.copy(listId = root.id, leitnerBox = 4, nextReviewAtMs = 12345L, lastReviewedAtMs = 2345L))
            val manifest = DatasetManifest(1, listOf(pack), emptyList())
            repository.organizeInstalledDecks(manifest)
            assertEquals(lesson.id, dao.getById(card.id)?.listId)
            dao.update(assertNotNull(dao.getById(card.id)).copy(sentence = "old", meaning = "old"))
            dao.delete(all.first { it.word == "deux" })
            val audioPack = pack.copy(audioFile = "audio/t.zip", audioBytes = audio.size.toLong())
            assertFailsWith<IllegalStateException> { repository.installDeck(audioPack) }
            assertTrue(repository.deckNeedsUpdate(audioPack))
            assertEquals("old", dao.getById(card.id)?.sentence)

            val second = repository.installDeck(audioPack)
            assertFalse(repository.deckNeedsUpdate(audioPack))
            assertTrue(FileSystem.SYSTEM.exists(deckAudioDir(Languages.FRENCH.code) / clip))
            repository.installDeck(audioPack)
            assertEquals(2, audioRequests)
            assertEquals(1, second.added)
            assertEquals(1, second.updated)
            val after = assertNotNull(dao.getById(card.id))
            assertEquals(card.sentence, after.sentence)
            assertEquals(card.meaning, after.meaning)
            assertEquals(4, after.leitnerBox)
            assertEquals(12345L, after.nextReviewAtMs)
            assertEquals(2345L, after.lastReviewedAtMs)
            assertEquals(card.syncId, after.syncId)
            assertEquals(first.added, dao.getAll(Languages.FRENCH.code).size)
        } finally {
            http?.close()
            db.close()
        }
    }
}
