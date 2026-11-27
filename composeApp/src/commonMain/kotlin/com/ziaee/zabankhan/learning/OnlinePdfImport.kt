package com.ziaee.zabankhan.learning

import androidx.room.immediateTransaction
import androidx.room.useWriterConnection
import com.ziaee.zabankhan.app.AppContainer
import com.ziaee.zabankhan.backup.sha256Hex
import com.ziaee.zabankhan.data.LibraryFolder
import com.ziaee.zabankhan.data.TextDocument
import com.ziaee.zabankhan.files.PickedFile
import com.ziaee.zabankhan.pdf.AppFiles
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import io.ktor.http.isSuccess
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path.Companion.toPath
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

private const val MAX_PDF_BYTES = 128L * 1024 * 1024

@OptIn(ExperimentalUuidApi::class)
internal suspend fun downloadLibraryPdf(container: AppContainer, language: String, link: String): Long =
    withContext(Dispatchers.IO) {
        val url = Url(link)
        require(url.protocol == URLProtocol.HTTPS && url.host.isNotBlank() && url.user == null && url.password == null)
        val fs = FileSystem.SYSTEM
        val directory = AppFiles.filesDir.toPath() / "pdfs"
        fs.createDirectories(directory)
        val temporary = directory / ".download-${Uuid.random()}.tmp"
        try {
            container.http.prepareGet(url.toString()).execute { response ->
                require(response.status.isSuccess() && response.call.request.url.protocol == URLProtocol.HTTPS)
                val channel = response.bodyAsChannel()
                fs.write(temporary) {
                    val buffer = ByteArray(8192)
                    var total = 0L
                    while (true) {
                        val size = channel.readAvailable(buffer, 0, buffer.size)
                        if (size == -1) break
                        total += size
                        require(total <= MAX_PDF_BYTES) { "PDF is too large" }
                        write(buffer, 0, size)
                    }
                }
            }
            require(fs.read(temporary) { readUtf8(5) } == "%PDF-") { "Not a direct PDF link" }
            val target = directory / "${sha256Hex(temporary)}.pdf"
            if (!fs.exists(target)) fs.atomicMove(temporary, target)
            val name = url.segments.lastOrNull()?.takeIf { it.isNotBlank() } ?: "PDF"
            addPdfToDefaultFolder(container, language, PickedFile(target.toString(), name), link)
        } finally {
            fs.delete(temporary, mustExist = false)
        }
    }

internal suspend fun addPdfToDefaultFolder(
    container: AppContainer,
    language: String,
    file: PickedFile,
    sourceUrl: String? = null,
): Long = withContext(Dispatchers.IO) {
    val path = file.path.toPath()
    require(FileSystem.SYSTEM.read(path) { readUtf8(5) } == "%PDF-") { "Invalid PDF" }
    val key = "import:pdf:$language:${path.name.substringBeforeLast('.')}"
    container.database.useWriterConnection { connection ->
        connection.immediateTransaction {
            val texts = container.texts
            val existing = texts.getByExternalKey(key)
            if (existing != null) {
                if (existing.pdfPath != file.path) texts.update(existing.copy(pdfPath = file.path))
                existing.id
            } else {
                val folders = container.database.libraryOrganizer()
                val folderId = folders.findFolderByName(language, "PDF")?.id
                    ?: folders.insertFolder(LibraryFolder(lang = language, name = "PDF"))
                texts.insert(
                    TextDocument(
                        lang = language,
                        title = file.displayName.substringBeforeLast('.').ifBlank { "PDF" },
                        body = "",
                        pdfPath = file.path,
                        folderId = folderId,
                        sourceUrl = sourceUrl,
                        externalKey = key,
                    ),
                )
            }
        }
    }
}
