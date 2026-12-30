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
    private fun op(device: String, sequence: Long, id: String, base: Long?, type: String, revision: Long = 0, entity: String = "card", learned: Boolean = false) =
        SyncOperation("$device$sequence", device, sequence, entity, id, base, type,
            if (type.endsWith("delete")) null else if (entity == "list") """{"syncId":"$id","revision":$revision,"lang":"fr","name":"$id"}"""
            else """{"syncId":"$id","revision":$revision,"lang":"fr","word":"$id","learned":$learned}""")

    private fun review(device: String, sequence: Long, id: String, at: Long, revision: Long) =
        SyncOperation("$device$sequence", device, sequence, "review", "$device-review-$sequence", null, "upsert",
            """{"syncId":"$device-review-$sequence","cardSyncId":"$id","timestampMs":$at,"scheduleSnapshot":"{\"syncId\":\"$id\",\"revision\":$revision,\"learned\":true,\"lastReviewedAtMs\":$at}"}""")

    private suspend fun withSync(block: suspend (AppDatabase, suspend (List<SyncOperation>) -> List<Boolean>) -> Unit) = withEngine { database, _, sync -> block(database, sync) }

    private suspend fun withEngine(block: suspend (AppDatabase, DriveSyncEngine, suspend (List<SyncOperation>) -> List<Boolean>) -> Unit) {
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
            block(database, engine) { operations ->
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

    @Test fun keepsALearnedCardThatAnotherDeviceDeleted() = runTest {
        for ((creator, deleter, reader) in listOf(listOf("a", "b", "c"), listOf("b", "a", "c"), listOf("c", "b", "a"))) withSync { database, sync ->
            sync(emptyList())
            sync(listOf(
                op(creator, 1, "learned", null, "upsert", learned = true), op(creator, 2, "new", null, "upsert"),
                op(deleter, 1, "learned", 5, "delete"), op(deleter, 2, "new", 5, "delete"),
                op(reader, 1, "learned", 0, "review_state", 1, learned = true),
            ))
            assertEquals(setOf("learned"), database.words())
        }
    }

    @Test fun asksBeforeADeletionRemovesALearnedCardButNotAnUnstudiedOne() = runTest { withSync { database, sync ->
        val created = listOf(op("a", 1, "learned", null, "upsert", learned = true), op("a", 2, "new", null, "upsert"))
        sync(created)
        sync(created + op("b", 1, "learned", 0, "delete") + op("b", 2, "new", 0, "delete"))
        assertEquals(setOf("learned"), database.words())
        assertEquals(listOf("learned"), database.sync().unresolvedConflicts().map { it.entitySyncId })
    } }

    @Test fun aCardKnowsAllReviewsItReplayedNotOnlyTheLatest() = runTest { withSync { database, sync ->
        sync(listOf(op("a", 1, "x", null, "upsert"), review("a", 2, "x", 10, 1), review("a", 3, "x", 20, 3), review("c", 1, "x", 30, 1)))
        assertEquals(3, database.vocab().getBySyncId("x")!!.syncRevision)
    } }

    /** The deleting device sorts before the creator, so its deletion is replayed before the card exists. */
    @Test fun anInformedDeletionReplayedTooEarlyStillCounts() = runTest {
        val operations = listOf(op("z", 1, "x", null, "upsert"), review("z", 2, "x", 10, 1), op("a", 1, "x", 1, "delete"))
        withSync { database, sync -> sync(operations); assertEquals(emptySet(), database.words()) }
        withSync { database, sync ->
            sync(emptyList())
            repeat(2) { sync(operations) }
            assertEquals(setOf("x"), database.words())
            assertEquals(1, database.sync().unresolvedConflicts().size)
        }
    }

    @Test fun anotherDevicesConflictChoiceDoesNotSilentlyDeleteALearnedCard() = runTest { withSync { database, sync ->
        val created = listOf(op("a", 1, "x", null, "upsert", learned = true))
        sync(created)
        sync(created + op("b", 1, "x", 0, "resolve_delete"))
        assertEquals(setOf("x"), database.words())
        assertEquals(1, database.sync().unresolvedConflicts().size)
    } }

    @Test fun keepingACardKeepsReviewsMadeSinceTheConflict() = runTest { withEngine { database, engine, sync ->
        val created = listOf(op("a", 1, "x", null, "upsert", learned = true))
        sync(created); sync(created + op("b", 1, "x", 0, "delete"))
        val dao = database.vocab()
        val card = dao.getBySyncId("x")!!
        repeat(3) { dao.recordReview(card.copy(leitnerBox = 4, lastReviewedAtMs = 50L + it), ReviewLogEntry(entryId = card.id, lang = "fr", timestampMs = 50L + it, knew = true, boxBefore = 1, boxAfter = 4)) }
        engine.resolveConflicts(database.sync().unresolvedConflicts().map { it.conflictId }, ConflictChoice.KEEP_LOCAL)
        dao.getBySyncId("x")!!.let { assertEquals(4 to 4L, it.leitnerBox to it.syncRevision) }
    } }

    /** One transaction for the whole selection: a failure leaves every conflict open, a success closes them all. */
    @Test fun resolvesSelectedConflictsTogether() = runTest { withEngine { database, engine, sync ->
        val created = listOf(op("a", 1, "x", null, "upsert", learned = true), op("a", 2, "y", null, "upsert", learned = true))
        sync(created); sync(created + op("b", 1, "x", 0, "delete") + op("b", 2, "y", 0, "delete"))
        val dao = database.sync()
        dao.saveConflict(dao.unresolvedConflicts().first().copy(remotePayload = """{"lang":"fr","word":"other"}""", remoteOperationType = "upsert"))
        // Keeping both works for the edited card, but not for the deleted one.
        val ids = dao.unresolvedConflicts().sortedByDescending { it.remoteOperationType }.map { it.conflictId }
        assertFailsWith<IllegalArgumentException> { engine.resolveConflicts(ids, ConflictChoice.KEEP_BOTH) }
        assertEquals(2, dao.unresolvedConflicts().size)
        assertEquals(setOf("x", "y"), database.words())
        engine.resolveConflicts(ids, ConflictChoice.KEEP_LOCAL)
        assertEquals(emptyList(), dao.unresolvedConflicts())
        assertEquals(setOf("x", "y"), database.words())
        // A second tap must not undo or repeat a settled choice.
        engine.resolveConflicts(ids, ConflictChoice.KEEP_DRIVE)
        assertEquals(setOf("x", "y"), database.words())
    } }

    /** Restoring rolls the journal back; what was uploaded since must stay in the uploaded file and come back here. */
    @Test fun restoringKeepsWorkUploadedAfterTheBackup() = runTest { withSync { database, sync ->
        val dao = database.vocab()
        sync(emptyList())
        dao.insert(VocabEntry(lang = "fr", word = "old", syncId = "old"))
        val journal = database.sync().operationsForDevice("mac").map(SyncWireFormat::toWire)
        // The backup knows "old" only; "later" and a review of "old" were uploaded after it, and one card is new since the restore.
        val later = listOf(op("mac", 2, "later", null, "upsert"), review("mac", 3, "old", 10, 1))
        dao.insert(VocabEntry(lang = "fr", word = "new", syncId = "new"))
        database.sync().setMetadata(SyncMetadataEntry("restore_pending", "1"))
        repeat(2) { sync(journal + later) }
        assertEquals(setOf("old", "later", "new"), database.words())
        assertTrue(dao.getBySyncId("old")!!.learned)
        val own = database.sync().operationsForDevice("mac")
        assertEquals(listOf("old", "later", "mac-review-3", "new"), own.map { it.entitySyncId })
        assertEquals(own.size, own.map { it.sequence }.distinct().size)
        dao.insert(VocabEntry(lang = "fr", word = "next", syncId = "next"))
        assertEquals("next", database.sync().operationsForDevice("mac").last().entitySyncId)
    } }

    /** Marks a reviewed card as learned by hand, then replays its review on this device and on a new one. */
    @Test fun replayingAReviewKeepsALaterManualChange() = runTest {
        var journal = emptyList<SyncOperation>()
        withSync { database, sync ->
            val dao = database.vocab()
            sync(emptyList())
            val card = dao.getById(dao.insert(VocabEntry(lang = "fr", word = "x", syncId = "x")))!!
            val reviewed = card.copy(leitnerBox = 3, lastReviewedAtMs = 10, nextReviewAtMs = 20)
            val logId = assertNotNull(dao.recordReview(reviewed, ReviewLogEntry(entryId = card.id, lang = "fr", timestampMs = 10, knew = true, boxBefore = 2, boxAfter = 3)))
            dao.update(dao.getById(card.id)!!.copy(learned = true))
            journal = database.sync().operationsForDevice("mac").map(SyncWireFormat::toWire)
            sync(journal)
            assertTrue(dao.getById(card.id)!!.learned)
            // An undo still goes back to the state before the review.
            dao.undoReview(card, logId)
            val undone = database.sync().operationsForDevice("mac").map(SyncWireFormat::toWire)
            withSync { other, otherSync ->
                otherSync(undone.map { it.copy(deviceId = "phone") })
                other.vocab().getBySyncId("x")!!.let { assertEquals(false to 1, it.learned to it.leitnerBox) }
            }
        }
        withSync { database, sync ->
            sync(journal.map { it.copy(deviceId = "phone") })
            assertTrue(database.vocab().getBySyncId("x")!!.learned)
            // An older review of a third device arrives late.
            sync(journal.map { it.copy(deviceId = "phone") } + SyncOperation("old", "a", 1, "review", "old", null, "upsert",
                """{"syncId":"old","cardSyncId":"x","timestampMs":5,"scheduleSnapshot":"{\"syncId\":\"x\",\"revision\":1,\"learned\":false,\"leitnerBox\":1,\"lastReviewedAtMs\":5}"}"""))
            assertTrue(database.vocab().getBySyncId("x")!!.learned)
        }
    }

    @Test fun aDeckThatStillHoldsLearnedCardsIsNotDeletedUnderThem() = runTest { withSync { database, sync ->
        val created = listOf(op("a", 1, "deck", null, "upsert", entity = "list"))
        sync(created)
        val vocab = database.vocab()
        val deck = vocab.getListBySyncId("deck")!!
        vocab.insertRaw(VocabEntry(lang = "fr", word = "x", syncId = "x", listId = deck.id, learned = true))
        vocab.insertRaw(VocabEntry(lang = "fr", word = "lost", syncId = "lost", listId = 999))
        sync(created + op("b", 1, "x", 0, "delete") + op("b", 2, "deck", 0, "delete", entity = "list"))
        assertEquals(deck.id, vocab.getBySyncId("x")!!.listId)
        assertEquals(setOf("deck"), vocab.allLists().map { it.syncId }.toSet())
        assertNull(vocab.getBySyncId("lost")!!.listId, "cards of a deck that no longer exists are unfiled")
    } }

    @Test fun aReviewTheDeletingDeviceNeverSawOverrulesTheDeletion() = runTest {
        for (reviewer in listOf("a", "z")) withSync { database, sync ->
            sync(listOf(op("m", 1, "x", null, "upsert"), op("n", 1, "x", 0, "delete"), op(reviewer, 1, "x", 0, "review_state", 1, learned = true)))
            assertEquals(setOf("x"), database.words())
        }
    }

    /** Restores a backup in which the deletions were already replayed, then syncs it and a second device that lost the cards. */
    @Test fun restoredCardsSurviveEveryLaterSyncAndReturnToOtherDevices() = runTest {
        val remote = listOf(
            op("z", 1, "root", null, "upsert", entity = "list"), op("z", 2, "x", null, "upsert"),
            op("b", 1, "x", 7, "delete"), op("b", 2, "root", 7, "delete", entity = "list"),
            op("c", 1, "x", 0, "resolve_upsert", 1),
        )
        var emitted = emptyList<SyncOperation>()
        withSync { database, sync ->
            val vocab = database.vocab()
            vocab.insertListRaw(VocabList(lang = "fr", name = "root", syncId = "root"))
            // Removed elsewhere together with its parent, without an operation of its own.
            val lesson = vocab.insertListRaw(VocabList(lang = "fr", name = "lesson", syncId = "lesson", parentSyncId = "root", datasetLesson = "1"))
            val card = vocab.insertRaw(VocabEntry(lang = "fr", word = "x", syncId = "x", listId = lesson, learned = true, leitnerBox = 5))
            vocab.insertReviewLogRaw(ReviewLogEntry(entryId = card, lang = "fr", timestampMs = 5, knew = true, boxBefore = 5, boxAfter = 5, syncId = "review"))
            val dao = database.sync()
            remote.filter { it.deviceId == "b" }.forEach { dao.markApplied(AppliedSyncOperation(it.operationId, it.deviceId, it.sequence)) }
            listOf("first_sync_completed", "initial_sync_seeded", "restore_pending").forEach { dao.setMetadata(SyncMetadataEntry(it, "1")) }
            sync(remote)
            assertTrue(vocab.getBySyncId("x")!!.learned)
            emitted = dao.operationsForDevice("mac").map(SyncWireFormat::toWire)
            assertEquals(listOf(false), sync(remote + emitted))
            assertEquals(setOf("x"), database.words())
            assertEquals(setOf("root", "lesson"), vocab.allLists().map { it.syncId }.toSet())
        }
        // The restored device may sort before or after the one that deleted.
        for (name in listOf("a", "y")) withSync { database, sync ->
            val restored = emitted.map { it.copy(deviceId = name) }
            sync(remote.filter { it.deviceId != "c" })
            assertEquals(emptySet(), database.words())
            repeat(2) { sync(remote.filter { it.deviceId != "c" } + restored) }
            val card = database.vocab().getBySyncId("x")!!
            assertTrue(card.learned)
            assertEquals("lesson", database.vocab().getListById(card.listId!!)!!.syncId)
            assertEquals(card.id, database.vocab().getReviewBySyncId("review")!!.entryId)
            // A deletion made after seeing the restored card is not ignored: the user decides.
            sync(remote.filter { it.deviceId != "c" } + restored + op("b", 3, "x", card.syncRevision, "delete"))
            assertEquals(setOf("x"), database.words())
            assertEquals(listOf("delete"), database.sync().unresolvedConflicts().map { it.remoteOperationType })
        }
        // A new device replays everything at once.
        for (name in listOf("a", "y")) withSync { database, sync ->
            sync(remote + emitted.map { it.copy(deviceId = name) })
            assertEquals(setOf("x"), database.words())
            assertEquals(emptyList(), database.sync().unresolvedConflicts())
        }
    }
}
