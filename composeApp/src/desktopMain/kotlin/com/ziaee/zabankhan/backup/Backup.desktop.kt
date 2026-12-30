package com.ziaee.zabankhan.backup

import com.ziaee.zabankhan.app.AppContainer
import com.ziaee.zabankhan.data.DB_NAME
import com.ziaee.zabankhan.data.DesktopDirs
import com.ziaee.zabankhan.data.desktopDatabase
import com.ziaee.zabankhan.files.saveDesktopFile
import java.io.File
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

actual fun backupPaths(): BackupPaths = DesktopDirs.data.let {
    BackupPaths(it.resolve(DB_NAME).absolutePath, it.absolutePath,
        it.resolve("Backups").absolutePath, it.resolve("BackupExports").absolutePath)
}
actual fun appVersion(): String = requireNotNull(DesktopDirs::class.java.getResourceAsStream("/desktop-version.txt"))
    .bufferedReader().use { it.readText().trim() }

actual fun shareBackup(path: String) = File(path).let { source ->
    saveDesktopFile(source.name) { source.copyTo(it, overwrite = true) }
}
internal actual fun openBackupDatabase(path: String) = desktopDatabase(path)

internal object DesktopBackupLifecycle {
    var container: (() -> AppContainer)? = null
    private val uploadMutex = Mutex()

    suspend fun upload(path: String? = null): Unit = uploadMutex.withLock<Unit> {
        val current = container?.invoke() ?: return@withLock
        val latest = path ?: AutoBackup.latest()?.takeIf {
            (backupEpoch(it.name) ?: 0L) > (current.settings.backupPrefs.getLastDriveUploadAtMs() ?: 0L)
        }?.toString() ?: return@withLock
        try { uploadAutomaticBackup(latest, current) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { BackupRuntime.lastFailure = e.message }
    }

    suspend fun backUp(current: AppContainer) {
        try { automaticBackupIfDue(current) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { BackupRuntime.lastFailure = e.message }
    }

    suspend fun backUpAndSync(current: AppContainer) {
        backUp(current)
        current.driveSync?.syncSilently()
    }
}

internal actual suspend fun scheduleDriveUpload(path: String) = DesktopBackupLifecycle.upload(path)
internal actual fun formatBackupTimestamp(atMs: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(atMs))
internal actual fun formatFileSize(bytes: Long): String {
    val unit = when {
        bytes >= 1L shl 30 -> 30 to "GB"
        bytes >= 1L shl 20 -> 20 to "MB"
        bytes >= 1L shl 10 -> 10 to "KB"
        else -> 0 to "B"
    }
    return "${NumberFormat.getNumberInstance().apply { maximumFractionDigits = 1 }.format(bytes.toDouble() / (1L shl unit.first))} ${unit.second}"
}
internal actual fun formatBackupSize(template: String, bytes: Long): String = template.replace(
    "%1$.2f", NumberFormat.getNumberInstance().apply {
        minimumFractionDigits = 2
        maximumFractionDigits = 2
    }.format(bytes / 1048576.0),
)
