package com.ziaee.zabankhan.sync

import com.ziaee.zabankhan.data.*
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpMethod
import java.nio.file.Files
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class DriveSyncDeleteTest {
    private fun op(device: String, sequence: Long, id: String, base: Long?, type: String, revision: Long = 0, entity: String = "card") =
        SyncOperation("$device$sequence", device, sequence, entity, id, base, type,
            if (type.endsWith("delete")) null else if (entity == "list") """{"syncId":"$id","revision":$revision,"lang":"fr","name":"$id"}"""
            else """{"syncId":"$id","revision":$revision,"lang":"fr","word":"$id","learned":true}""")

    private suspend fun withSync(block: suspend (AppDatabase, suspend (List<SyncOperation>) -> List<Boolean>) -> Unit) {
        val directory = Files.createTempDirectory("zabankhan-sync-").toFile()
        val database = desktopDatabase(directory.resolve("test.db").absolutePath)
        var files = emptyMap<String, List<SyncOperation>>()
        val http = HttpClient(MockEngine { request ->
            val path = request.url.encodedPath
            respond(when {
                request.method != HttpMethod.Get -> "{}"
                path.endsWith("/about") -> """{"user":{"permissionId":"acct"}}"""
                path.endsWith("/files") -> files.keys.joinToString(",", """{"files":[""", "]}") { """{"id":"$it","name":"$DRIVE_SYNC_FILE_PREFIX$it.json"}""" }
                else -> path.substringAfterLast('/').let { device ->
                    SyncWireFormat.encode(DeviceChangeFile(1, "acct", device, files.getValue(device).maxOf { it.sequence }, files.getValue(device))).decodeToString()
                }
            })
        })
        try {
            val engine = DriveSyncEngine(database, http, "mac")
            block(database) { operations ->
                files = operations.groupBy { it.deviceId }
                val backups = mutableListOf<Boolean>()
                engine.syncOnce("token") { backups += it }
                backups
            }
        } finally { database.close(); http.close(); directory.deleteRecursively() }
    }
    private suspend fun AppDatabase.words() = vocab().getAll("fr").map { it.word }.toSet()

    /** The order of device names must not decide whether a deleted card survives. */
    @Test fun followsADeletionHiddenByAnotherDevicesEdit() = runTest {
        for ((creator, editor, deleter) in listOf(listOf("a", "b", "c"), listOf("b", "c", "a"), listOf("c", "a", "b"))) withSync { database, sync ->
            sync(listOf(
                op(creator, 1, "deck", null, "upsert", entity = "list"), op(creator, 2, "gone", null, "upsert"), op(creator, 3, "kept", null, "upsert"),
                op(editor, 1, "gone", 0, "upsert", 1),
                op(deleter, 1, "gone", 0, "delete"), op(deleter, 2, "deck", 0, "delete", entity = "list"),
            ))
            assertEquals(setOf("kept"), database.words())
            assertEquals(emptyList(), database.vocab().allLists())
            assertEquals(emptyList(), database.sync().unresolvedConflicts())
        }
    }

    @Test fun repairsADatabaseLeftWithConflictsAndBacksItUpFirst() = runTest { withSync { database, sync ->
        val operations = listOf(op("a", 1, "gone", null, "upsert"), op("b", 1, "gone", 0, "delete"))
        val dao = database.sync()
        database.vocab().insertRaw(VocabEntry(lang = "fr", word = "gone", syncId = "gone", syncRevision = 1))
        operations.forEach { dao.markApplied(AppliedSyncOperation(it.operationId, it.deviceId, it.sequence)) }
        listOf("first_sync_completed", "initial_sync_seeded").forEach { dao.setMetadata(SyncMetadataEntry(it, "1")) }
        dao.saveConflict(SyncConflict("b:b1", "card", "gone", "local-current", "b1", "{}", "", remoteOperationType = "delete"))
        assertEquals(listOf(true), sync(operations))
        assertEquals(emptySet(), database.words())
        assertEquals(emptyList(), dao.unresolvedConflicts())
        assertEquals(listOf(false), sync(operations))
    } }

    @Test fun stillAsksWhenThisDeviceEditedTheCard() = runTest { withSync { database, sync ->
        val created = op("a", 1, "mine", null, "upsert")
        sync(listOf(created))
        database.vocab().update(database.vocab().getAll("fr").single().copy(meaning = "edited"))
        sync(listOf(created, op("b", 1, "mine", 0, "delete")))
        assertEquals(setOf("mine"), database.words())
        assertEquals(1, database.sync().unresolvedConflicts().size)
    } }

    @Test fun keepsADeletedDeckThatHoldsAnotherDeckAndDoesNotBackUpEverySync() = runTest { withSync { database, sync ->
        val created = listOf(op("a", 1, "root", null, "upsert", entity = "list"))
        sync(created)
        val dao = database.vocab()
        dao.insertList(VocabList(lang = "fr", name = "mine", parentSyncId = "root"))
        val operations = created + op("b", 1, "root", 1, "delete", entity = "list")
        sync(operations)
        assertEquals(setOf("root", "mine"), dao.allLists().map { it.name }.toSet())
        assertEquals(listOf(false), sync(operations))
    } }

    @Test fun keepsCardsThatWereRestoredOrDeliberatelyKept() {
        val delete = op("a", 2, "x", 0, "delete")
        assertEquals(setOf("card" to "x"), settledDeletes(listOf(op("a", 1, "x", null, "upsert"), delete)))
        assertEquals(emptySet(), settledDeletes(listOf(delete, op("a", 3, "x", null, "upsert"))))
        assertEquals(emptySet(), settledDeletes(listOf(delete, op("b", 1, "x", 0, "resolve_upsert", 1))))
        assertEquals(setOf("card" to "x"), settledDeletes(listOf(op("b", 1, "x", 0, "resolve_upsert", 1), op("b", 2, "x", 1, "delete"))))
    }
}
