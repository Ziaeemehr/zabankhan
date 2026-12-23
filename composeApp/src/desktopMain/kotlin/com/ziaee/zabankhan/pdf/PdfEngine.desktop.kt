package com.ziaee.zabankhan.pdf

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.ziaee.zabankhan.data.DesktopDirs
import com.ziaee.zabankhan.data.DesktopOs
import com.ziaee.zabankhan.data.desktopExecutable
import com.ziaee.zabankhan.files.FileKind
import com.ziaee.zabankhan.files.rememberFilePicker
import com.ziaee.zabankhan.lang.Languages
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import org.apache.pdfbox.io.MemoryUsageSetting
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import org.apache.pdfbox.rendering.PDFRenderer
import org.apache.pdfbox.text.PDFTextStripper
import org.apache.pdfbox.text.TextPosition
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.io.File
import java.nio.file.Files
import java.util.Locale
import java.util.concurrent.TimeUnit

actual object AppFiles {
    actual val filesDir: String get() = DesktopDirs.data.absolutePath
    actual val cacheDir: String get() = DesktopDirs.cache.absolutePath
}

actual fun openPdf(path: String): PdfDocumentHandle = DesktopPdf(File(path))

private class DesktopPdf(file: File) : PdfDocumentHandle {
    private val doc = PDDocument.load(file, MemoryUsageSetting.setupTempFileOnly())
    private val renderer = PDFRenderer(doc).apply { isSubsamplingAllowed = true }
    private val lock = Any()
    private var closed = false
    override val pageCount: Int = doc.numberOfPages

    private suspend fun <T> read(block: () -> T): T = withContext(Dispatchers.IO) {
        synchronized(lock) { check(!closed); block() }
    }

    private fun pageDimensions(index: Int): Pair<Float, Float> {
        val page = doc.getPage(index)
        val box = page.cropBox
        return if (page.rotation % 180 == 0) box.width to box.height else box.height to box.width
    }
    override suspend fun pageAspect(index: Int): Float = read {
        val (width, height) = pageDimensions(index)
        height / width
    }
    override suspend fun renderPage(index: Int, widthPx: Int): ImageBitmap = read {
        val (width, height) = pageDimensions(index)
        val scale = minOf(widthPx.coerceIn(1, 4096) / width, 8192f / height)
        renderer.renderImage(index, scale).toComposeImageBitmap()
    }
    override suspend fun words(index: Int): List<PdfWord> = read {
        val page = doc.getPage(index)
        val box = page.cropBox ?: page.mediaBox
        val chars = mutableListOf<PdfCharacter>()
        val stripper = object : PDFTextStripper() {
            override fun writeString(text: String, textPositions: MutableList<TextPosition>) {
                var previous: TextPosition? = null
                textPositions.forEach { p ->
                    val old = previous
                    val gap = old == null || kotlin.math.abs(p.yDirAdj - old.yDirAdj) > old.heightDir * .6f ||
                        p.xDirAdj - (old.xDirAdj + old.widthDirAdj) > p.widthOfSpace * .45f
                    val rect = normalizePdfBounds(PdfRect(p.xDirAdj, p.yDirAdj - p.heightDir,
                        p.xDirAdj + p.widthDirAdj, p.yDirAdj), box.width, box.height, p.dir.toInt(), page.rotation)
                    chars += PdfCharacter(p.unicode.orEmpty(), rect, gap)
                    previous = p
                }
            }
        }.apply { startPage = index + 1; endPage = index + 1; sortByPosition = false }
        stripper.getText(doc)
        groupPdfCharacters(chars)
    }
    override suspend fun outline(): List<PdfOutlineItem> = read {
            val result = mutableListOf<PdfOutlineItem>()
            fun add(items: Iterable<PDOutlineItem>, level: Int) {
                for (item in items) {
                    // A damaged file can link entries in a circle.
                    if (result.size >= PDF_OUTLINE_LIMIT || level > 12) return
                    val page = runCatching { item.findDestinationPage(doc) }.getOrNull()?.let(doc.pages::indexOf)?.takeIf { it >= 0 }
                    result += PdfOutlineItem(item.title?.trim().orEmpty().ifEmpty { "–" }, page, level)
                    add(item.children(), level + 1)
                }
            }
            runCatching { doc.documentCatalog.documentOutline?.let { add(it.children(), 0) } }
            result
    }
    override suspend fun pageText(index: Int) = words(index).joinToString(" ") { it.text }
    override fun close() = synchronized(lock) {
        if (!closed) {
            closed = true
            doc.close()
        }
    }
}

/** macOS reads scans with its own Vision framework, like the iPhone app: same words, so synced highlights line up. */
private val visionScript = """
    ObjC.import('Vision'); ObjC.import('AppKit');
    function run(argv) {
      const handler = $.VNImageRequestHandler.alloc.initWithURLOptions($.NSURL.fileURLWithPath(argv[0]), $());
      const request = $.VNRecognizeTextRequest.alloc.init;
      request.recognitionLanguages = $([argv[2]]);
      request.usesLanguageCorrection = true;
      // Reading the NSError through Ref() crashes osascript. Try twice: the first run may fail while macOS prepares its model.
      const perform = () => handler.performRequestsError($([request]), null);
      if (!perform() && !perform()) {
        // The accurate model can stay unavailable for hours (Neural Engine errors); the fast one does not need it.
        request.recognitionLevel = $.VNRequestTextRecognitionLevelFast;
        if (!perform()) throw new Error('macOS could not read the text in this image');
      }
      const clamp = value => Math.min(1, Math.max(0, value));
      const lines = [];
      for (let i = 0; i < request.results.count; i++) {
        const candidates = request.results.objectAtIndex(i).topCandidates(1);
        if (candidates.count == 0) continue;
        const candidate = candidates.objectAtIndex(0);
        for (const match of ObjC.unwrap(candidate.string).matchAll(/\S+/g)) {
          const found = candidate.boundingBoxForRangeError($.NSMakeRange(match.index, match[0].length), null);
          if (found.isNil()) continue;
          const o = found.boundingBox.origin, s = found.boundingBox.size;
          lines.push([o.x, 1 - o.y - s.height, o.x + s.width, 1 - o.y].map(clamp).concat(match[0]).join('\t'));
        }
      }
      if (!$(lines.join('\n')).writeToFileAtomicallyEncodingError(argv[1], true, $.NSUTF8StringEncoding, null)) throw new Error('Cannot write OCR result');
    }
""".trimIndent()

actual fun createOcrEngine(): OcrEngine = object : OcrEngine {
    override suspend fun recognizeWords(image: ImageBitmap, langCode: String): List<PdfWord> = runInterruptible(Dispatchers.IO) {
        val language = requireNotNull(Languages.byCode(langCode))
        val mac = DesktopOs.current == DesktopOs.MAC
        val executable = if (mac) File("/usr/bin/osascript") else desktopExecutable("tesseract")
            ?: throw UnsupportedOperationException("OCR requires the Tesseract executable on PATH.")
        val locale = Locale.forLanguageTag(language.sttLocale).getISO3Language()
        val directory = Files.createTempDirectory(DesktopDirs.cache.toPath(), "ocr-").toFile()
        try {
            val input = directory.resolve("page.png")
            Image.makeFromBitmap(image.asSkiaBitmap()).use { encoded ->
                requireNotNull(encoded.encodeToData(EncodedImageFormat.PNG)).use { input.writeBytes(it.bytes) }
            }
            val output = directory.resolve("words")
            val errors = directory.resolve("errors.txt")
            val command = if (mac) listOf("-l", "JavaScript", "-e", visionScript, input.absolutePath, output.absolutePath, language.sttLocale)
                else listOf(input.absolutePath, output.absolutePath, "-l", locale, "tsv")
            val process = ProcessBuilder(listOf(executable.absolutePath) + command)
                .redirectError(errors).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
            try {
                check(process.waitFor(90, TimeUnit.SECONDS)) { "OCR timed out." }
                check(process.exitValue() == 0) { "OCR failed: ${errors.readText().trim()}" }
            } finally { if (process.isAlive) process.destroyForcibly() }
            if (mac) return@runInterruptible decodePdfWords(output.readText())
            output.resolveSibling("words.tsv").useLines { lines ->
                lines.drop(1).mapNotNull { line ->
                    val parts = line.split('\t', limit = 12)
                    if (parts.size < 12 || parts[0] != "5" || parts[11].isBlank()) return@mapNotNull null
                    val (x, y, w, h) = parts.subList(6, 10).map { it.toIntOrNull() ?: return@mapNotNull null }
                    fun ratio(value: Int, size: Int) = (value.toFloat() / size).coerceIn(0f, 1f)
                    PdfWord(parts[11].trim(), PdfRect(ratio(x, image.width), ratio(y, image.height),
                        ratio(x + w, image.width), ratio(y + h, image.height)), 0)
                }.mapIndexed { index, word -> word.copy(index = index) }.toList()
            }
        } finally { directory.deleteRecursively() }
    }
}

actual fun cropPdfImage(image: ImageBitmap, rect: PdfRect): ImageBitmap {
    val x = (rect.left * image.width).toInt().coerceIn(0, image.width - 1)
    val y = (rect.top * image.height).toInt().coerceIn(0, image.height - 1)
    val w = ((rect.right * image.width).toInt() - x).coerceIn(1, image.width - x)
    val h = ((rect.bottom * image.height).toInt() - y).coerceIn(1, image.height - y)
    return ImageBitmap(w, h).also { cropped ->
        Canvas(cropped).drawImageRect(image, srcOffset = IntOffset(x, y), srcSize = IntSize(w, h),
            dstSize = IntSize(w, h), paint = Paint())
    }
}

@Composable
actual fun rememberPdfPicker(onPicked: (path: String?) -> Unit): () -> Unit =
    rememberFilePicker(listOf(FileKind.PDF)) { onPicked(it?.path) }
