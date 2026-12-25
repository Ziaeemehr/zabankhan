package com.ziaee.zabankhan.sync

import com.ziaee.zabankhan.content.DatasetRepository
import com.ziaee.zabankhan.content.DatasetSeeder
import com.ziaee.zabankhan.data.*
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.translate.InMemoryKeyValueCache
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import java.nio.file.Files
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** Sign-in on the first screen, then a language tap: starter decks must not end up twice. */
class StarterSeedSyncTest {
    @Test fun seedingBeforeTheFirstSyncDuplicatesTheStarterDeck() = runTest {
        assertEquals(2, decksOnNewDevice(syncBeforeSeeding = false))
    }

    @Test fun seederThatSyncsFirstKeepsOneStarterDeck() = runTest {
        assertEquals(1, decksOnNewDevice(syncBeforeSeeding = true))
    }

    @Test fun serverStartersReplaceTheBundledDemoAndStayOutsideFolders() = runTest {
        val directory = Files.createTempDirectory("zabankhan-starter-").toFile()
        System.setProperty("zabankhan.home", directory.absolutePath)
        val db = desktopDatabase(directory.resolve("app.db").absolutePath)
        val http = HttpClient(MockEngine { request ->
            when (request.url.encodedPath.substringAfter("/dataset/")) {
                "manifest.json" -> respond("""{"version":20,"meaningLanguage":"fa","gradedStoriesFolder":"Histoires","lessonLabel":"Leçon",
                    "decks":[{"id":"s-words","name":"Mots","level":"A1","kind":"words","file":"decks/s.json","count":1,"starter":true}],
                    "stories":[{"id":"s-texts","name":"Textes","level":"A1","source":"Zabankhan","file":"stories/s.json","count":1,"starter":true},
                      {"id":"more","name":"Plus","level":"A1","source":"Zabankhan","file":"stories/more.json","count":1}]}""")
                "decks/s.json" -> respond("""[{"w":"la pomme","m":"سیب","s":"Une pomme.","l":""}]""")
                "stories/s.json" -> respond("""[{"key":"dataset:starter:fr:a","title":"Un","body":"Texte."}]""")
                "stories/more.json" -> respond("""[{"key":"dataset:more:fr:b","title":"Deux","body":"Texte."}]""")
                else -> respond("", HttpStatusCode.NotFound)
            }
        })
        try {
            val repository = DatasetRepository(db, Languages.FRENCH, "fa", http)
            DatasetSeeder.seedIfNeeded(repository, db, InMemoryKeyValueCache())
            assertEquals(listOf("la pomme"), db.vocab().getAll("fr").map { it.word })
            assertEquals(listOf<Pair<String, Long?>>("Un" to null), db.texts().observeAll("fr").first().map { it.title to it.folderId })
            repository.installStories(repository.loadManifest().stories.single { it.id == "more" })
            assertNotNull(db.texts().observeAll("fr").first().single { it.title == "Deux" }.folderId)
        } finally { db.close(); http.close(); directory.deleteRecursively() }
    }

    private suspend fun decksOnNewDevice(syncBeforeSeeding: Boolean): Int {
        val directory = Files.createTempDirectory("zabankhan-seed-").toFile()
        System.setProperty("zabankhan.home", directory.absolutePath)
        val old = desktopDatabase(directory.resolve("old.db").absolutePath)
        val new = desktopDatabase(directory.resolve("new.db").absolutePath)
        var remote = emptyList<SyncOperation>()
        val http = HttpClient(MockEngine { request ->
            val path = request.url.encodedPath
            when {
                request.url.host.endsWith("github.io") -> respond("", HttpStatusCode.NotFound)
                request.method != HttpMethod.Get -> respond("{}")
                path.endsWith("/about") -> respond("""{"user":{"permissionId":"acct"}}""")
                path.endsWith("/files") -> respond(
                    if (remote.isEmpty()) """{"files":[]}"""
                    else """{"files":[{"id":"old","name":"${DRIVE_SYNC_FILE_PREFIX}old.json"}]}""")
                else -> respond(SyncWireFormat.encode(DeviceChangeFile(1, "acct", "old", remote.maxOf { it.sequence }, remote)).decodeToString())
            }
        })
        try {
            suspend fun seed(db: AppDatabase, beforeFreshCheck: suspend () -> Unit = {}) = DatasetSeeder.seedIfNeeded(
                DatasetRepository(db, Languages.FRENCH, "fa", http), db, InMemoryKeyValueCache(), beforeFreshCheck)
            seed(old)
            DriveSyncEngine(old, http, "old").syncOnce("token")
            remote = old.sync().operationsForDevice("old").map(SyncWireFormat::toWire)
            val engine = DriveSyncEngine(new, http, "new")
            if (syncBeforeSeeding) seed(new) { engine.syncOnce("token") } else { seed(new); engine.syncOnce("token") }
            return new.vocab().allLists().count { it.datasetPackKey != null }
        } finally { old.close(); new.close(); http.close(); directory.deleteRecursively() }
    }
}
