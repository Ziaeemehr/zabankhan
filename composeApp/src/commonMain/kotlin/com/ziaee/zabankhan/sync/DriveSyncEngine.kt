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
        val needsBackup = restorePending || initial || remotelyDeletedEntities(remoteOperations, initial).let { (cards, lists) -> cards.isNotEmpty() || lists.isNotEmpty() }
        if (needsBackup || remoteOperations.isNotEmpty()) beforeApply(needsBackup)

        var appliedCount = 0
        val skippedDeletes = mutableSetOf<Pair<String, String>>()
        val localOperationIds = syncDao.allOperations().mapTo(mutableSetOf()) { it.operationId }
        // Restoring is a decision to keep what the backup holds, whichever device deleted it since.
        val restored = if (restorePending) {
            val present = database.vocab().cardSyncIds().map { "card" to it } + database.vocab().allLists().map { "list" to it.syncId }
            deletedEntities(remoteOperations) intersect present.toSet()
        } else emptySet()
        val skippedOperationIds = overruledOperations(remoteOperations) + if (restorePending) {
            opsToSkipAfterRestore(remoteOperations, localOperationIds, deviceId) + remoteOperations.filter {
                (it.entityType to it.entitySyncId) in restored && (it.operationType == "delete" || it.operationType.startsWith("resolve_"))
            }.map { it.operationId }
        } else emptySet()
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
                        if (operation.entityType == "list" || operation.entityType == "card") skippedDeletes += operation.entityType to operation.entitySyncId
                        appliedCount++
                        progress = true
                        continue
                    }
                    // Replaying what this device already did could only undo its later changes.
                    val applied = operation.operationId in localOperationIds || applyOperation(operation, sync, initial)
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
            adoptOwnOperations(remoteOperations.filter { it.deviceId == deviceId && it.operationId !in localOperationIds }, sync)
            if (restorePending) {
                keepRestored(restored + skippedDeletes, remoteOperations)
                sync.clearMetadata("restore_pending")
            }
            deletedParents += settleRemoteDeletes(remoteOperations, sync, initial)
            for (parent in deletedParents) database.vocab().removeEmptyOrphanedDatasetLessons(parent)
            database.vocab().unfileCardsOfMissingLists()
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

    /**
     * A restored journal lacks what this device uploaded after the backup, and numbers new operations from there again.
     * Take the missing ones back, or the next upload would erase them, and move the new ones behind them.
     */
    private suspend fun adoptOwnOperations(missing: List<SyncOperation>, sync: SyncDao) {
        if (missing.isEmpty()) return
        val known = sync.operationsForDevice(deviceId)
        val taken = missing.mapTo(mutableSetOf()) { it.sequence }
        val firstClash = known.firstOrNull { it.sequence in taken }?.sequence
        var last = maxOf(taken.max(), known.lastOrNull()?.sequence ?: 0L, sync.getMetadata("journal_sequence")?.toLongOrNull() ?: 0L)
        if (firstClash != null) known.filter { it.sequence >= firstClash }.forEach { sync.setSequence(it.operationId, ++last) }
        missing.forEach { sync.append(SyncJournalEntry(it.operationId, it.deviceId, it.sequence, it.entityType, it.entitySyncId,
            it.baseRevision, it.operationType, it.payload)) }
        sync.setMetadata(SyncMetadataEntry("journal_sequence", last.toString()))
    }

    /** Publishes restored entities again, with a revision above every earlier decision, so that they win on all devices. */
    private suspend fun keepRestored(entities: Set<Pair<String, String>>, remote: List<SyncOperation>) {
        val vocab = database.vocab()
        val decided = remote.filter { it.operationType in deleteTypes || it.operationType == "resolve_upsert" }
            .groupBy({ it.entityType to it.entitySyncId }) { (it.baseRevision ?: 0L) + if (it.operationType == "resolve_upsert") 1L else 0L }
        fun base(key: Pair<String, String>, revision: Long) = maxOf(revision, decided[key]?.max() ?: 0L)
        val cards = entities.filter { it.first == "card" }.mapNotNull { vocab.getBySyncId(it.second) }
        val lists = vocab.allLists()
        val keptLists = lists.filterTo(mutableSetOf()) { ("list" to it.syncId) in entities }
        // Decks of these cards may be gone elsewhere without an operation of their own.
        cards.mapNotNullTo(mutableSetOf()) { it.listId }.forEach { id ->
            var list = lists.find { it.id == id }
            val visited = mutableSetOf<VocabList>()
            while (list != null && visited.add(list)) { val parent = list.parentSyncId; list = lists.find { it.syncId == parent } }
            keptLists += visited
        }
        keptLists.forEach { vocab.resolveList(it.syncId, it, base("list" to it.syncId, it.syncRevision)) }
        val reviews = vocab.allReviews().groupBy { it.entryId }
        cards.forEach { card ->
            vocab.resolveCard(card.syncId, card, base("card" to card.syncId, card.syncRevision))
            reviews[card.id]?.forEach { vocab.reemitReview(it, card) }
        }
    }

    /**
     * Cards and lists still present here that another device deleted and this device never edited.
     * A card with learning progress only counts on a first sync, and only if the deleting device knew that progress.
     */
    private suspend fun remotelyDeletedEntities(remote: List<SyncOperation>, initial: Boolean): Pair<Set<String>, List<VocabList>> {
        val vocab = database.vocab()
        val edited = database.sync().locallyEditedEntities().toSet()
        val deleted = settledDeletes(remote).filterNot { it.second in edited }
        val unstudied = vocab.unstudiedCardSyncIds().toSet()
        val cards = deleted.filter { it.first == "card" && it.second in unstudied }.mapTo(mutableSetOf()) { it.second }
        if (initial) informedDeletes(deleted, remote).mapTo(cards) { it.entitySyncId }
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
     * Cards with learning progress stay, see remotelyDeletedEntities.
     */
    private suspend fun settleRemoteDeletes(remote: List<SyncOperation>, sync: SyncDao, initial: Boolean): Set<String> {
        val vocab = database.vocab()
        val (cards, lists) = remotelyDeletedEntities(remote, initial)
        // The deletion was replayed before the card existed here: ask now, once.
        if (!initial) informedDeletes(settledDeletes(remote), remote).forEach { operation ->
            val card = vocab.getBySyncId(operation.entitySyncId) ?: return@forEach
            if (card.hasProgress && operation.deviceId != deviceId && sync.getConflict(conflictId(operation)) == null) {
                saveConflict(operation, "card", card.syncId, cardJson(card, vocab), sync)
            }
        }
        cards.forEach { id -> vocab.getBySyncId(id)?.let { vocab.deleteRaw(it) } }
        lists.forEach { vocab.deleteListRaw(it) }
        val removedLists = lists.mapTo(mutableSetOf()) { it.syncId }
        val settled = cards + removedLists
        val now = Clock.System.now().toEpochMilliseconds()
        if (settled.isNotEmpty()) sync.unresolvedConflicts().filter { it.entitySyncId in settled }
            .forEach { sync.markConflictResolved(it.conflictId, now) }
        return removedLists
    }

    /** Of the [deleted] cards, the deletions made at or after the revision this device holds. */
    private suspend fun informedDeletes(deleted: Collection<Pair<String, String>>, remote: List<SyncOperation>): List<SyncOperation> {
        val keys = deleted.filterTo(mutableSetOf()) { it.first == "card" }
        return remote.filter { it.operationType in deleteTypes && (it.entityType to it.entitySyncId) in keys }
            .groupBy { it.entitySyncId }.values.map { own -> own.maxBy { it.baseRevision ?: 0L } }
            .filter { operation -> database.vocab().getBySyncId(operation.entitySyncId)?.let { it.syncRevision <= (operation.baseRevision ?: 0L) } == true }
    }

    private suspend fun applyOperation(operation: SyncOperation, sync: SyncDao, initial: Boolean): Boolean = when (operation.entityType) {
        "card" -> applyCard(operation, sync, initial)
        "list" -> applyList(operation, sync, initial)
        "review" -> applyReview(operation)
        else -> error("Drive data contains an unsupported entity type")
    }

    private suspend fun applyCard(operation: SyncOperation, sync: SyncDao, initial: Boolean): Boolean {
        if (operation.operationType == "review_state") return true // The associated review event carries a replayable schedule snapshot.
        val vocab = database.vocab()
        val existing = vocab.getBySyncId(operation.entitySyncId)
        val resolving = operation.operationType.startsWith("resolve_")
        if (operation.operationType == "delete" || operation.operationType == "resolve_delete") {
            if (existing == null) return true
            // Learning progress is only given up by the user on this device; a first sync has none of its own to lose.
            val losesProgress = !initial && operation.deviceId != deviceId && existing.hasProgress
            if (losesProgress || (!resolving && existing.syncRevision != operation.baseRevision)) {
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

    private suspend fun applyList(operation: SyncOperation, sync: SyncDao, initial: Boolean): Boolean {
        val vocab = database.vocab()
        val existing = vocab.getListBySyncId(operation.entitySyncId)
        val resolving = operation.operationType.startsWith("resolve_")
        if (operation.operationType == "delete" || operation.operationType == "resolve_delete") {
            if (existing == null) return true
            val holdsCards = !initial && operation.deviceId != deviceId && vocab.getByListId(existing.id).isNotEmpty()
            if (holdsCards || (!resolving && existing.syncRevision != operation.baseRevision)) {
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
        val reviews = vocab.reviewsForCard(card.id).filter { it.scheduleSnapshot != null }
        val latest = reviews
            .maxWithOrNull(compareBy<ReviewLogEntry>({ it.timestampMs }, { it.syncId }))
        // An undo carries the state before the undone review, unless a newer review exists.
        val undone = operation.takeIf { it.operationType == "delete" }?.payload?.let(::parsePayload)
            ?.takeIf { it.string("syncId") == card.syncId && (latest == null || (it.long("lastReviewedAtMs") ?: 0L) >= latest.timestampMs) }
        val state = undone ?: parsePayload(latest?.scheduleSnapshot ?: return)
        // The card has now seen all of these reviews, not only the latest one.
        val known = maxOf(card.syncRevision, state.long("revision") ?: 0L,
            reviews.maxOfOrNull { parsePayload(it.scheduleSnapshot).long("revision") ?: 0L } ?: 0L)
        // The card already includes this review and was changed again since, for example marked as learned by hand.
        if (operation.operationType != "delete" && latest != null && (card.lastReviewedAtMs ?: 0L) >= latest.timestampMs &&
            card.syncRevision > (state.long("revision") ?: 0L)) {
            if (known > card.syncRevision) vocab.updateRaw(card.copy(syncRevision = known))
            return
        }
        val updated = card.copy(
            learned = state.boolean("learned") ?: card.learned,
            leitnerBox = state.long("leitnerBox")?.toInt() ?: card.leitnerBox,
            nextReviewAtMs = state.long("nextReviewAtMs") ?: card.nextReviewAtMs,
            lastReviewedAtMs = if (undone != null) state.long("lastReviewedAtMs") else state.long("lastReviewedAtMs") ?: card.lastReviewedAtMs,
            syncRevision = known,
        )
        vocab.updateRaw(updated)
    }

    private suspend fun hasConcurrentEdit(operation: SyncOperation, sync: SyncDao): Boolean {
        val base = operation.baseRevision ?: return false
        return sync.operationsForEntity(operation.entityType, operation.entitySyncId).any {
            it.deviceId == deviceId && it.deviceId != operation.deviceId && it.baseRevision == base &&
                it.operationType != "review_state"
        }
    }

    private fun conflictId(operation: SyncOperation) = "${operation.deviceId}:${operation.operationId}"

    private suspend fun saveConflict(operation: SyncOperation, entityType: String, syncId: String, localPayload: String, sync: SyncDao) {
        sync.saveConflict(SyncConflict(
            conflictId = conflictId(operation),
            entityType = entityType,
            entitySyncId = syncId,
            localOperationId = sync.operationsForEntity(entityType, syncId).lastOrNull { it.deviceId == deviceId }?.operationId ?: "local-current",
            remoteOperationId = operation.operationId,
            localPayload = localPayload,
            remotePayload = operation.payload.orEmpty(),
            baseRevision = operation.payload?.let(::parsePayload)?.long("revision") ?: operation.baseRevision ?: 0L,
            remoteOperationType = operation.operationType,
        ))
    }

    /** One transaction for all: observers of the conflict list then reload it once, not once per conflict. */
    suspend fun resolveConflicts(conflictIds: List<String>, choice: ConflictChoice) {
        database.useWriterConnection { connection -> connection.immediateTransaction {
            conflictIds.forEach { resolveConflict(it, choice) }
        } }
    }

    private suspend fun resolveConflict(conflictId: String, choice: ConflictChoice) {
        val sync = database.sync()
        val conflict = sync.getConflict(conflictId)?.takeIf { it.resolvedAtMs == null } ?: return
        val vocab = database.vocab()
        val localPayload = conflict.localPayload.takeIf { it.isNotBlank() }?.let(::parsePayload)
        val remotePayload = conflict.remotePayload.takeIf { it.isNotBlank() }?.let(::parsePayload)
        when (conflict.entityType) {
            "card" -> {
                val current = vocab.getBySyncId(conflict.entitySyncId)
                // The card may have been reviewed or edited since the conflict was saved: "local" is what is here now.
                val local = localPayload?.let { current ?: cardFromPayload(it, conflict.entitySyncId, current, vocab) }
                val base = maxOf(conflict.baseRevision, current?.syncRevision ?: 0L)
                val remote = if (conflict.remoteOperationType.endsWith("delete")) null else
                    remotePayload?.let { cardFromPayload(it, conflict.entitySyncId, current, vocab) }
                when (choice) {
                    ConflictChoice.KEEP_LOCAL -> vocab.resolveCard(conflict.entitySyncId, local, base)
                    ConflictChoice.KEEP_DRIVE -> vocab.resolveCard(conflict.entitySyncId, remote, base)
                    ConflictChoice.KEEP_BOTH -> {
                        requireNotNull(local) { "There is no local card version to keep" }
                        requireNotNull(remote) { "There is no Drive card version to keep" }
                        vocab.resolveCard(conflict.entitySyncId, local, base)
                        vocab.insert(remote.copy(id = 0L, syncId = newCardSyncId(), syncRevision = 0L, textId = null))
                    }
                }
            }
            "list" -> {
                val current = vocab.getListBySyncId(conflict.entitySyncId)
                val local = localPayload?.let { current ?: listFromPayload(it, conflict.entitySyncId, current) }
                val base = maxOf(conflict.baseRevision, current?.syncRevision ?: 0L)
                val remote = if (conflict.remoteOperationType.endsWith("delete")) null else
                    remotePayload?.let { listFromPayload(it, conflict.entitySyncId, current) }
                val chosen = if (choice == ConflictChoice.KEEP_DRIVE) remote else local
                vocab.resolveList(conflict.entitySyncId, chosen, base)
            }
        }
        sync.markConflictResolved(conflictId, Clock.System.now().toEpochMilliseconds())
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
}

internal fun sameCardContent(a: VocabEntry, b: VocabEntry): Boolean =
    a.lang == b.lang && a.word == b.word && a.sentence == b.sentence && a.meaning == b.meaning &&
        a.dictionaryUrl == b.dictionaryUrl && a.meaningLang == b.meaningLang &&
        a.imageBase64 == b.imageBase64 && a.syncRevision == b.syncRevision

/** Same rule as VocabDao.unstudiedCardSyncIds. */
private val VocabEntry.hasProgress get() = learned || leitnerBox > 1 || lastReviewedAtMs != null

private val deleteTypes = setOf("delete", "resolve_delete")

/** Cards and lists that some device deleted and did not add back. */
internal fun deletedEntities(remote: List<SyncOperation>): Set<Pair<String, String>> =
    remote.filter { (it.entityType == "card" || it.entityType == "list") && it.operationType != "review_state" }
        .groupBy { it.entityType to it.entitySyncId }
        .filterValues { operations ->
            operations.groupBy { it.deviceId }.values.any { own -> own.maxBy { it.sequence }.operationType in deleteTypes }
        }.keys

/**
 * Operations that must not be replayed, because devices replay in device order and not in time order:
 * deletions made without seeing another device's review or its decision to keep the entity, and
 * first versions and decisions that are older than the latest decision to keep it.
 */
internal fun overruledOperations(remote: List<SyncOperation>): Set<String> {
    val keeps = remote.filter { it.operationType == "resolve_upsert" || it.operationType == "review_state" }
        .groupBy { it.entityType to it.entitySyncId }
    return remote.filter { operation ->
        val base = operation.baseRevision ?: -1L
        val others = keeps[operation.entityType to operation.entitySyncId].orEmpty().filter { it.deviceId != operation.deviceId }
        fun decidedLater() = others.any { it.operationType == "resolve_upsert" && (it.baseRevision ?: -1L) > base }
        when (operation.operationType) {
            in deleteTypes -> others.any { (it.baseRevision ?: -1L) >= base }
            "resolve_upsert" -> decidedLater()
            "upsert" -> operation.baseRevision == null && decidedLater()
            else -> false
        }
    }.mapTo(mutableSetOf()) { it.operationId }
}

/** Deletions that stand: the deleting device did not add the entity back, and nobody still chooses to keep it. */
internal fun settledDeletes(remote: List<SyncOperation>): Set<Pair<String, String>> {
    val overruled = overruledOperations(remote)
    return deletedEntities(remote.filter { it.operationId !in overruled })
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
