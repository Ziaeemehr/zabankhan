package com.ziaee.zabankhan.files

import androidx.compose.runtime.Composable
import okio.BufferedSink
import okio.BufferedSource

enum class FileKind(val extensions: List<String>) {
    PDF(listOf("pdf")), EPUB(listOf("epub")), TEXT(listOf("txt", "md", "markdown")),
    IMAGE(listOf("jpg", "jpeg", "png", "heic", "webp")), CARD_IMAGE(listOf("jpg", "jpeg", "png", "webp")), CSV(listOf("csv", "tsv")), JSON(listOf("json")),
    VIDEO(listOf("mp4", "m4v", "mov")), SUBTITLE(listOf("srt", "vtt")), ZIP(listOf("zip")), ANKI(listOf("apkg", "colpkg"))
}
data class PickedFile(val path: String, val displayName: String)

internal val failedCardImagePick = PickedFile("", "")

/** Copies security-scoped/provider content into private storage before returning. */
@Composable expect fun rememberFilePicker(types: List<FileKind>, onPicked: (PickedFile?) -> Unit): () -> Unit

private const val MAX_CARD_IMAGE_FILE_BYTES = 16L * 1024 * 1024

internal fun BufferedSource.copyCardImageTo(sink: BufferedSink) {
    val size = readAll(LimitedCardImageSink(sink))
    require(size > 0) { "Empty image file" }
}

private class LimitedCardImageSink(private val sink: BufferedSink) : okio.Sink {
    private var bytesWritten = 0L

    override fun write(source: okio.Buffer, byteCount: Long) {
        bytesWritten += byteCount
        require(bytesWritten <= MAX_CARD_IMAGE_FILE_BYTES) { "Image file is too large" }
        sink.write(source, byteCount)
    }

    override fun flush() = sink.flush()
    override fun timeout() = sink.timeout()
    override fun close() = sink.close()
}
