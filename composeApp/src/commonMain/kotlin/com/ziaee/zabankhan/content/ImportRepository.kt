package com.ziaee.zabankhan.content

import androidx.room.immediateTransaction
import androidx.room.useWriterConnection
import com.ziaee.zabankhan.data.*
import com.ziaee.zabankhan.lang.*
import com.ziaee.zabankhan.images.encodeFlashcardImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first

/** The active learning language is authoritative; file metadata cannot override it. */
class ImportRepository(private val db: AppDatabase, private val spec: LanguageSpec, private val meaningLang: String) {
    init { require(spec in Languages.learnable) { "Not a learning language" } }
    suspend fun text(raw: String, fileName: String): Long {
        val parsed = parseFrontMatter(raw)
        val body = parsed.body.trim()
        require(body.isNotBlank()) { "No readable text" }
        return db.texts().insert(TextDocument(lang = spec.code, title = parsed.title ?: fileName.substringBeforeLast('.'), body = body, level = parsed.level))
    }
    suspend fun epub(bytes: ByteArray): Long = db.useWriterConnection { connection -> connection.immediateTransaction {
        val book = EpubReader.read(bytes)
        val folderId = db.texts().insertFolder(LibraryFolder(lang = spec.code, name = book.title))
        var first = 0L
        book.chapters.forEach { chapter ->
            val id = db.texts().insert(TextDocument(lang = spec.code, title = chapter.title, body = chapter.text, folderId = folderId, sourceName = book.title))
            if (first == 0L) first = id
        }
        first
    } }
    suspend fun csv(raw: String, fallbackDeck: String): WordImportResult = csv(parseCsvWords(raw), CsvImportTarget.DeckColumn(fallbackDeck))
    /** French Reader's CSV target chooser: deck column, existing deck, or a new deck name. */
    suspend fun csv(file: CsvWordFile, target: CsvImportTarget): WordImportResult = db.useWriterConnection { connection -> connection.immediateTransaction {
        val lists = db.vocab().observeLists(spec.code).first()
        val explicitId = (target as? CsvImportTarget.Deck)?.existingId
        val destinations = if (explicitId == null) lists.filter { it.parentSyncId == null }
            else listOf(requireNotNull(lists.firstOrNull { it.id == explicitId }))
        val nameById = destinations.associate { it.id to it.name.lowercase() }
        val keys = db.vocab().getAll(spec.code).mapNotNull { e -> nameById[e.listId]?.let { it to e.word.lowercase() } }.toSet()
        val ids = destinations.associate { it.name.lowercase() to it.id }.toMutableMap()
        val plan = planCsvImport(file, target, keys)
        val now = nowMs()
        for ((index, item) in plan.words.withIndex()) {
            val deckId = ids[item.deck.lowercase()] ?: db.vocab().insertList(VocabList(lang = spec.code, name = item.deck))
                .also { ids[item.deck.lowercase()] = it }
            db.vocab().insert(VocabEntry(lang = spec.code, meaningLang = meaningLang, word = item.word.word,
                meaning = item.word.meaning, sentence = item.word.sentence, listId = deckId,
                createdAtMs = now + index, nextReviewAtMs = now))
        }
        WordImportResult(plan.words.size, plan.skipped + file.malformedRows, plan.deckNames.count { name -> destinations.none { it.name.equals(name, ignoreCase = true) } })
    } }
    suspend fun anki(raw: String, keepProgress: Boolean): WordImportResult =
        importAnki(withContext(Dispatchers.IO) { parseAnkiExport(raw) }, keepProgress)

    suspend fun anki(bytes: ByteArray, keepProgress: Boolean): WordImportResult = withContext(Dispatchers.IO) {
        val pkg = readAnkiPackage(bytes, nowMs())
        importAnki(pkg.export, keepProgress, pkg.images)
    }

    private suspend fun importAnki(
        export: AnkiExport,
        keepProgress: Boolean,
        images: Map<String, ByteArray> = emptyMap(),
    ): WordImportResult = db.useWriterConnection { connection -> connection.immediateTransaction {
        val vocab = db.vocab()
        val lists = vocab.allLists().filter { it.lang == spec.code }
        val paths = existingAnkiDeckPaths(lists)
        val keys = vocab.getAll(spec.code).mapNotNull { entry ->
            paths[entry.listId]?.let { it to entry.word.lowercase() }
        }.toSet()
        val decks = lists.mapNotNull { deck -> paths[deck.id]?.let { it to deck } }.toMap().toMutableMap()
        val plan = planAnkiImport(export, keys, spec, meaningLang)
        var created = 0
        for (path in plan.newListNames) {
            val key = path.lowercase()
            if (key in decks) continue
            val parent = path.substringBeforeLast("::", "").takeIf(String::isNotEmpty)
            val deck = VocabList(lang = spec.code, name = path.substringAfterLast("::"),
                parentSyncId = parent?.let { decks.getValue(it.lowercase()).syncId })
            decks[key] = deck.copy(id = vocab.insertList(deck))
            created++
        }
        val encodedImages = mutableMapOf<String, String?>()
        val now = nowMs()
        for ((path, card, mapped) in plan.words) {
            val deck = decks.getValue(path.lowercase())
            val entry = buildVocabEntry(card, mapped, deck.id, keepProgress, export.todayDay, now, spec.code, meaningLang)
            val name = if (images.isEmpty()) null else firstAnkiImage(card.front + "<br>" + card.back)
            if (name != null && name !in encodedImages) {
                encodedImages[name] = images[name]?.takeIf { it.size <= 16 * 1024 * 1024 }?.let(::encodeFlashcardImage)
            }
            vocab.insert(entry.copy(imageBase64 = name?.let(encodedImages::get)))
        }
        WordImportResult(plan.words.size, plan.skipped, created)
    } }
}
data class WordImportResult(val imported: Int, val skipped: Int, val decks: Int = 0)

fun markdownToPlainText(markdown: String): String {
    val lines = markdown.lines()
    val output = mutableListOf<String>()
    val paragraph = mutableListOf<String>()
    fun flush() { if (paragraph.isNotEmpty()) { output += paragraph.joinToString(" "); paragraph.clear() } }
    for (line in lines) {
        val clean = line.trim()
        if (clean.isEmpty()) { flush(); continue }
        val heading = Regex("^#{1,6}\\s+(.*?)(?:\\s+#+)?$").matchEntire(clean)
        val value = heading?.groupValues?.get(1) ?: clean.replace(Regex("^[-*+]\\s+"), "")
        val plain = value.replace(Regex("!?\\[([^]]*)]\\([^)]+\\)"), "$1").replace(Regex("[*_`]+"), "")
        if (heading != null) { flush(); output += plain } else paragraph += plain
    }
    flush()
    return output.joinToString("\n\n")
}
