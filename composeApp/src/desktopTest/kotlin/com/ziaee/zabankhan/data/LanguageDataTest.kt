package com.ziaee.zabankhan.data

import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.room.useWriterConnection
import com.ziaee.zabankhan.assistant.FeedbackCache
import com.ziaee.zabankhan.backup.dropCachesFromBackup
import java.nio.file.Files
import kotlinx.coroutines.test.runTest
import kotlin.test.*
import okio.Path.Companion.toPath

class LanguageDataTest {
    private suspend fun withDatabase(block: suspend (AppDatabase, java.io.File) -> Unit) {
        val directory = Files.createTempDirectory("zabankhan-language-").toFile()
        val file = directory.resolve("test.db")
        val database = desktopDatabase(file.absolutePath)
        try { block(database, file) } finally { database.close(); directory.deleteRecursively() }
    }

    private suspend fun AppDatabase.fill(lang: String, id: Long) {
        val dao = migration()
        dao.insertFolder(LibraryFolder(id = id, lang = lang, name = "Folder"))
        dao.insertText(TextDocument(id = id, lang = lang, title = "Text", body = "Body"))
        dao.insertHighlight(HighlightEntry(id = id, textId = id, startOffset = 0, endOffset = 2, colorKey = "yellow"))
        dao.insertTag(LibraryTag(id = id, name = "Tag", createdAtMs = 1, lang = lang))
        dao.insertTagRef(TextTagCrossRef(textId = id, tagId = id))
        dao.insertActivity(ActivityLogEntry(date = "2026-12-30", lang = lang, readingMs = 1))
        pdfInk().upsert(PdfInk(id = id, textId = id, page = 1, strokes = "ink"))
        vocab().insert(VocabEntry(lang = lang, word = "word-$lang"))
        val video = savedVideoStableKey(lang, "abcdefghijk", "")
        savedVideos().upsert(SavedVideoEntity(video, lang, "abcdefghijk", "", "", "Video", "Channel", true, 1))
        videoPlaylists().upsert(VideoPlaylistEntity("list-$lang", lang, "Study", 1, 1))
        videoPlaylists().add(VideoPlaylistMembershipEntity("list-$lang", video, 1))
        for (key in listOf("watch:history:$lang", "watch:captions:$lang:v", "watch:caption-correction:$lang:v:1", "feedback:$lang:x", "dataset:$lang:seeded_version", "pdf:page-count:$id"))
            cache().put(CacheEntry(key, "x"))
    }

    private suspend fun AppDatabase.sizes(): Map<String, Long> = useWriterConnection { connection ->
        listOf("vocab", "texts", "library_folders", "library_tags", "text_tags", "highlights", "pdf_ink", "activity_log", "saved_videos",
            "video_playlists", "video_playlist_memberships", "kv_cache").associateWith { table ->
            connection.usePrepared("SELECT COUNT(*) FROM $table") { it.step(); it.getLong(0) }
        }
    }

    @Test fun deletesOneLanguageLeavesTheOtherAndTellsOtherDevices() = runTest {
        withDatabase { database, _ ->
            database.fill("fr", 1)
            val french = database.sizes()
            assertTrue(french.values.all { it > 0 }, "$french")
            database.fill("es", 2)
            assertEquals(LanguageDataCounts(1, 1, 1), database.languageData().counts("es"))

            deleteLanguageRows(database, "es")

            assertEquals(french, database.sizes())
            assertEquals(LanguageDataCounts(1, 1, 1), database.languageData().counts("fr"))
            assertEquals(LanguageDataCounts(0, 0, 0), database.languageData().counts("es"))
            assertEquals(1, database.sync().allOperations().count { it.entityType == "card" && it.operationType == "delete" })
        }
    }

    @Test fun backupCopyDropsOnlyWhatCanBeFetchedAgain() = runTest {
        withDatabase { database, file ->
            val cache = database.cache()
            cache.put(CacheEntry("watch:captions:fr:a", """{"title":"${"x".repeat(200_000)}","source":"youtube"}"""))
            cache.put(CacheEntry("watch:captions:fr:b", """{"title":"mine","source":"file"}"""))
            cache.put(CacheEntry("watch:captions:fr:c", """{"title":"old"}"""))
            cache.put(CacheEntry("feedback:fr:d", "answer"))
            cache.put(CacheEntry("watch:history:fr", "history"))
            database.useWriterConnection { connection -> connection.usePrepared("PRAGMA wal_checkpoint(TRUNCATE)") { it.step() } }
            val copy = file.resolveSibling("copy.db")
            file.copyTo(copy)
            dropCachesFromBackup(copy.path.toPath())

            assertTrue(copy.length() < file.length() - 150_000)
            assertFalse(file.resolveSibling("copy.db-wal").let { it.exists() && it.length() > 0 })
            val restored = desktopDatabase(copy.path)
            try {
                assertNull(restored.cache().get("watch:captions:fr:a"))
                assertNull(restored.cache().get("feedback:fr:d"))
                for (kept in listOf("watch:captions:fr:b", "watch:captions:fr:c", "watch:history:fr")) assertNotNull(restored.cache().get(kept), kept)
            } finally { restored.close() }
            assertNotNull(cache.get("watch:captions:fr:a")) // the live database is not touched
        }
    }

    @Test fun savedFeedbackStaysUntilTheChosenAge() = runTest {
        withDatabase { database, _ ->
            val day = 86_400_000L
            val cache = FeedbackCache(database)
            database.cache().put(CacheEntry("feedback:fr:old", "old", updatedAtMs = 0))
            database.cache().put(CacheEntry("feedback:fr:new", "new", updatedAtMs = 20 * day))
            database.cache().put(CacheEntry("other", "other", updatedAtMs = 0))
            cache.deleteOld(0, now = 400 * day)
            assertEquals("old", cache.get("feedback:fr:old"))
            cache.deleteOld(30, now = 40 * day)
            assertNull(cache.get("feedback:fr:old"))
            assertEquals("new", cache.get("feedback:fr:new"))
            assertTrue(cache.sizeBytes() > 0)
            cache.clear()
            assertEquals(0, cache.sizeBytes())
            assertEquals("other", database.cache().get("other"))
        }
    }

    @Test fun clearsThePreferencesOfOneLanguage() {
        val days = stringPreferencesKey("daily_plan_days")
        val done = stringSetPreferencesKey("resources_done")
        val prefs = mutablePreferencesOf(
            stringPreferencesKey("dictation_results:es") to "x", stringPreferencesKey("dictation_results:fr") to "x",
            stringPreferencesKey("learning_practice:es:1") to "x", days to """{"2026-12-30|es":1,"2026-12-30|fr":2}""",
            done to setOf("note:es:1", "note:fr:1", "lesson:es-1", "lesson:fr-1"),
        )
        clearLanguagePreferences(prefs, "es", setOf("es-1"))
        assertEquals(setOf("dictation_results:fr", "daily_plan_days", "resources_done"), prefs.asMap().keys.map { it.name }.toSet())
        assertEquals("""{"2026-12-30|fr":2}""", prefs[days])
        assertEquals(setOf("note:fr:1", "lesson:fr-1"), prefs[done])
    }

    @Test fun deletesOnlyUnusedFilesInsideTheAppsFolder() {
        val files = listOf("/app/files/pdfs/a.pdf", "/app/files/pdfs/shared.pdf", "/app/files/settings.db", "/home/me/movie.mp4", "/app/files/../secret/x", "", "pdfs/b.pdf")
        assertEquals(setOf("/app/files/pdfs/a.pdf".toPath(), "/app/files/pdfs/b.pdf".toPath()), ownedFilesToDelete("/app/files", files, listOf("/app/files/pdfs/shared.pdf")))
    }
}
