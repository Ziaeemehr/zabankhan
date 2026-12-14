package com.ziaee.zabankhan.content

import androidx.sqlite.SQLiteConnection
import com.ziaee.zabankhan.content.zstd.decompressZstd
import com.ziaee.zabankhan.pdf.AppFiles
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

internal data class AnkiPackage(val export: AnkiExport, val images: Map<String, ByteArray>)

private const val STUB_NOTE = "please update to the latest anki version"

internal fun selectAnkiCollection(entries: Map<String, ByteArray>): Pair<String, ByteArray> {
    val name = listOf("collection.anki21b", "collection.anki21", "collection.anki2")
        .firstOrNull(entries::containsKey) ?: error("Anki collection database not found")
    return name to requireNotNull(entries[name])
}

internal fun readAnkiPackage(bytes: ByteArray, nowMs: Long, cacheDirectory: String = AppFiles.cacheDir): AnkiPackage {
    val entries = ZipArchive.read(bytes)
    val (name, packedDatabase) = selectAnkiCollection(entries)
    val database = if (name == "collection.anki21b")
        decompressZstd(packedDatabase)
    else packedDatabase
    val export = readAnkiCollection(database, nowMs, cacheDirectory)
    val media = if (name == "collection.anki21b") emptyMap() else readLegacyMedia(entries)
    return AnkiPackage(export, media)
}

private fun readAnkiCollection(database: ByteArray, nowMs: Long, cacheDirectory: String): AnkiExport =
    withReadOnlySqlite(database, temporarySqlitePath(cacheDirectory, "anki-import")) { readAnkiCollection(it, nowMs) }

internal fun readAnkiCollection(db: SQLiteConnection, nowMs: Long): AnkiExport {
    db.prepare("PRAGMA trusted_schema = OFF").use { it.step() }
    val decks = readDeckNames(db)
    val cards = readCards(db, decks)
    val isStubCollection = cards.size == 1 && isAnkiUpdateStub(cards.single().front) &&
        scalarLong(db, "SELECT COUNT(*) FROM notes") == 1L
    require(!isStubCollection) {
        "This Anki export contains only an update notice. Export it with a current version of Anki."
    }
    val createdSeconds = scalarLong(db, "SELECT crt FROM col LIMIT 1")
    val todayDay = createdSeconds?.let { ((nowMs / 1000 - it) / 86_400).toInt() }
    return AnkiExport(todayDay, cards)
}

private fun readDeckNames(db: SQLiteConnection): Map<Long, String> {
    val hasDeckTable = db.prepare("SELECT 1 FROM sqlite_master WHERE type='table' AND name='decks'").use { it.step() }
    if (hasDeckTable) {
        return db.prepare("SELECT id, name FROM decks").use { statement ->
            buildMap {
                while (statement.step()) put(statement.getLong(0), statement.getText(1).replace("\u001f", "::"))
            }
        }
    }
    val json = db.prepare("SELECT decks FROM col LIMIT 1").use { statement ->
        if (statement.step()) statement.getText(0) else "{}"
    }
    return runCatching {
        Json.parseToJsonElement(json).jsonObject.mapNotNull { (id, value) ->
            val name = value.jsonObject["name"]?.jsonPrimitive?.content ?: return@mapNotNull null
            id.toLongOrNull()?.let { it to name }
        }.toMap()
    }.getOrDefault(emptyMap())
}

private fun readCards(db: SQLiteConnection, decks: Map<Long, String>): List<AnkiCard> =
    db.prepare("""SELECT c.did, c.type, c.ivl, c.due, c.reps, c.lapses, n.flds
        FROM cards c JOIN notes n ON n.id = c.nid ORDER BY c.id""").use { statement ->
        buildList {
            while (statement.step()) {
                val fields = statement.getText(6).split('\u001f')
                val front = fields.firstOrNull().orEmpty()
                val back = fields.drop(1).joinToString("<br>")
                add(AnkiCard(
                    deck = decks[statement.getLong(0)] ?: "Default",
                    front = front,
                    back = back,
                    type = statement.getLong(1).toInt(),
                    interval = statement.getLong(2).toInt(),
                    due = statement.getLong(3).toInt(),
                    reps = statement.getLong(4).toInt(),
                    lapses = statement.getLong(5).toInt(),
                ))
            }
        }
    }

private fun scalarLong(db: SQLiteConnection, query: String): Long? = db.prepare(query).use {
    if (it.step() && !it.isNull(0)) it.getLong(0) else null
}

private fun readLegacyMedia(entries: Map<String, ByteArray>): Map<String, ByteArray> = runCatching {
    val map = Json.parseToJsonElement(entries.getValue("media").decodeToString()).jsonObject
    map.mapNotNull { (number, value) ->
        val fileName = value.jsonPrimitive.content
        entries[number]?.let { fileName to it }
    }.toMap()
}.getOrDefault(emptyMap())

internal fun isAnkiUpdateStub(front: String): Boolean = front.contains(STUB_NOTE, ignoreCase = true)
