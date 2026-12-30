package com.ziaee.zabankhan.sync.progress

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.room.immediateTransaction
import androidx.room.useWriterConnection
import com.ziaee.zabankhan.backup.DriveBackupClient
import com.ziaee.zabankhan.backup.databaseStampKey
import com.ziaee.zabankhan.data.AppDatabase
import com.ziaee.zabankhan.data.CacheEntry
import com.ziaee.zabankhan.grammar.GrammarPrefsState
import com.ziaee.zabankhan.plan.DailyPlanPrefs
import com.ziaee.zabankhan.plan.completedPlanKeys
import com.ziaee.zabankhan.plan.planFacts
import io.ktor.client.HttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlin.time.Clock

private const val SHADOW_KEY = "progress_sync:shadow"
/** Lives beside the preferences: without it they are new or lost, and what is missing from them was not deleted by the learner. */
private val markerKey = stringPreferencesKey("progress_sync:known")
/** Added to the time of a completed day, so that the plan another device made for it later cannot undo it. */
private const val COMPLETE_DAY = 1L shl 50
private val preferenceKinds = setOf(ProgressKinds.PREF, ProgressKinds.BEST, ProgressKinds.ENTRY, ProgressKinds.SET, ProgressKinds.MISTAKE, ProgressKinds.TOPIC, ProgressKinds.FOLDER)
private val tableKinds = setOf(ProgressKinds.ACTIVITY, ProgressKinds.SHADOW, ProgressKinds.EXAM, ProgressKinds.SOURCE, ProgressKinds.SESSION)

/**
 * Syncs results, writing, the daily plan and study time. They have a Drive file of their own, because earlier app
 * versions refuse a library file with kinds that they do not know.
 */
internal class ProgressSyncEngine(
    private val database: AppDatabase,
    private val store: DataStore<Preferences>,
    http: HttpClient,
    private val deviceId: String,
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    private val updateGrammar: suspend (String, (GrammarPrefsState) -> GrammarPrefsState) -> Unit,
) {
    private val drive = DriveBackupClient(http)

    /** [protect] makes a backup; it runs before data of a first sync or a restore is changed. */
    suspend fun syncOnce(token: String, protect: suspend () -> Unit): Unit = withContext(Dispatchers.Default) {
        val accountId = drive.accountId(token)
        val listed = drive.listProgressFiles(token)
        require(listed.map { it.name }.distinct().size == listed.size) { "Duplicate Drive progress file names; no progress was changed" }
        val files = listed.associate { file ->
            val device = file.name.removePrefix(PROGRESS_FILE_PREFIX).removeSuffix(".json")
            device to decodeProgressFile(drive.downloadLibraryFile(token, file.id).decodeToString(), accountId, device).items
        }
        val remote = mergeProgress(files.values.toList())

        val dao = database.progressSync()
        val shadow = database.cache().get(SHADOW_KEY)?.let { progressJson.decodeFromString<Map<String, ProgressShadow>>(it) }
        val prefs = store.data.first()
        val restored = database.sync().getMetadata("progress_restore_pending") == "1" || (shadow != null && prefs[markerKey] == null)
        val known = shadow?.mapNotNull { (key, old) -> old.item.value?.let { key to it } }?.toMap() ?: sameActivity(remote)
        val beforeTables = tableProgress(dao, known, deviceId)
        val before = preferenceProgress(prefs) + beforeTables

        val plan = DailyPlanPrefs(store).state.first()
        val completeDays = completedPlanKeys(plan.days, planFacts(dao.activity(), plan.lessons)).mapTo(mutableSetOf()) { progressKey(ProgressKinds.ENTRY, "daily_plan_days", it) }
        val local = localProgress(before, shadow, remote, now(), restored).mapValues { (key, item) ->
            if (key in completeDays && item.at < COMPLETE_DAY) item.copy(at = item.at + COMPLETE_DAY) else item
        }
        val merged = mergeProgress(listOf(local, remote))
        val changes: Map<String, JsonElement?> = merged.filter { (key, item) ->
            // What could not be stored as it is last time will not be now.
            before[key] != item.value && shadow?.get(key).let { it == null || it.item != item || it.seen != progressHash(before[key]) }
        }.mapValues { it.value.value }

        if (changes.isNotEmpty() && (shadow == null || restored)) protect()
        val after = mutableMapOf<String, JsonElement>()
        val busy = mutableSetOf<String>()
        fun split(kinds: Set<String>, current: Map<String, JsonElement>): Map<String, JsonElement?> {
            val (free, edited) = changes.entries.filter { it.key.substringBefore('\t') in kinds }.partition { current[it.key] == before[it.key] }
            // Changed by the learner since the sync began: that edit goes first, next time.
            edited.mapTo(busy) { it.key }
            return free.associate { it.key to it.value }
        }
        if (changes.keys.any { it.substringBefore('\t') in preferenceKinds } || prefs[markerKey] == null) store.edit { current ->
            applyPreferenceProgress(current, split(preferenceKinds, preferenceProgress(current)))
            current[markerKey] = "1"
            current.remove(databaseStampKey)
            after += preferenceProgress(current)
        }
        val mergedValues = merged.mapNotNull { (key, item) -> item.value?.let { key to it } }.toMap()
        if (changes.keys.any { it.substringBefore('\t') in tableKinds }) after += database.useWriterConnection<Map<String, JsonElement>> { connection -> connection.immediateTransaction {
            val current = tableProgress(dao, known, deviceId)
            // Study time runs on during a sync; only the difference is added to it.
            applyTableProgress(dao, before, changes.filterKeys { it.startsWith(ProgressKinds.ACTIVITY + "\t") } + split(tableKinds - ProgressKinds.ACTIVITY, current)) {
                database.studyLog().deleteSourceIfUnused(it)
            }
            // Read before anyone can edit again: an edit that is taken for the synced value would never be sent.
            tableProgress(dao, mergedValues, deviceId)
        } }
        grammarChanges(changes).takeIf { it.isNotEmpty() }?.let { byLanguage ->
            byLanguage.forEach { (language, change) -> updateGrammar(language, change) }
            after += grammarProgress(dao)
        }

        val newShadow = merged.mapValues { (key, item) ->
            ProgressShadow(item, when (key) {
                in busy -> shadow?.get(key)?.seen
                in changes -> progressHash(after[key])
                else -> progressHash(before[key])
            })
        }
        if (newShadow != shadow) database.cache().put(CacheEntry(SHADOW_KEY, progressJson.encodeToString(newShadow)))
        database.sync().clearMetadata("progress_restore_pending")
        if (files[deviceId] != merged) drive.uploadProgressFile(
            token, deviceId, progressJson.encodeToString(ProgressFile(PROGRESS_SCHEMA_VERSION, accountId, deviceId, merged)).encodeToByteArray(),
        )
    }

    /** Before the first sync, a day with exactly the times of another device came from its backup and is not counted twice. */
    private suspend fun sameActivity(remote: Map<String, ProgressItem>): Map<String, JsonElement> {
        val rows = database.progressSync().activity().associateBy { it.date to it.lang }
        return remote.mapNotNull { (key, item) ->
            val parts = key.keyParts()
            val value = item.value ?: return@mapNotNull null
            if (parts[0] != ProgressKinds.ACTIVITY) return@mapNotNull null
            val row = rows[parts[1] to parts[2]] ?: return@mapNotNull null
            if (activityValue(row) == value) key to value else null
        }.distinctBy { (key, _) -> key.keyParts().let { it[1] to it[2] } }.toMap()
    }
}
