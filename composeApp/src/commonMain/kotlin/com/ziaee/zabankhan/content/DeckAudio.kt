package com.ziaee.zabankhan.content

import com.ziaee.zabankhan.pdf.AppFiles
import okio.ByteString.Companion.encodeUtf8
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath

private val deckClipFile = Regex("^[0-9a-f]{20}\\.mp3$")
private val whitespaceRun = Regex("[\u0009-\u000d\u001c-\u0020\u0085\u00a0\u1680\u2000-\u200a\u2028\u2029\u202f\u205f\u3000]+")

/** Must match the zabankhan-learn generator: sha1("Ana Florence\n" + normalized text), first 20 hex chars. */
internal fun deckClipName(text: String): String {
    val normalized = text.replace("→", ",").replace(whitespaceRun, " ").trim()
    return "${("Ana Florence\n" + normalized).encodeUtf8().sha1().hex().take(20)}.mp3"
}

private fun ByteArray.u16(at: Int) = (this[at].toInt() and 0xff) or ((this[at + 1].toInt() and 0xff) shl 8)
private fun ByteArray.u32(at: Int) = u16(at).toLong() or (u16(at + 2).toLong() shl 16)

/** Reads a ZIP_STORED archive (no compression) via its central directory; other entries are rejected. */
internal fun readStoredZip(zip: ByteArray): List<Pair<String, ByteArray>> {
    var eocd = zip.size - 22
    while (eocd >= 0 && zip.u32(eocd) != 0x06054b50L) eocd--
    require(eocd >= 0) { "Not a zip" }
    val count = zip.u16(eocd + 10)
    var at = zip.u32(eocd + 16).toInt()
    val out = ArrayList<Pair<String, ByteArray>>()
    repeat(count) {
        require(zip.u32(at) == 0x02014b50L) { "Bad central directory" }
        val method = zip.u16(at + 10)
        val size = zip.u32(at + 24).toInt()
        val nameLen = zip.u16(at + 28)
        val extraLen = zip.u16(at + 30)
        val commentLen = zip.u16(at + 32)
        val local = zip.u32(at + 42).toInt()
        val name = zip.decodeToString(at + 46, at + 46 + nameLen)
        require(method == 0) { "Compressed zip entry" }
        require(zip.u32(local) == 0x04034b50L) { "Bad local header" }
        val start = local + 30 + zip.u16(local + 26) + zip.u16(local + 28)
        require(start + size <= zip.size)
        out += name to zip.copyOfRange(start, start + size)
        at += 46 + nameLen + extraLen + commentLen
    }
    return out
}

/** Extracts safe clip names into [dir]; returns the number written. Each file is moved atomically from a temp file. */
internal fun extractDeckAudio(zip: ByteArray, dir: Path, fs: FileSystem = FileSystem.SYSTEM): Int {
    val entries = readStoredZip(zip).filter { deckClipFile.matches(it.first) }
    fs.createDirectories(dir)
    entries.forEach { (name, bytes) ->
        val temp = dir / "$name.tmp"
        try {
            fs.write(temp) { write(bytes) }
            fs.atomicMove(temp, dir / name)
        } finally {
            fs.delete(temp)
        }
    }
    return entries.size
}

internal fun deckAudioDir(language: String): Path = AppFiles.filesDir.toPath() / "dataset_packs" / language / "audio"

internal fun installedDeckClip(language: String, text: String): Path? {
    val directory = runCatching { deckAudioDir(language) }.getOrNull() ?: return null
    return (directory / deckClipName(text)).takeIf(FileSystem.SYSTEM::exists)
}
