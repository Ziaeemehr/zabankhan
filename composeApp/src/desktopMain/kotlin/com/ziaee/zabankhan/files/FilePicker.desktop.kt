package com.ziaee.zabankhan.files

import com.ziaee.zabankhan.data.DesktopOs
import androidx.compose.runtime.*
import com.ziaee.zabankhan.data.DesktopDirs
import kotlinx.coroutines.*
import okio.FileSystem
import okio.HashingSink
import okio.Path.Companion.toOkioPath
import okio.buffer
import java.awt.EventQueue
import java.awt.FileDialog
import java.awt.Frame
import java.awt.KeyboardFocusManager
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import javax.swing.JOptionPane

private val fs = FileSystem.SYSTEM
private val dialogs = CoroutineScope(SupervisorJob() + Dispatchers.Main)

internal fun copyPickedFile(source: File, types: List<FileKind>): PickedFile {
    val extension = source.extension.lowercase()
    val kind = requireNotNull(types.firstOrNull { extension in it.extensions }) { "Unsupported file type" }
    val directory = when (kind) {
        FileKind.CARD_IMAGE -> DesktopDirs.cache
        FileKind.PDF -> DesktopDirs.data.resolve("pdfs")
        FileKind.VIDEO, FileKind.SUBTITLE -> DesktopDirs.data.resolve("videos")
        else -> DesktopDirs.data.resolve("imports")
    }.apply { mkdirs() }
    val temporary = File.createTempFile("import-", ".$extension", directory).toOkioPath()
    var keepTemporary = false
    try {
        fs.source(source.toOkioPath()).buffer().use { input ->
            if (kind == FileKind.CARD_IMAGE) {
                fs.sink(temporary).buffer().use { input.copyCardImageTo(it) }
                keepTemporary = true
                return PickedFile(temporary.toFile().absolutePath, source.name)
            }
            val hashing = HashingSink.sha256(fs.sink(temporary))
            hashing.buffer().use { input.readAll(it) }
            val target = directory.toOkioPath() / "${hashing.hash.hex()}.$extension"
            if (!fs.exists(target)) fs.atomicMove(temporary, target)
            fs.write(directory.toOkioPath() / "${target.name}.title") { writeUtf8(source.nameWithoutExtension) }
            return PickedFile(target.toFile().absolutePath, source.name)
        }
    } finally {
        if (!keepTemporary) fs.delete(temporary)
    }
}

// AWT must create and show the native modal dialog on its EDT. Its modal event loop
// keeps dispatching UI work, and the import or export itself runs on Dispatchers.IO.
private suspend fun nativeDialog(mode: Int, suggestion: String?, extensions: Set<String> = emptySet()): File? {
    val selected = CompletableDeferred<File?>()
    EventQueue.invokeLater {
        if (!selected.isActive) return@invokeLater
        try {
            val parent = KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow as? Frame
            val dialog = FileDialog(parent, if (mode == FileDialog.SAVE) "Save file" else "Open file", mode)
            try {
                // Windows ignores FilenameFilter but accepts a pattern list as the file name.
                dialog.file = suggestion ?: extensions.takeIf { it.isNotEmpty() && DesktopOs.current == DesktopOs.WINDOWS }
                    ?.joinToString(";") { "*.$it" }
                if (extensions.isNotEmpty()) dialog.setFilenameFilter { _, name ->
                    name.substringAfterLast('.', "").lowercase() in extensions
                }
                dialog.isVisible = true
                selected.complete(dialog.files.firstOrNull())
            } finally { dialog.dispose() }
        } catch (e: Exception) { selected.completeExceptionally(e) }
    }
    return try { selected.await() } finally { selected.cancel() }
}

@Composable
actual fun rememberFilePicker(types: List<FileKind>, onPicked: (PickedFile?) -> Unit): () -> Unit {
    val callback by rememberUpdatedState(onPicked)
    val scope = rememberCoroutineScope()
    return remember(scope, types) {
        {
            scope.launch {
                val extensions = types.flatMap { it.extensions }.toSet()
                val file = try { nativeDialog(FileDialog.LOAD, null, extensions) }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { null }
                val result = if (file == null) null else withContext(Dispatchers.IO) {
                    runCatching { copyPickedFile(file, types) }.getOrNull()
                        ?: failedCardImagePick.takeIf { FileKind.CARD_IMAGE in types }
                }
                callback(result)
            }
            Unit
        }
    }
}

internal fun saveDesktopFile(name: String, write: suspend (File) -> Unit) {
    dialogs.launch {
        try {
            val target = nativeDialog(FileDialog.SAVE, File(name).name) ?: return@launch
            withContext(Dispatchers.IO) {
                val temporary = File.createTempFile(".zabankhan-", ".tmp", target.absoluteFile.parentFile)
                try {
                    write(temporary)
                    Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
                } finally { temporary.delete() }
            }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            EventQueue.invokeLater {
                JOptionPane.showMessageDialog(
                    KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow,
                    e.localizedMessage ?: "The file could not be saved.",
                    "Zabankhan",
                    JOptionPane.ERROR_MESSAGE,
                )
            }
        }
    }
}
