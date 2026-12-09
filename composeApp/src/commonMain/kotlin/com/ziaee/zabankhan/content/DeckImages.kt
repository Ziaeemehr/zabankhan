package com.ziaee.zabankhan.content

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okio.FileSystem
import okio.Path

private val deckImageFile = Regex("^[0-9a-f]{20}\\.webp$")

internal fun deckImagesDir(language: String): Path = okio.Path.Companion.run { "${com.ziaee.zabankhan.pdf.AppFiles.filesDir}/dataset_packs/$language/images".toPath() }

/** Parses a deck index.json, keeping only entries whose file name is a safe image name. */
internal fun parseDeckImageIndex(text: String): Map<String, String> = try {
    (Json.parseToJsonElement(text) as? JsonObject).orEmpty().mapNotNull { (word, v) ->
        (v as? JsonPrimitive)?.contentOrNull?.takeIf { deckImageFile.matches(it) }?.let { word to it }
    }.toMap()
} catch (_: Exception) { emptyMap() }

/** Extracts safe images plus merges index.json into [dir]/index.json; returns the number of images written. */
internal fun extractDeckImages(zip: ByteArray, dir: Path, fs: FileSystem = FileSystem.SYSTEM): Int {
    val entries = readStoredZip(zip)
    val images = entries.filter { deckImageFile.matches(it.first) }
    val index = entries.firstOrNull { it.first == "index.json" }?.let { parseDeckImageIndex(it.second.decodeToString()) }.orEmpty()
    fs.createDirectories(dir)
    images.forEach { (name, bytes) -> writeAtomic(fs, dir / name, bytes) }
    val merged = DeckImages.readIndex(dir, fs) + index.filterValues { v -> images.any { it.first == v } }
    writeAtomic(fs, dir / "index.json", Json.encodeToString(JsonObject.serializer(), JsonObject(merged.mapValues { JsonPrimitive(it.value) })).encodeToByteArray())
    DeckImages.cache.clear()
    return images.size
}

private fun writeAtomic(fs: FileSystem, target: Path, bytes: ByteArray) {
    val temp = target.parent!! / "${target.name}.tmp"
    try {
        fs.write(temp) { write(bytes) }
        fs.atomicMove(temp, target)
    } finally {
        fs.delete(temp)
    }
}

internal object DeckImages {
    internal val cache = HashMap<String, Map<String, String>>()

    internal fun readIndex(dir: Path, fs: FileSystem = FileSystem.SYSTEM): Map<String, String> {
        val file = dir / "index.json"
        return if (fs.exists(file)) parseDeckImageIndex(fs.read(file) { readUtf8() }) else emptyMap()
    }

    /** Bytes of the deck image for [word], or null. Blocking disk read: call off the main thread. */
    fun load(language: String, word: String): ByteArray? {
        val dir = deckImagesDir(language)
        val name = (cache[language] ?: readIndex(dir).also { cache[language] = it })[word] ?: return null
        return try { FileSystem.SYSTEM.read(dir / name) { readByteArray() } } catch (_: Exception) { null }
    }
}
