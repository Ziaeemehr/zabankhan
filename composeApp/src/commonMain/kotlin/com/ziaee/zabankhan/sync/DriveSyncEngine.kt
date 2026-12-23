package com.ziaee.zabankhan.sync

import androidx.room.immediateTransaction
import androidx.room.useWriterConnection
import com.ziaee.zabankhan.backup.DriveBackupClient
import com.ziaee.zabankhan.data.*
import io.ktor.client.HttpClient
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlin.time.Clock

data class SyncResult(
    val uploadedOperations: Int,
    val appliedOperations: Int,
    val conflicts: Int,
    val lastSuccessfulSyncMs: Long,
)

enum class ConflictChoice { KEEP_LOCAL, KEEP_DRIVE, KEEP_BOTH }

class DriveSyncEngine(
    private val database: AppDatabase,
    private val http: HttpClient,
    private val deviceId: String,
) {
    private val drive = DriveBackupClient(http)
    private val mutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun syncOnce(
        token: String,
        beforeApply: suspend (needsBackup: Boolean) -> Unit = {},
    ): SyncResult = mutex.withLock {
        val accountId = drive.accountId(token)
        val syncDao = database.sync()
        val savedAccountId = syncDao.getMetadata("account_id")
        require(savedAccountId == null || savedAccountId == accountId) {
            "Drive is signed in to a different Google account than the account used for this sync."
        }

        val listedFiles = drive.listSyncFiles(token)
        require(listedFiles.map { it.name }.distinct().size == listedFiles.size) {
            "Drive contains duplicate sync files for a device. No data was applied; remove the duplicate sync file and try again."
        }
        val remoteFiles = listedFiles.map { remote ->
            val remoteDeviceId = remote.name.removePrefix(DRIVE_SYNC_FILE_PREFIX).removeSuffix(".json")
            val decoded = SyncWireFormat.decode(drive.downloadSyncFile(token, remote.id), accountId, remoteDeviceId)
            remoteDeviceId to decoded.file
        }
        syncDao.setMetadata(SyncMetadataEntry("account_id", accountId))
        database.vocab().seedInitialSyncJournal()
        syncDao.assignUnattributedOperations(deviceId)
        syncDao.setMetadata(SyncMetadataEntry("device_id", deviceId))

        val restorePending = syncDao.getMetadata("restore_pending") == "1"
        val initial = syncDao.getMetadata("first_sync_completed") != "1"
        val remoteOperations = remoteFiles.flatMap { it.second.operations }
            .sortedWith(compareBy<SyncOperation>({ it.deviceId }, { it.sequence }, { it.operationId }))
        val needsBackup = restorePending || initial || remotelyDeletedEntities(remoteOperations).let { (cards, lists) -> cards.isNotEmpty() || lists.isNotEmpty() }
        if (needsBackup || remoteOperations.isNotEmpty()) beforeApply(needsBackup)

        var appliedCount = 0
        val skippedDeletes = mutableSetOf<String>()
        val reemittedReviewIds = mutableSetOf<String>()
        val localOperationIds = syncDao.allOperations().mapTo(mutableSetOf()) { it.operationId }
        val skippedOperationIds = if (restorePending) opsToSkipAfterRestore(remoteOperations, localOperationIds, deviceId) else emptySet()
        val unresolvedCount = database.useWriterConnection { connection -> connection.immediateTransaction {
            val sync = database.sync()
            var pending = remoteOperations
            val deletedParents = mutableSetOf<String>()
            var progress: Boolean
            do {
                progress = false
                val deferred = mutableListOf<SyncOperation>()
                for (operation in pending) {
                    if (sync.wasApplied(operation.operationId)) continue
                    if (operation.operationId in skippedOperationIds) {
                        sync.markApplied(AppliedSyncOperation(operation.operationId, operation.deviceId, operation.sequence))
                        if (operation.entityType == "list" || operation.entityType == "card") skippedDeletes += operation.entityType + "\u0000" + operation.entitySyncId
                        appliedCount++
                        progress = true
                        continue
                    }
                    val applied = applyOperation(operation, sync)
                    if (applied) {
                        sync.markApplied(AppliedSyncOperation(operation.operationId, operation.deviceId, operation.sequence))
                        if (operation.entityType == "list" && operation.operationType in setOf("delete", "resolve_delete")) {
                            deletedParents += operation.entitySyncId
                        }
                        appliedCount++
                        progress = true
                    } else deferred += operation
                }
                pending = deferred
            } while (progress && pending.isNotEmpty())
            if (restorePending) {
                val vocab = database.vocab()
                skippedDeletes.filter { it.startsWith("list\u0000") }.forEach { key ->
                    val syncId = key.substringAfter('\u0000')
                    vocab.getListBySyncId(syncId)?.let { vocab.resolveList(syncId, it, it.syncRevision) }
                }
                skippedDeletes.filter { it.startsWith("card\u0000") }.forEach { key ->
                    val syncId = key.substringAfter('\u0000')
                    vocab.getBySyncId(syncId)?.let { current ->
                        val resolved = current.copy(syncRevision = current.syncRevision + 1L)
                        vocab.resolveCard(syncId, current, current.syncRevision)
                        reemittedReviewIds += vocab.reemitReviewsForCard(resolved)
                    }
                }
                skippedDeletes.filter { it.startsWith("review\u0000") }.forEach { key ->
                    val syncId = key.substringAfter('\u0000')
                    if (syncId !in reemittedReviewIds) vocab.getReviewBySyncId(syncId)?.let { review ->
                        vocab.getById(review.entryId)?.let { card -> vocab.reemitReview(review, card) }
                    }
                }
                sync.clearMetadata("restore_pending")
            }
            deletedParents += settleRemoteDeletes(remoteOperations, sync)
            for (parent in deletedParents) database.vocab().removeEmptyOrphanedDatasetLessons(parent)
            sync.setMetadata(SyncMetadataEntry("first_sync_completed", "1"))
            sync.unresolvedConflicts().size
        } }

        val ownOperations = syncDao.operationsForDevice(deviceId)
        val lastSequence = ownOperations.maxOfOrNull { it.sequence } ?: 0L
        val ownFile = DeviceChangeFile(
            schemaVersion = DRIVE_SYNC_SCHEMA_VERSION,
            accountId = accountId,
            deviceId = deviceId,
            lastSequence = lastSequence,
            operations = ownOperations.map(SyncWireFormat::toWire),
        )
        drive.uploadSyncFile(token, deviceId, SyncWireFormat.encode(ownFile))
        val successAt = Clock.System.now().toEpochMilliseconds()
        syncDao.setMetadata(SyncMetadataEntry("last_successful_sync_ms", successAt.toString()))
        SyncResult(ownOperations.size, appliedCount, unresolvedCount, successAt)
    }

    /** Cards and lists still present here that another device deleted and this device never edited. */
    private suspend fun remotelyDeletedEntities(remote: List<SyncOperation>): Pair<Set<String>, List<VocabList>> {
        val vocab = database.vocab()
        val edited = database.sync().locallyEditedEntities().toSet()
        val deleted = settledDeletes(remote).filterNot { it.second in edited }
        val present = vocab.cardSyncIds().toSet()
        val cards = deleted.filter { it.first == "card" && it.second in present }.mapTo(mutableSetOf()) { it.second }
        val lists = vocab.allLists()
        suspend fun emptied(list: VocabList) = vocab.getByListId(list.id).all { it.syncId in cards }
        val deletedLists = deleted.filter { it.first == "list" }.mapTo(mutableSetOf()) { it.second }
        var removable = lists.filter { it.syncId in deletedLists && emptied(it) }
        // Dataset decks have fixed IDs: one that still holds cards or decks was imported again or is in use here.
        // Generated lesson decks do not count; they go with their parent once they are empty.
        while (true) {
            val removed = removable.mapTo(mutableSetOf()) { it.syncId }
            val next = removable.filter { parent -> lists.none { child ->
                child.parentSyncId == parent.syncId && child.syncId !in removed &&
                    !(child.datasetLesson?.let { datasetLessonSyncId(parent.syncId, it) } == child.syncId && emptied(child))
            } }
            if (next.size == removable.size) return cards to next
            removable = next
        }
    }

    /**
     * Devices replay in device order, so an edit by one device can hide a deletion by another. With no edit
     * of our own there is nothing to ask the user: follow the deletion, whatever order it arrived in.
     */
    private suspend fun settleRemoteDeletes(remote: List<SyncOperation>, sync: SyncDao): Set<String> {
        val vocab = database.vocab()
        val (cards, lists) = remotelyDeletedEntities(remote)
        cards.forEach { id -> vocab.getBySyncId(id)?.let { vocab.deleteRaw(it) } }
        lists.forEach { vocab.deleteListRaw(it) }
        val removedLists = lists.mapTo(mutableSetOf()) { it.syncId }
        val settled = cards + removedLists
        val now = Clock.System.now().toEpochMilliseconds()
        if (settled.isNotEmpty()) sync.unresolvedConflicts().filter { it.entitySyncId in settled }
            .forEach { sync.markConflictResolved(it.conflictId, now) }
        return removedLists
    }

    private suspend fun applyOperation(operation: SyncOperation, sync: SyncDao): Boolean = when (operation.entityType) {
        "card" -> applyCard(operation, sync)
        "list" -> applyList(operation, sync)
        "review" -> applyReview(operation)
        else -> error("Drive data contains an unsupported entity type")
    }

    private suspend fun applyCard(operation: SyncOperation, sync: SyncDao): Boolean {
        if (operation.operationType == "review_state") return true // The associated review event carries a replayable schedule snapshot.
        val vocab = database.vocab()
        val existing = vocab.getBySyncId(operation.entitySyncId)
        val resolving = operation.operationType.startsWith("resolve_")
        if (operation.operationType == "delete" || operation.operationType == "resolve_delete") {
            if (existing == null) return true
            if (!resolving && existing.syncRevision != operation.baseRevision) {
                saveConflict(operation, "card", existing.syncId, cardJson(existing, vocab), sync)
                return true
            }
            vocab.deleteRaw(existing)
            return true
        }
        val payload = parsePayload(operation.payload)
        val revision = payload.long("revision") ?: return true
        if (operation.deviceId == deviceId && existing != null && existing.syncRevision >= revision) return true
        val listSyncId = payload.string("listSyncId")
        val list = listSyncId?.let { vocab.getListBySyncId(it) }
        if (listSyncId != null && list == null) return false
        val localListId = list?.id
        val incoming = VocabEntry(
            id = existing?.id ?: 0L,
            lang = payload.string("lang") ?: return true,
            word = payload.string("word") ?: return true,
            sentence = payload.string("sentence").orEmpty(),
            textId = existing?.textId,
            imageBase64 = payload.cardImage(existing?.imageBase64),
            meaning = payload.string("meaning"),
            dictionaryUrl = payload.string("dictionaryUrl"),
            meaningLang = payload.string("meaningLang") ?: "fa",
            listId = localListId,
            learned = payload.boolean("learned") ?: false,
            createdAtMs = payload.long("createdAtMs") ?: 0L,
            leitnerBox = payload.long("leitnerBox")?.toInt() ?: 1,
            nextReviewAtMs = payload.long("nextReviewAtMs") ?: 0L,
            lastReviewedAtMs = payload.long("lastReviewedAtMs"),
            syncId = operation.entitySyncId,
            syncRevision = revision,
        )
        if (resolving) {
            if (existing == null) vocab.insertRaw(incoming) else vocab.updateRaw(incoming)
            return true
        }
        if (existing == null && operation.baseRevision != null && hasConcurrentEdit(operation, sync)) {
            saveConflict(operation, "card", operation.entitySyncId, "", sync)
            return true
        }
        if (operation.baseRevision == null && existing != null) {
            if (!sameCard(existing, incoming)) saveConflict(operation, "card", existing.syncId, cardJson(existing, vocab), sync)
            return true
        }
        if (existing != null && payload.boolean("deckOnly") == true && "fromListSyncId" in payload) {
            val currentListSyncId = existing.listId?.let { vocab.getListById(it)?.syncId }
            if (existing.listId == incoming.listId || currentListSyncId == payload.string("fromListSyncId")) {
                vocab.updateRaw(existing.copy(
                    listId = incoming.listId,
                    syncRevision = maxOf(existing.syncRevision, incoming.syncRevision),
                ))
            } else {
                saveConflict(operation, "card", existing.syncId, cardJson(existing, vocab), sync)
            }
            return true
        }
        if (existing != null && operation.baseRevision != existing.syncRevision) {
            if (operation.baseRevision != null && hasConcurrentEdit(operation, sync)) {
                saveConflict(operation, "card", existing.syncId, cardJson(existing, vocab), sync)
            } else if (existing.syncRevision < revision) {
                saveConflict(operation, "card", existing.syncId, cardJson(existing, vocab), sync)
            }
            return true
        }
        if (existing == null) vocab.insertRaw(incoming) else vocab.updateRaw(incoming)
        return true
    }

    private suspend fun applyList(operation: SyncOperation, sync: SyncDao): Boolean {
        val vocab = database.vocab()
        val existing = vocab.getListBySyncId(operation.entitySyncId)
        val resolving = operation.operationType.startsWith("resolve_")
        if (operation.operationType == "delete" || operation.operationType == "resolve_delete") {
            if (existing == null) return true
            if (!resolving && existing.syncRevision != operation.baseRevision) {
                saveConflict(operation, "list", existing.syncId, listJson(existing), sync)
            } else vocab.deleteListRaw(existing)
            return true
        }
        val payload = parsePayload(operation.payload)
        val revision = payload.long("revision") ?: return true
        val incoming = VocabList(
            id = existing?.id ?: 0L,
            lang = payload.string("lang") ?: return true,
            name = payload.string("name") ?: return true,
            createdAtMs = payload.long("createdAtMs") ?: 0L,
            syncId = operation.entitySyncId,
            syncRevision = revision,
            parentSyncId = payload.listField("parentSyncId", existing?.parentSyncId),
            datasetLesson = payload.listField("datasetLesson", existing?.datasetLesson),
            datasetPackKey = payload.listField("datasetPackKey", existing?.datasetPackKey),
            archived = payload.boolean("archived") ?: existing?.archived ?: false,
        )
        if (resolving) {
            if (existing == null) vocab.insertListRaw(incoming) else vocab.updateListRaw(incoming)
            return true
        }
        if (existing == null && operation.baseRevision != null && hasConcurrentEdit(operation, sync)) {
            saveConflict(operation, "list", operation.entitySyncId, "", sync)
            return true
        }
        if (operation.deviceId == deviceId && existing != null && existing.syncRevision >= revision) return true
        if (operation.baseRevision == null && existing != null) {
            if (existing.name != incoming.name || existing.parentSyncId != incoming.parentSyncId ||
                existing.datasetLesson != incoming.datasetLesson || existing.datasetPackKey != incoming.datasetPackKey ||
                existing.archived != incoming.archived
            ) saveConflict(operation, "list", existing.syncId, listJson(existing), sync)
            return true
        }
        if (existing != null && operation.baseRevision != existing.syncRevision) {
            if (hasConcurrentEdit(operation, sync) || existing.syncRevision < revision) {
                saveConflict(operation, "list", existing.syncId, listJson(existing), sync)
            }
            return true
        }
        if (existing == null) vocab.insertListRaw(incoming) else vocab.updateListRaw(incoming)
        return true
    }

    private suspend fun applyReview(operation: SyncOperation): Boolean {
        val vocab = database.vocab()
        val existing = vocab.getReviewBySyncId(operation.entitySyncId)
        if (operation.operationType == "delete") {
            if (existing != null) vocab.deleteReviewLogRaw(existing.id)
            val restore = operation.payload?.let(::parsePayload)
            val cardSyncId = restore?.string("syncId")
            val card = cardSyncId?.let { vocab.getBySyncId(it) }
            if (card != null) recomputeSchedule(card, operation)
            return true
        }
        val payload = parsePayload(operation.payload)
        val cardSyncId = payload.string("cardSyncId") ?: return false
        val card = vocab.getBySyncId(cardSyncId) ?: return false
        val review = ReviewLogEntry(
            id = existing?.id ?: 0L,
            entryId = card.id,
            lang = payload.string("lang") ?: card.lang,
            timestampMs = payload.long("timestampMs") ?: 0L,
            knew = payload.boolean("knew") ?: false,
            boxBefore = payload.long("boxBefore")?.toInt() ?: 1,
            boxAfter = payload.long("boxAfter")?.toInt() ?: 1,
            syncId = operation.entitySyncId,
            scheduleSnapshot = payload.string("scheduleSnapshot"),
        )
        if (existing == null) vocab.insertReviewLogRaw(review) else vocab.updateReviewLogRaw(review)
        recomputeSchedule(card, operation)
        return true
    }

    private suspend fun recomputeSchedule(card: VocabEntry, operation: SyncOperation) {
        val vocab = database.vocab()
        val latest = vocab.allReviews().asSequence()
            .filter { it.entryId == card.id && it.scheduleSnapshot != null }
            .maxWithOrNull(compareBy<ReviewLogEntry>({ it.timestampMs }, { it.syncId }))
        val snapshot = latest?.scheduleSnapshot ?: operation.payload?.let(::parsePayload)?.let { fallback ->
            if (fallback.string("syncId") == card.syncId) fallback.rawJson() else null
        } ?: return
        val state = parsePayload(snapshot)
        val updated = card.copy(
            learned = state.boolean("learned") ?: card.learned,
            leitnerBox = state.long("leitnerBox")?.toInt() ?: card.leitnerBox,
            nextReviewAtMs = state.long("nextReviewAtMs") ?: card.nextReviewAtMs,
            lastReviewedAtMs = state.long("lastReviewedAtMs") ?: card.lastReviewedAtMs,
            syncRevision = maxOf(card.syncRevision, state.long("revision") ?: card.syncRevision),
        )
        vocab.updateRaw(updated)
    }

    private suspend fun hasConcurrentEdit(operation: SyncOperation, sync: SyncDao): Boolean {
        val base = operation.baseRevision ?: return false
        return sync.allOperations().any {
            it.entitySyncId == operation.entitySyncId && it.entityType == operation.entityType &&
                it.deviceId == deviceId && it.deviceId != operation.deviceId && it.baseRevision == base &&
                it.operationType != "review_state"
        }
    }

    private suspend fun saveConflict(operation: SyncOperation, entityType: String, syncId: String, localPayload: String, sync: SyncDao) {
        sync.saveConflict(SyncConflict(
            conflictId = "${operation.deviceId}:${operation.operationId}",
            entityType = entityType,
            entitySyncId = syncId,
            localOperationId = database.sync().allOperations().lastOrNull {
                it.entityType == entityType && it.entitySyncId == syncId && it.deviceId == deviceId
            }?.operationId ?: "local-current",
            remoteOperationId = operation.operationId,
            localPayload = localPayload,
            remotePayload = operation.payload.orEmpty(),
            baseRevision = operation.payload?.let(::parsePayload)?.long("revision") ?: operation.baseRevision ?: 0L,
            remoteOperationType = operation.operationType,
        ))
    }

    suspend fun resolveConflict(conflictId: String, choice: ConflictChoice) {
        database.useWriterConnection { connection -> connection.immediateTransaction {
            val sync = database.sync()
            val conflict = sync.getConflict(conflictId) ?: return@immediateTransaction
            val vocab = database.vocab()
            val localPayload = conflict.localPayload.takeIf { it.isNotBlank() }?.let(::parsePayload)
            val remotePayload = conflict.remotePayload.takeIf { it.isNotBlank() }?.let(::parsePayload)
            when (conflict.entityType) {
                "card" -> {
                    val current = vocab.getBySyncId(conflict.entitySyncId)
                    val local = localPayload?.let { cardFromPayload(it, conflict.entitySyncId, current, vocab) }
                    val remote = if (conflict.remoteOperationType.endsWith("delete")) null else
                        remotePayload?.let { cardFromPayload(it, conflict.entitySyncId, current, vocab) }
                    when (choice) {
                        ConflictChoice.KEEP_LOCAL -> vocab.resolveCard(conflict.entitySyncId, local, conflict.baseRevision)
                        ConflictChoice.KEEP_DRIVE -> vocab.resolveCard(conflict.entitySyncId, remote, conflict.baseRevision)
                        ConflictChoice.KEEP_BOTH -> {
                            requireNotNull(local) { "There is no local card version to keep" }
                            requireNotNull(remote) { "There is no Drive card version to keep" }
                            vocab.resolveCard(conflict.entitySyncId, local, conflict.baseRevision)
                            vocab.insert(remote.copy(id = 0L, syncId = newCardSyncId(), syncRevision = 0L, textId = null))
                        }
                    }
                }
                "list" -> {
                    val current = vocab.getListBySyncId(conflict.entitySyncId)
                    val local = localPayload?.let { listFromPayload(it, conflict.entitySyncId, current) }
                    val remote = if (conflict.remoteOperationType.endsWith("delete")) null else
                        remotePayload?.let { listFromPayload(it, conflict.entitySyncId, current) }
                    val chosen = if (choice == ConflictChoice.KEEP_DRIVE) remote else local
                    vocab.resolveList(conflict.entitySyncId, chosen, conflict.baseRevision)
                }
            }
            sync.markConflictResolved(conflictId, Clock.System.now().toEpochMilliseconds())
        } }
    }

    private suspend fun cardFromPayload(payload: JsonObject, syncId: String, current: VocabEntry?, vocab: VocabDao): VocabEntry? {
        val listSyncId = payload.string("listSyncId")
        val list = listSyncId?.let { vocab.getListBySyncId(it) }
        if (listSyncId != null && list == null) return null
        if (current != null && payload.boolean("deckOnly") == true) return current.copy(listId = list?.id)
        return VocabEntry(
            id = current?.id ?: 0L, lang = payload.string("lang") ?: return null, word = payload.string("word") ?: return null,
            sentence = payload.string("sentence").orEmpty(), meaning = payload.string("meaning"),
            dictionaryUrl = payload.string("dictionaryUrl"), meaningLang = payload.string("meaningLang") ?: "fa",
            listId = list?.id, learned = payload.boolean("learned") ?: false,
            createdAtMs = payload.long("createdAtMs") ?: 0L, leitnerBox = payload.long("leitnerBox")?.toInt() ?: 1,
            nextReviewAtMs = payload.long("nextReviewAtMs") ?: 0L, lastReviewedAtMs = payload.long("lastReviewedAtMs"),
            syncId = syncId, syncRevision = payload.long("revision") ?: 0L,
            imageBase64 = payload.cardImage(current?.imageBase64),
        )
    }

    private fun listFromPayload(payload: JsonObject, syncId: String, current: VocabList?): VocabList? {
        val lang = payload.string("lang") ?: return null
        val name = payload.string("name") ?: return null
        return VocabList(
            id = current?.id ?: 0L, lang = lang, name = name, createdAtMs = payload.long("createdAtMs") ?: 0L,
            syncId = syncId, syncRevision = payload.long("revision") ?: 0L,
            parentSyncId = payload.listField("parentSyncId", current?.parentSyncId),
            datasetLesson = payload.listField("datasetLesson", current?.datasetLesson),
            datasetPackKey = payload.listField("datasetPackKey", current?.datasetPackKey),
            archived = payload.boolean("archived") ?: current?.archived ?: false,
        )
    }

    @OptIn(kotlin.uuid.ExperimentalUuidApi::class)
    private fun newCardSyncId(): String = kotlin.uuid.Uuid.random().toString().replace("-", "")

    private suspend fun cardJson(card: VocabEntry, vocab: VocabDao): String {
        val listSyncId = card.listId?.let { vocab.getListById(it)?.syncId }
        return Json.encodeToString(buildJsonObject {
            put("syncId", card.syncId); put("revision", card.syncRevision); put("lang", card.lang)
            put("word", card.word); put("sentence", card.sentence); card.meaning?.let { put("meaning", it) }
            put("imageBase64", card.imageBase64)
            card.dictionaryUrl?.let { put("dictionaryUrl", it) }; put("meaningLang", card.meaningLang)
            put("listSyncId", listSyncId); put("learned", card.learned); put("createdAtMs", card.createdAtMs)
            put("leitnerBox", card.leitnerBox); put("nextReviewAtMs", card.nextReviewAtMs)
            card.lastReviewedAtMs?.let { put("lastReviewedAtMs", it) }
        })
    }

    private fun listJson(list: VocabList): String = Json.encodeToString(buildJsonObject {
        put("syncId", list.syncId); put("revision", list.syncRevision); put("lang", list.lang)
        put("name", list.name); put("createdAtMs", list.createdAtMs)
        put("parentSyncId", list.parentSyncId); put("datasetLesson", list.datasetLesson)
        put("datasetPackKey", list.datasetPackKey)
        put("archived", list.archived)
    })

    private fun sameCard(a: VocabEntry, b: VocabEntry): Boolean = sameCardContent(a, b)

    private fun parsePayload(payload: String?): JsonObject =
        payload?.let { runCatching { json.parseToJsonElement(it).jsonObject }.getOrNull() } ?: JsonObject(emptyMap())

    private fun JsonObject.listField(key: String, previous: String?): String? =
        if (key in this) string(key) else previous

    private fun JsonObject.cardImage(previous: String?): String? =
        if ("imageBase64" in this) string("imageBase64") else previous

    private fun JsonObject.string(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull
    private fun JsonObject.long(key: String): Long? = this[key]?.jsonPrimitive?.longOrNull
    private fun JsonObject.boolean(key: String): Boolean? = this[key]?.jsonPrimitive?.booleanOrNull
    private fun JsonObject.rawJson(): String = Json.encodeToString(this)
}

internal fun sameCardContent(a: VocabEntry, b: VocabEntry): Boolean =
    a.lang == b.lang && a.word == b.word && a.sentence == b.sentence && a.meaning == b.meaning &&
        a.dictionaryUrl == b.dictionaryUrl && a.meaningLang == b.meaningLang &&
        a.imageBase64 == b.imageBase64 && a.syncRevision == b.syncRevision

/** Deletions that stand: the deleting device did not add the entity back, and nobody still chooses to keep it. */
internal fun settledDeletes(remote: List<SyncOperation>): Set<Pair<String, String>> {
    val deletes = setOf("delete", "resolve_delete")
    return remote.filter { (it.entityType == "card" || it.entityType == "list") && it.operationType != "review_state" }
        .groupBy { it.entityType to it.entitySyncId }
        .filterValues { operations ->
            val (deleters, others) = operations.groupBy { it.deviceId }.values
                .partition { own -> own.maxBy { it.sequence }.operationType in deletes }
            deleters.isNotEmpty() && others.none { own -> own.any { it.operationType == "resolve_upsert" } }
        }.keys
}

internal fun opsToSkipAfterRestore(
    remote: List<SyncOperation>,
    localOperationIds: Set<String>,
    deviceId: String,
): Set<String> = remote.asSequence()
    .filter { it.deviceId == deviceId && it.operationId !in localOperationIds }
    .filter { it.entityType in setOf("card", "list", "review") && it.operationType in setOf("delete", "resolve_delete") }
    .map { it.operationId }
    .toSet()
