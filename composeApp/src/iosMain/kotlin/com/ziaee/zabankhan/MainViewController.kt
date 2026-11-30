@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.ziaee.zabankhan

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import platform.Foundation.NSFileManager
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSUserDefaults
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import androidx.compose.ui.window.ComposeUIViewController
import com.ziaee.zabankhan.app.AppContainer
import com.ziaee.zabankhan.backup.BackupRuntime
import com.ziaee.zabankhan.backup.installBackupLifecycle
import com.ziaee.zabankhan.data.*
import com.ziaee.zabankhan.files.FileKind
import com.ziaee.zabankhan.files.PickedFile
import com.ziaee.zabankhan.files.copyPickedFile
import com.ziaee.zabankhan.reminder.initializeIosReviewReminders
import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath

private fun newContainer(): AppContainer {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    // Keep iCloud device backups small: these are re-downloadable models/dictionaries and local backup copies of data that is backed up anyway.
    listOf("vosk", "own-dictionary", "Backups").forEach { com.ziaee.zabankhan.data.excludeFromICloudBackup("${com.ziaee.zabankhan.data.iosDocumentsDir()}/$it") }
    return AppContainer(iosDatabase(), SettingsRepository(createPrefsStore(iosPrefsPath(), scope), scope), HttpClient(Darwin))
}
private val containerState by lazy { mutableStateOf(newContainer()) }
private val requests = mutableStateListOf<AppOpenRequest>()
private var requestId = 0L
private val importScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
private val documentKinds = listOf(FileKind.PDF, FileKind.EPUB, FileKind.TEXT)
private const val appGroup = "group.com.ziaee.zabankhan"
private var sharedDocumentsJob: Job? = null

/** The Swift host transfers ownership of its app-private staging copy to the importer. */
fun importStagedDocument(path: String?) {
    importScope.launch {
        val file = if (path == null) null else withContext(Dispatchers.IO) {
            consumeStagedDocument(path.toPath())
        }
        requests.add(AppOpenRequest(file = file, importFailed = file == null, id = ++requestId))
    }
}

private fun consumeStagedDocument(path: Path): PickedFile? {
    val fs = FileSystem.SYSTEM
    return try {
        copyPickedFile(path, documentKinds)
    } catch (_: Exception) {
        null
    } finally {
        runCatching {
            fs.delete(path)
            path.parent?.let { fs.delete(it) }
        }
    }
}

private fun consumeSharedDocuments() {
    if (sharedDocumentsJob?.isActive == true) return
    sharedDocumentsJob = importScope.launch {
        val inbox = NSFileManager.defaultManager.containerURLForSecurityApplicationGroupIdentifier(appGroup)
            ?.path?.toPath()?.resolve("PendingDocuments") ?: return@launch
        val fs = FileSystem.SYSTEM
        val paths = withContext(Dispatchers.IO) {
            fs.listOrNull(inbox).orEmpty().mapNotNull { fs.listOrNull(it)?.singleOrNull() }
        }
        for (path in paths) {
            val file = withContext(Dispatchers.IO) { consumeStagedDocument(path) }
            requests.add(AppOpenRequest(file = file, importFailed = file == null, id = ++requestId))
        }
    }
}

fun MainViewController(): platform.UIKit.UIViewController {
    initializeIosReviewReminders()
    BackupRuntime.onRestored = {
        containerState.value.close()
        containerState.value = newContainer()
    }
    installBackupLifecycle { containerState.value }
    fun consumePendingShare() {
        consumeSharedDocuments()
        val defaults = NSUserDefaults(suiteName = appGroup)
        val text = defaults.stringForKey("pendingShare") ?: return
        defaults.removeObjectForKey("pendingShare")
        if (text.isNotBlank()) requests.add(AppOpenRequest(text = text.take(100_000), id = ++requestId))
    }
    consumePendingShare()
    return ComposeUIViewController {
        DisposableEffect(Unit) {
            val center = NSNotificationCenter.defaultCenter
            val observer = center.addObserverForName(
                UIApplicationDidBecomeActiveNotification, null, NSOperationQueue.mainQueue,
            ) { consumePendingShare() }
            // Also check after installing the observer to cover activation during startup.
            consumePendingShare()
            onDispose { center.removeObserver(observer) }
        }
        val request = requests.firstOrNull()
        App(containerState.value, request, onRequestHandled = { if (request != null) requests.remove(request) })
    }
}
