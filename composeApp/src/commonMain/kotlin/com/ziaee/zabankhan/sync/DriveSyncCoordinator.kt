package com.ziaee.zabankhan.sync

import com.ziaee.zabankhan.app.AppContainer
import com.ziaee.zabankhan.backup.AutoBackup
import com.ziaee.zabankhan.backup.backgroundDriveAccessToken
import com.ziaee.zabankhan.sync.library.errorMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val WINDOW_SYNC_GAP_MS = 60_000L

data class DriveSyncUiState(
    val syncing: Boolean = false,
    val lastSuccessfulSyncMs: Long? = null,
    val conflicts: List<com.ziaee.zabankhan.data.SyncConflict> = emptyList(),
    val error: String? = null,
    val lastResult: SyncResult? = null,
)

class DriveSyncCoordinator(private val container: AppContainer) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val engine = DriveSyncEngine(container.database, container.http, container.syncDeviceId)
    private val libraryEngine = com.ziaee.zabankhan.sync.library.LibrarySyncEngine(container.database, container.http, container.syncDeviceId)
    private val progressEngine = com.ziaee.zabankhan.sync.progress.ProgressSyncEngine(
        container.database, container.settings.syncedStore, container.http, container.syncDeviceId,
    ) { language, change -> container.grammarPreferences(language).update(change) }
    private val libraryClient = com.ziaee.zabankhan.backup.DriveBackupClient(container.http)
    private var libraryChangeJob: kotlinx.coroutines.Job? = null
    private val mutableState = MutableStateFlow(DriveSyncUiState())
    val state: StateFlow<DriveSyncUiState> = mutableState.asStateFlow()
    private var lastSyncEndedAtMs = 0L
    private fun now() = kotlin.time.Clock.System.now().toEpochMilliseconds()
    private var localChangeJob: kotlinx.coroutines.Job? = null
    private val syncMutex = Mutex()
    private val windowSync = SpacedSync(scope, WINDOW_SYNC_GAP_MS, ::now, { lastSyncEndedAtMs }, ::syncSilently)

    init {
        scope.launch {
            combine(
                container.database.sync().observeMetadata("last_successful_sync_ms"),
                container.database.sync().observeUnresolvedConflicts(),
            ) { timestamp, conflicts ->
                mutableState.value.copy(lastSuccessfulSyncMs = timestamp?.toLongOrNull(), conflicts = conflicts)
            }.collect { mutableState.value = it }
        }
    }

    fun onLocalChange() {
        localChangeJob?.cancel()
        localChangeJob = scope.launch {
            delay(1_200)
            syncSilently()
        }
    }

    fun onLibraryChange() {
        // Ignore our own applied changes: while syncing and briefly after. Real edits are picked up on background/foreground.
        if (mutableState.value.syncing || now() - lastSyncEndedAtMs < 3_000) return
        libraryChangeJob?.cancel()
        libraryChangeJob = scope.launch {
            delay(5_000)
            syncSilently()
        }
    }

    /** Desktop: every switch between windows changes the focus, and one sync can take half a minute. */
    fun onWindowFocusChange() = windowSync.request()

    suspend fun syncSilently() {
        val token = try { backgroundDriveAccessToken() } catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) { mutableState.value = mutableState.value.copy(error = error.message); return }
        if (!token.isNullOrBlank()) {
            try { syncNow(token) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { /* State already contains an actionable error. */ }
        }
    }

    suspend fun syncNow(token: String): SyncResult = syncMutex.withLock {
        mutableState.value = mutableState.value.copy(syncing = true, error = null)
        try {
            val result = engine.syncOnce(token) { initial ->
                if (initial) AutoBackup.protectBeforeSync(container)
            }
            val libraryError = try {
                val accountId = libraryClient.accountId(token)
                libraryEngine.syncOnce(token, accountId) { AutoBackup.protectBeforeSync(container) }.errorMessage()
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { "Library sync: ${error.message ?: "failed"}".also { println("ZabanSync: $it ${error.stackTraceToString().take(1500)}") } }
            val progressError = try {
                progressEngine.syncOnce(token) { AutoBackup.protectBeforeSync(container) }
                null
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { "Progress sync: ${error.message ?: "failed"}".also { println("ZabanSync: $it ${error.stackTraceToString().take(1500)}") } }
            println("ZabanSync: done libraryError=$libraryError progressError=$progressError")
            lastSyncEndedAtMs = now()
            mutableState.value = mutableState.value.copy(syncing = false, error = listOfNotNull(libraryError, progressError).joinToString("\n").ifEmpty { null }, lastResult = result)
            result
        } catch (cancelled: CancellationException) {
            lastSyncEndedAtMs = now()
            mutableState.value = mutableState.value.copy(syncing = false)
            throw cancelled
        } catch (error: Exception) {
            lastSyncEndedAtMs = now()
            mutableState.value = mutableState.value.copy(syncing = false, error = error.message ?: "Sync failed")
            throw error
        }
    }

    suspend fun protectBeforeConflictResolution() = AutoBackup.protectBeforeSync(container)

    // One backup + one sync for the whole selection instead of one round trip per conflict.
    suspend fun resolveConflicts(conflictIds: List<String>, choice: ConflictChoice, token: String): SyncResult {
        AutoBackup.protectBeforeSync(container)
        engine.resolveConflicts(conflictIds, choice)
        return syncNow(token)
    }

    fun close() { scope.cancel() }
}
