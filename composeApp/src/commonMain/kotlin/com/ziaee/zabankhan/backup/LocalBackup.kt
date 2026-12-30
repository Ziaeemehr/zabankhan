package com.ziaee.zabankhan.backup

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.room.useWriterConnection
import androidx.room.useReaderConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.SQLiteConnection
import com.ziaee.zabankhan.app.AppContainer
import com.ziaee.zabankhan.content.ZipArchive
import com.ziaee.zabankhan.data.DB_NAME
import com.ziaee.zabankhan.data.PREFS_FILE
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import com.ziaee.zabankhan.data.createPrefsStore
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.HashingSink
import okio.blackholeSink
import kotlin.time.Clock

const val BACKUP_SCHEMA_VERSION = com.ziaee.zabankhan.data.DATABASE_VERSION
private const val MAX_BACKUP_BYTES = 256L * 1024 * 1024
class BackupTooLargeException : IllegalArgumentException("Backup exceeds 256 MiB")
@Serializable data class BackupPdfRef(val path: String, val size: Long, val sha256: String)
@Serializable
data class BackupManifest(val appVersion: String, val schemaVersion: Int, val formatVersion: Int = 1, val filesRoot: String = "", val includesPdfs: Boolean? = null, val pdfs: List<BackupPdfRef> = emptyList())

fun validateBackupManifest(manifest: BackupManifest, currentSchema: Int = BACKUP_SCHEMA_VERSION) {
    require(manifest.formatVersion == 1) { "Unsupported backup format" }
    require(manifest.schemaVersion in 1..currentSchema) { "Backup needs a newer app version" }
    require(manifest.appVersion.isNotBlank()) { "Missing application version" }
}

data class BackupPaths(val database: String, val files: String, val automatic: String, val exports: String)
expect fun backupPaths(): BackupPaths
expect fun shareBackup(path: String)
expect fun appVersion(): String
internal expect fun openBackupDatabase(path: String): com.ziaee.zabankhan.data.AppDatabase

object BackupRuntime {
    var lastFailure: String? = null
    var onRestored: (() -> Unit)? = null
}
internal val backupMutex = Mutex()
private val fs get() = FileSystem.SYSTEM
private val json = Json { ignoreUnknownKeys = true }

suspend fun createLocalBackup(container: AppContainer, automatic: Boolean = false, embedPdfs: Boolean = false): String = backupMutex.withLock {
    createLocalBackupLocked(container, automatic, embedPdfs)
}

/** What the app can fetch or ask for again: subtitles from YouTube and saved AI feedback. Subtitles from the learner's own files stay. */
internal fun dropCachesFromBackup(databaseCopy: Path) {
    BundledSQLiteDriver().open(databaseCopy.toString()).use { db ->
        db.prepare("DELETE FROM kv_cache WHERE key LIKE 'feedback:%' OR (key LIKE 'watch:captions:%' AND instr(value, '\"source\":\"youtube\"') > 0)").use { it.step() }
        db.prepare("VACUUM").use { it.step() }
        db.prepare("PRAGMA wal_checkpoint(TRUNCATE)").use { check(it.step() && it.getLong(0) == 0L) { "Backup copy is busy" } }
    }
}

internal suspend fun createLocalBackupLocked(container: AppContainer, automatic: Boolean = false, embedPdfs: Boolean = false, onPdfsOmitted: () -> Unit = {}): String = withContext(Dispatchers.IO) {
        val slim = backupPaths().files.toPath() / "backup-copy.db"
        fun deleteSlim() = listOf("", "-wal", "-shm", "-journal").forEach { fs.delete((slim.toString() + it).toPath(), mustExist = false) }
        try {
        container.settings.persistForBackup()
        // Checkpoint through the same Room connection pool before reading the main database file.
        container.database.useWriterConnection { connection ->
            connection.usePrepared("PRAGMA wal_checkpoint(TRUNCATE)") { statement ->
                check(statement.step() && statement.getLong(0) == 0L) { "Database is busy; try again" }
            }
            val paths = backupPaths()
            val pdfRefs = mutableListOf<BackupPdfRef>()
            var entries = linkedMapOf("manifest.json" to byteArrayOf())
            deleteSlim()
            // Without room for the smaller copy, the database goes in as it is.
            val database = runCatching { fs.copy(paths.database.toPath(), slim); dropCachesFromBackup(slim); slim }.getOrDefault(paths.database.toPath())
            val sources = linkedMapOf(DB_NAME to database)
            val base = paths.files.toPath()
            val prefs = base / PREFS_FILE
            check(fs.exists(prefs)) { "Preferences have not been saved yet" }
            sources[PREFS_FILE] = prefs
            for (directory in listOf("videos", "text_bodies", "text_images")) {
                val root = base / directory
                if (fs.exists(root)) fs.listRecursively(root).forEach { file ->
                    if (fs.metadata(file).isRegularFile) sources["$directory/${file.relativeTo(root).segments.joinToString("/")}"] = file
                }
            }
            run {
                val root = base / "pdfs"
                // Skip orphan PDFs left behind by deleted texts.
                val used = container.texts.pdfPaths().map { it.toPath().name }.toSet()
                if (fs.exists(root)) fs.listRecursively(root).filter { fs.metadata(it).isRegularFile && it.name in used }.forEach { file ->
                    val hash = sha256Hex(file)
                    pdfRefs += BackupPdfRef(file.relativeTo(root).segments.joinToString("/"), fs.metadata(file).size ?: 0L, hash)
                }
            }
            entries["manifest.json"] = json.encodeToString(BackupManifest(appVersion(), BACKUP_SCHEMA_VERSION, filesRoot = paths.files, includesPdfs = pdfRefs.isNotEmpty(), pdfs = pdfRefs)).encodeToByteArray()
            if (embedPdfs) {
                pdfRefs.forEach { ref ->
                    val p = ref.path.toPath()
                    require(!p.isAbsolute && p.segments.none { it == ".." }) { "Invalid PDF reference path" }
                    sources["pdfs/${ref.path}"] = base / "pdfs" / p
                }
            }
            // Stream files into the zip one chunk at a time; reading them all into memory crashed with OOM on large libraries.
            fun sizes() = linkedMapOf("manifest.json" to entries.getValue("manifest.json").size.toLong()) +
                sources.mapValues { (_, file) -> fs.metadata(file).size ?: 0L }
            if (ZipArchive.storedSize(sizes()) > MAX_BACKUP_BYTES) {
                if (embedPdfs && sources.keys.any { it.startsWith("pdfs/") }) {
                    sources.keys.filter { it.startsWith("pdfs/") }.forEach(sources::remove)
                    BackupRuntime.lastFailure = "PDFs were omitted because the backup exceeds 256 MiB"
                    onPdfsOmitted()
                }
                if (ZipArchive.storedSize(sizes()) > MAX_BACKUP_BYTES) throw BackupTooLargeException()
            }
            val destination = (if (automatic) paths.automatic else paths.exports).toPath()
            fs.createDirectories(destination)
            var timestamp = Clock.System.now().toEpochMilliseconds()
            fun targetPath() = destination / "zabankhan-${timestamp.toString().padStart(16, '0')}.zip"
            while (fs.exists(targetPath())) timestamp++
            val target = targetPath()
            val temp = target.parent!! / "${target.name}.tmp"
            try {
                fs.write(temp) {
                    ZipArchive.writeStored(this, sizes()) { name ->
                        sources[name]?.let { fs.source(it) } ?: okio.Buffer().write(entries.getValue(name))
                    }
                }
                fs.atomicMove(temp, target)
            } finally { fs.delete(temp, mustExist = false) }
            if (automatic) container.settings.backupPrefs.setLastDatabaseStamp(databaseModifiedAt())
            target.toString()
        }
        } finally { deleteSlim() }
}

suspend fun validateBackup(path: String): BackupManifest = withContext(Dispatchers.IO) {
    val entries = readBackup(path)
    validateEntries(entries)
}

private fun validateEntries(entries: Map<String, ByteArray>): BackupManifest {
    val manifest = json.decodeFromString<BackupManifest>(requireNotNull(entries["manifest.json"]) { "Missing backup manifest" }.decodeToString())
    validateBackupManifest(manifest)
    validateDatabaseHeader(requireNotNull(entries[DB_NAME]) { "Missing database" }, manifest.schemaVersion)
    require(entries.containsKey(PREFS_FILE)) { "Missing preferences" }
    require(entries.keys.all { it == "manifest.json" || it == DB_NAME || it == PREFS_FILE || it.startsWith("pdfs/") || it.startsWith("videos/") || it.startsWith("text_images/") || it.startsWith("text_bodies/") }) { "Unexpected backup entry" }
    return manifest
}

private fun readBackup(path: String): Map<String, ByteArray> {
    if ((fs.metadata(path.toPath()).size ?: 0L) > MAX_BACKUP_BYTES) throw BackupTooLargeException()
    return ZipArchive.read(fs.read(path.toPath()) { readByteArray() }, MAX_BACKUP_BYTES)
}

internal fun validateDatabaseHeader(bytes: ByteArray, schemaVersion: Int) {
    require(bytes.size >= 100 && bytes.copyOfRange(0, 16).decodeToString() == "SQLite format 3\u0000") { "Invalid SQLite database" }
    val actualVersion = (60..63).fold(0L) { n, i -> (n shl 8) or (bytes[i].toLong() and 255L) }
    require(actualVersion in schemaVersion.toLong()..BACKUP_SCHEMA_VERSION.toLong()) { "Database schema does not match backup manifest" }
}

/** Validate and stage everything before closing the live container or replacing any data. */
suspend fun restoreLocalBackup(container: AppContainer, path: String, driveToken: String? = null) = backupMutex.withLock {
    requireNotNull(BackupRuntime.onRestored) { "No app reload handler installed" }
    var closed = false
    try { withContext(Dispatchers.IO) {
        val entries = readBackup(path)
        val manifest = validateEntries(entries)
        val paths = backupPaths()
        val stage = paths.files.toPath() / "restore-staging"
        fs.deleteRecursively(stage, mustExist = false)
        fs.createDirectories(stage)
        entries.filterKeys { it != "manifest.json" }.forEach { (name, bytes) ->
            val file = stage / name
            fs.createDirectories(file.parent!!)
            fs.write(file) { write(bytes) }
        }
        BundledSQLiteDriver().open((stage / DB_NAME).toString()).use { db ->
            db.prepare("PRAGMA integrity_check").use { statement ->
                check(statement.step() && statement.getText(0) == "ok" && !statement.step()) { "Backup database is damaged" }
            }
        }
        // Room opens lazily: execute a query now to validate identity/schema and run
        // supported migrations while all original files and the live app remain intact.
        val stagedDatabase = openBackupDatabase((stage / DB_NAME).toString())
        try {
            stagedDatabase.useReaderConnection { connection ->
                connection.usePrepared("SELECT COUNT(*) FROM texts") { it.step() }
            }
            stagedDatabase.sync().setMetadata(com.ziaee.zabankhan.data.SyncMetadataEntry("restore_pending", "1"))
            stagedDatabase.sync().setMetadata(com.ziaee.zabankhan.data.SyncMetadataEntry("library_restore_pending", "1"))
            stagedDatabase.sync().setMetadata(com.ziaee.zabankhan.data.SyncMetadataEntry("progress_restore_pending", "1"))
        } finally { stagedDatabase.close() }
        // File paths live inside the database and watch-history JSON. Rebase only the
        // previous sandbox prefix, before swapping the staged database into place.
        BundledSQLiteDriver().open((stage / DB_NAME).toString()).use { db ->
            if (manifest.filesRoot.isNotBlank() && manifest.filesRoot != paths.files) rebaseBackupPaths(db, manifest.filesRoot, paths.files)
            db.prepare("PRAGMA wal_checkpoint(TRUNCATE)").use {
                check(it.step() && it.getLong(0) == 0L) { "Staged database checkpoint failed" }
            }
        }
        // Validate the staged protobuf with DataStore's serializer before replacing
        // the current preferences; use a separate scope and stop its file actor first.
        val stagedPrefsJob = SupervisorJob()
        val currentLessons = container.settings.lessonAnswers.best.first()
        val currentRecaps = container.settings.recapAnswers.best.first()
        val currentResources = container.settings.resourceProgress.state.first()
        val currentPlan = container.settings.dailyPlan.state.first()
        val (currentDismissals, currentDismissedAtMs) = container.settings.backupPrefs.signInPromptSnapshot()
        try {
            createPrefsStore((stage / PREFS_FILE).toString(), CoroutineScope(stagedPrefsJob + Dispatchers.IO)).edit {
                // Older archives included this credential; never restore it.
                it.remove(stringPreferencesKey("llm_api_key"))
                it.remove(stringPreferencesKey("backup:auto_counts"))
                it.remove(databaseStampKey)
                // Keep the sign-in prompt history local to this device.
                if (currentDismissals == null) it.remove(signInDismissalsKey)
                else it[signInDismissalsKey] = currentDismissals
                if (currentDismissedAtMs == null) it.remove(signInDismissedAtMsKey)
                else it[signInDismissedAtMsKey] = currentDismissedAtMs
                // Learning progress only grows: keep the higher score per lesson/unit across device and backup.
                container.settings.lessonAnswers.mergeInto(it, currentLessons)
                container.settings.recapAnswers.mergeInto(it, currentRecaps)
                container.settings.dailyPlan.mergeInto(it, currentPlan)
                container.settings.resourceProgress.mergeInto(it, currentResources)
            }
        } finally { stagedPrefsJob.cancelAndJoin() }
        val base = paths.files.toPath()
        val token = driveToken ?: runCatching { backgroundDriveAccessToken() }.getOrNull()
        val needed = pdfRefsToDownload(manifest.pdfs) { relative ->
            val p = relative.toPath()
            p.isAbsolute || p.segments.any { it == ".." } || fs.exists((base / "pdfs" / p)) || fs.exists((stage / "pdfs" / p))
        }
        var failedPdfs = 0
        if (token != null) {
            val http = io.ktor.client.HttpClient {
                install(io.ktor.client.plugins.HttpTimeout) {
                    requestTimeoutMillis = 10 * 60 * 1000L
                    connectTimeoutMillis = 30_000L
                    socketTimeoutMillis = 30_000L
                }
            }
            val client = DriveBackupClient(http)
            try {
                for (ref in needed) try {
                    val p = ref.path.toPath()
                    require(!p.isAbsolute && p.segments.none { it == ".." }) { "Invalid PDF reference path" }
                    client.downloadPdfBlob(token, ref.sha256, (stage / "pdfs" / p).toString())
                } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                catch (_: Exception) { failedPdfs++ }
            } finally { http.close() }
        } else failedPdfs = needed.size
        BackupRuntime.lastFailure = if (failedPdfs > 0) "$failedPdfs PDF files could not be restored" else null
        AutoBackup.protectCurrentStateLocked(container)
        closed = true
        container.database.close()
        container.settings.closeForRestore()
        val rollback = base / "restore-previous"
        // atomicMove needs the parent to exist; without it every restore fails and rolls back.
        fs.deleteRecursively(rollback, mustExist = false)
        fs.createDirectories(rollback)
        val directories = restoreFileDirectories()
        val targets = listOf(DB_NAME to paths.database.toPath(), PREFS_FILE to (base / PREFS_FILE)) + directories.map { it to (base / it) }
        val moved = mutableListOf<Pair<String, Path>>()
        val addedPdfs = mutableListOf<Path>()
        try {
            for ((name, target) in targets) {
                if (fs.exists(target)) fs.atomicMove(target, rollback / name)
                moved += name to target
                val source = stage / name
                if (fs.exists(source)) { fs.createDirectories(target.parent!!); fs.atomicMove(source, target) }
            }
            mergeBackupPdfs(stage / "pdfs", base / "pdfs", addedPdfs)
            for (suffix in listOf("-wal", "-shm")) fs.delete((paths.database + suffix).toPath(), mustExist = false)
        } catch (failure: Exception) {
            addedPdfs.asReversed().forEach { fs.delete(it, mustExist = false) }
            moved.asReversed().forEach { (name, target) ->
                fs.deleteRecursively(target, mustExist = false)
                if (fs.exists(rollback / name)) fs.atomicMove(rollback / name, target)
            }
            throw failure
        } finally {
            fs.deleteRecursively(stage, mustExist = false)
        }
        fs.deleteRecursively(rollback, mustExist = false)
    } } finally {
        if (closed) withContext(NonCancellable + Dispatchers.Main) { BackupRuntime.onRestored?.invoke() }
    }
}

/** Streams the file through SHA-256 so large PDFs are never loaded into memory. */
internal fun sha256Hex(file: Path): String {
    val sink = HashingSink.sha256(blackholeSink())
    fs.read(file) { readAll(sink) }
    return sink.hash.hex()
}

internal fun mergeBackupPdfs(stageDir: Path, targetDir: Path, added: MutableList<Path> = mutableListOf()) {
    if (!fs.exists(stageDir)) return
    for (source in fs.listRecursively(stageDir)) {
        if (!fs.metadata(source).isRegularFile) continue
        val target = targetDir / source.relativeTo(stageDir)
        if (fs.exists(target)) continue
        fs.createDirectories(target.parent!!)
        fs.atomicMove(source, target)
        added += target
    }
}

internal fun rebaseBackupPaths(db: SQLiteConnection, previousRoot: String, newRoot: String) {
    require(previousRoot.isNotBlank() && newRoot.isNotBlank())
    val previousPath = previousRoot.toPath()
    val windows = previousPath.volumeLetter != null || previousRoot.startsWith("\\\\")
    val oldRoots = if (windows) listOf(previousRoot.trimEnd('/', '\\') + "\\", previousRoot.trimEnd('/', '\\') + "/")
        else listOf(previousRoot.trimEnd('/') + "/")
    val target = newRoot.trimEnd('/', '\\') + "/"
    fun rebase(sql: String, columns: Int, from: String, to: String) {
        db.prepare(sql).use { statement ->
            repeat(columns) { column ->
                statement.bindText(column * 2 + 1, from)
                statement.bindText(column * 2 + 2, to)
            }
            statement.step()
        }
    }
    fun jsonString(value: String) = json.encodeToString(value).drop(1).dropLast(1)
    val hasVideos = db.prepare("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = 'saved_videos'")
        .use { it.step() }
    for (oldRoot in oldRoots) {
        rebase("UPDATE texts SET pdfPath = replace(pdfPath, ?, ?), externalKey = replace(externalKey, ?, ?), " +
            "imagePath = replace(imagePath, ?, ?), bodyPath = replace(bodyPath, ?, ?)", 4, oldRoot, target)
        rebase("UPDATE kv_cache SET value = replace(value, ?, ?) WHERE key LIKE 'watch:history:%' OR key LIKE 'watch:shadow:%'",
            1, jsonString(oldRoot), jsonString(target))
        if (hasVideos) {
            val separator = oldRoot.last()
            rebase("UPDATE saved_videos SET path = replace(path, ?, ?), subtitlePath = replace(subtitlePath, ?, ?)",
                2, "${oldRoot}videos$separator", "${target}videos/")
        }
    }
    if (!windows || '\\' in newRoot) return
    // Moving from Windows: the part below the root still has backslashes.
    fun slashes(table: String, column: String, separator: String, where: String = "1") =
        db.prepare("UPDATE $table SET $column = replace($column, ?, '/') WHERE instr($column, ?) > 0 AND $where").use {
            it.bindText(1, separator)
            it.bindText(2, target)
            it.step()
        }
    listOf("pdfPath", "externalKey", "imagePath", "bodyPath").forEach { slashes("texts", it, "\\") }
    slashes("kv_cache", "value", "\\\\", "(key LIKE 'watch:history:%' OR key LIKE 'watch:shadow:%')")
    if (hasVideos) listOf("path", "subtitlePath").forEach { slashes("saved_videos", it, "\\") }
}

suspend fun automaticBackupIfDue(container: AppContainer) = AutoBackup.backUpIfChanged(container)
