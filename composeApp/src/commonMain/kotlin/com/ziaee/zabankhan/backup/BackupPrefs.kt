package com.ziaee.zabankhan.backup

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Automatic backup runs when the database changed since this stamp. What is kept in preferences removes it to be backed up too. */
internal val databaseStampKey = stringPreferencesKey("backup:database_stamp")
internal val signInDismissalsKey = intPreferencesKey("backup:signin_dismissals")
internal val signInDismissedAtMsKey = longPreferencesKey("backup:signin_dismissed_at_ms")

/** French Reader BackupPrefs, persisted with the app's DataStore. */
class BackupPrefs(private val store: DataStore<Preferences>) {
    val signInPrompt: Flow<Pair<Int, Long>> = store.data.map {
        (it[signInDismissalsKey] ?: 0) to (it[signInDismissedAtMsKey] ?: 0L)
    }

    suspend fun recordSignInDismissal(nowMs: Long) {
        store.edit {
            it[signInDismissalsKey] = (it[signInDismissalsKey] ?: 0) + 1
            it[signInDismissedAtMsKey] = nowMs
        }
    }

    suspend fun finishSignInPrompt() {
        store.edit { it[signInDismissalsKey] = 3 }
    }

    internal suspend fun signInPromptSnapshot(): Pair<Int?, Long?> {
        val prefs = store.data.first()
        return prefs[signInDismissalsKey] to prefs[signInDismissedAtMsKey]
    }

    private suspend fun value(key: String): String? = store.data.first()[stringPreferencesKey("backup:$key")]
    private suspend fun put(key: String, value: String?) { store.edit { p ->
        val k = stringPreferencesKey("backup:$key")
        if (value == null) p.remove(k) else p[k] = value
    } }
    suspend fun isAutoBackupEnabled() = value("auto_backup_enabled") != "false"
    suspend fun setAutoBackupEnabled(enabled: Boolean) = put("auto_backup_enabled", enabled.toString())
    suspend fun getLastBackupAtMs() = value("last_backup_at_ms")?.toLongOrNull()
    suspend fun setLastBackupAtMs(atMs: Long) = put("last_backup_at_ms", atMs.toString())
    internal suspend fun getLastDriveUploadAtMs() = value("last_drive_upload_at_ms")?.toLongOrNull()
    internal suspend fun setLastDriveUploadAtMs(atMs: Long) = put("last_drive_upload_at_ms", atMs.toString())
    internal suspend fun getLastAutoBackupAtMs() = value("last_auto_backup_at_ms")?.toLongOrNull()
    internal suspend fun getLastDatabaseStamp() = value("database_stamp")?.toLongOrNull()
    internal suspend fun setLastDatabaseStamp(stamp: Long) = put("database_stamp", stamp.toString())
    internal suspend fun getLastAutoBackupCounts(): BackupCounts? = value("auto_counts")?.let { kotlinx.serialization.json.Json.decodeFromString<BackupCounts>(it) }
    internal suspend fun recordAutomatic(counts: BackupCounts, atMs: Long) { store.edit {
        it[stringPreferencesKey("backup:auto_counts")] = kotlinx.serialization.json.Json.encodeToString(counts)
        it[stringPreferencesKey("backup:last_auto_backup_at_ms")] = atMs.toString()
        it[stringPreferencesKey("backup:last_backup_at_ms")] = atMs.toString()
    } }
    internal suspend fun clearLastAutoBackupCounts() { put("auto_counts", null); put("database_stamp", null) }
}
