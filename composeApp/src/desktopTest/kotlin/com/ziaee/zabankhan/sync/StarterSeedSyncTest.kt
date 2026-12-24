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
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Sign-in on the first screen, then a language tap: starter decks must not end up twice. */
class StarterSeedSyncTest {
    @Test fun seedingBeforeTheFirstSyncDuplicatesTheStarterDeck() = runTest {
        assertEquals(2, decksOnNewDevice(syncBeforeSeeding = false))
    }

    @Test fun seederThatSyncsFirstKeepsOneStarterDeck() = runTest {
        assertEquals(1, decksOnNewDevice(syncBeforeSeeding = true))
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
