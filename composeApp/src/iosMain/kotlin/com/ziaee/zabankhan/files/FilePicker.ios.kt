@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package com.ziaee.zabankhan.files

import androidx.compose.runtime.*
import com.ziaee.zabankhan.pdf.AppFiles
import kotlinx.coroutines.*
import okio.FileSystem
import okio.HashingSink
import okio.Path
import okio.Path.Companion.toPath
import okio.buffer
import okio.use
import platform.Foundation.*
import platform.UIKit.*
import platform.UniformTypeIdentifiers.*
import platform.darwin.NSObject

internal fun copyPickedFile(source: Path, types: List<FileKind>): PickedFile {
    val extension = source.name.substringAfterLast('.', "").lowercase()
    val kind = requireNotNull(types.firstOrNull { extension in it.extensions })
    if (kind == FileKind.CARD_IMAGE) {
        val fs = FileSystem.SYSTEM
        val temp = NSTemporaryDirectory().toPath() / ("card-image-" + NSUUID().UUIDString + ".$extension")
        try {
            fs.source(source).buffer().use { input -> fs.sink(temp).buffer().use { input.copyCardImageTo(it) } }
            return PickedFile(temp.toString(), source.name)
        } catch (e: Exception) {
            fs.delete(temp, mustExist = false)
            throw e
        }
    }
    val directory = (AppFiles.filesDir + "/" + when(kind) {
        FileKind.PDF -> "pdfs"; FileKind.VIDEO, FileKind.SUBTITLE -> "videos"; else -> "imports"
    }).toPath()
    val fs = FileSystem.SYSTEM
    fs.createDirectories(directory)
    val temporary = directory / (NSUUID().UUIDString + ".tmp")
    try {
        val hashing = HashingSink.sha256(fs.sink(temporary))
        hashing.buffer().use { output -> fs.source(source).buffer().use { output.writeAll(it) } }
        val target = directory / (hashing.hash.hex() + ".$extension")
        if (!fs.exists(target)) fs.atomicMove(temporary, target)
        val name = source.name
        fs.write((target.toString() + ".title").toPath()) { writeUtf8(name.substringBeforeLast('.')) }
        return PickedFile(target.toString(), name)
    } finally { fs.delete(temporary, mustExist = false) }
}

private class FilePickerDelegate(val types: List<FileKind>, val scope: CoroutineScope, val picked: (PickedFile?) -> Unit) : NSObject(), UIDocumentPickerDelegateProtocol {
    override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) { picked(null) }
    override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
        val url = didPickDocumentsAtURLs.firstOrNull() as? NSURL ?: return picked(null)
        val scoped = url.startAccessingSecurityScopedResource()
        scope.launch {
            val result = try { withContext(Dispatchers.IO) {
                copyPickedFile(requireNotNull(url.path).toPath(), types)
            } } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
            finally { if (scoped) url.stopAccessingSecurityScopedResource() }
            picked(result ?: failedCardImagePick.takeIf { FileKind.CARD_IMAGE in types })
        }
    }
}
@Composable actual fun rememberFilePicker(types: List<FileKind>, onPicked: (PickedFile?) -> Unit): () -> Unit {
    val callback by rememberUpdatedState(onPicked)
    val scope = rememberCoroutineScope()
    val delegate = remember(types) { FilePickerDelegate(types, scope) { callback(it) } }
    return remember(types) { {
        val contentTypes = types.flatMap { it.extensions }.mapNotNull { UTType.typeWithFilenameExtension(it) }
            .let { resolved -> if (FileKind.ANKI in types) resolved + UTTypeData else resolved }
            .ifEmpty { listOf(UTTypeData) }
        val picker = UIDocumentPickerViewController(forOpeningContentTypes = contentTypes, asCopy = true)
        picker.delegate = delegate
        var root = UIApplication.sharedApplication.keyWindow?.rootViewController
        while (root?.presentedViewController != null) root = root.presentedViewController
        root?.presentViewController(picker, true, null) ?: callback(null)
    } }
}
