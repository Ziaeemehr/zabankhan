package com.ziaee.zabankhan.watch

import com.ziaee.zabankhan.learning.foldForSearch
import com.ziaee.zabankhan.lang.LanguageSpec
import com.ziaee.zabankhan.pdf.AppFiles
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*
import okio.ByteString.Companion.encodeUtf8
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath

/** One real-speech clip: [videoId] on YouTube, playing from [startMs] to [endMs] while [text] is said. */
data class PronunciationHit(val videoId: String, val channel: String, val startMs: Long, val endMs: Long, val text: String)

/**
 * Lowercase words separated by single spaces, without accents except [distinctAccents]; must match `norm_text` in
 * tools/video_pron/build_pack.py.
 */
internal fun normalizePronunciationText(text: String, distinctAccents: String = ""): String = buildString {
    val lowercase = text.lowercase()
    val composed = if ('ñ' in distinctAccents) lowercase.replace("n\u0303", "ñ") else lowercase
    // Russian: ё is spelled е as often as not, while й (also decomposed) is its own letter.
    val normalized = composed.replace("и\u0306", "й").replace('ё', 'е')
    for (raw in normalized) {
        for (c in if (raw in distinctAccents) raw.toString() else foldForSearch(raw.toString())) {
            if (c.isLetterOrDigit()) append(c) else if (isNotEmpty() && last() != ' ') append(' ')
        }
    }
}.trim()

internal class PronunciationMatch(val words: List<IntRange>, val extraWords: Int)

/**
 * Finds the words of [query] in [text] in order, ignoring case, punctuation and accents other than [distinctAccents]. One extra word may sit
 * between them ("j'ai hâte de le voir" for "j'ai hâte de voir"); only the query words are returned for highlighting.
 */
internal fun pronunciationMatch(text: String, query: String, distinctAccents: String = ""): PronunciationMatch? {
    val wanted = normalizePronunciationText(query, distinctAccents).split(' ').filter { it.isNotEmpty() }
    if (wanted.isEmpty()) return null
    val words = ArrayList<Pair<IntRange, String>>()
    var start = -1
    for (i in 0..text.length) {
        val inWord = i < text.length && (text[i].isLetterOrDigit() ||
            (start >= 0 && text[i].category == CharCategory.NON_SPACING_MARK))
        if (inWord && start < 0) start = i
        if (!inWord && start >= 0) { words += (start until i) to normalizePronunciationText(text.substring(start, i), distinctAccents); start = -1 }
    }
    var best: PronunciationMatch? = null
    for (i in words.indices) {
        if (words[i].second != wanted[0]) continue
        val found = arrayListOf(words[i].first)
        var at = i
        var extra = 0
        for (k in 1 until wanted.size) {
            if (words.getOrNull(at + 1)?.second == wanted[k]) at++
            else if (extra == 0 && words.getOrNull(at + 2)?.second == wanted[k]) { extra = 1; at += 2 }
            else break
            found += words[at].first
        }
        if (found.size == wanted.size && (best == null || extra < best.extraWords)) best = PronunciationMatch(found, extra)
        if (best?.extraWords == 0) break
    }
    return best
}

/** FNV-1a 32-bit over UTF-8 modulo [shardCount], two hex digits; must match `shard_of` in build_pack.py. */
internal fun pronunciationShardKey(word: String, shardCount: Int = 256): String {
    var hash = 0x811C9DC5L
    for (b in word.encodeToByteArray()) hash = ((hash xor (b.toLong() and 0xFF)) * 0x01000193L) and 0xFFFFFFFFL
    return (hash % shardCount).toString(16).padStart(2, '0')
}

/** The longest word is the rarest in practice, so its shard holds the fewest irrelevant cues. Words of one letter are not indexed. */
internal fun pronunciationLookupWord(normalizedQuery: String): String? =
    normalizedQuery.split(' ').filter { it.length > 1 }.maxByOrNull { it.length }

internal class PronunciationIndex(val videos: List<Pair<String, String>>, val shardHashes: Map<String, String>, val shardCount: Int, val phrasesHash: String? = null)

internal fun parsePronunciationIndex(raw: String, lang: LanguageSpec): PronunciationIndex {
    val root = Json.parseToJsonElement(raw).jsonObject
    require(root["lang"]?.jsonPrimitive?.content == lang.code)
    return PronunciationIndex(
        videos = root.getValue("videos").jsonArray.map { it.jsonArray[0].jsonPrimitive.content to it.jsonArray[1].jsonPrimitive.content },
        shardHashes = root.getValue("shards").jsonObject.mapValues { it.value.jsonPrimitive.content },
        shardCount = root.getValue("shard_count").jsonPrimitive.int,
        phrasesHash = root["phrases"]?.jsonPrimitive?.content,
    )
}

/** Cues of [word] in [shardRaw] whose whole text contains [normalizedQuery] as complete words. */
internal fun pronunciationHits(shardRaw: String, index: PronunciationIndex, normalizedQuery: String, word: String, distinctAccents: String = ""): List<PronunciationHit> {
    val rows = Json.parseToJsonElement(shardRaw).jsonObject[word]?.jsonArray ?: return emptyList()
    return rows.mapNotNull { row ->
        val cue = row.jsonArray
        val text = cue[3].jsonPrimitive.content
        if (pronunciationMatch(text, normalizedQuery, distinctAccents) != null) {
            val (videoId, channel) = index.videos.getOrNull(cue[0].jsonPrimitive.int) ?: return@mapNotNull null
            PronunciationHit(videoId, channel, cue[1].jsonPrimitive.long, cue[2].jsonPrimitive.long, text)
        } else null
    }
}

/** Finds real-speech clips for a word or phrase, downloading only the one small shard of its longest word. */
class VideoPronunciationRepository(
    private val http: HttpClient,
    private val root: Path = "${AppFiles.filesDir}/video-pronunciation".toPath(),
    private val fs: FileSystem = FileSystem.SYSTEM,
    private val baseUrl: (LanguageSpec) -> String = { "${it.learnBase}video-pronunciation" },
) {
    private val mutex = Mutex()
    private val indexes = mutableMapOf<String, PronunciationIndex>()

    /** Throws when the index or shard cannot be fetched and is not cached; an empty list means the phrase is not in the index. */
    suspend fun search(lang: LanguageSpec, query: String): List<PronunciationHit> {
        val normalized = normalizePronunciationText(query, lang.distinctAccents)
        val word = pronunciationLookupWord(normalized) ?: return emptyList()
        return mutex.withLock {
            val index = index(lang)
            val key = pronunciationShardKey(word, index.shardCount)
            val expected = index.shardHashes[key] ?: return@withLock emptyList()
            pronunciationHits(shard(lang, key, expected), index, normalized, word, lang.distinctAccents)
        }
    }

    /** The list of common phrases that have clips, or null when the pack has none. Downloaded once, then only when republished. */
    suspend fun phrases(lang: LanguageSpec): PronunciationPhrases? = mutex.withLock {
        val expected = index(lang).phrasesHash ?: return@withLock null
        val path = root / lang.code / "phrases.json"
        val raw = read(path)?.takeIf { it.encodeUtf8().sha256().hex() == expected } ?: fetch(lang, "phrases.json").also {
            check(it.encodeUtf8().sha256().hex() == expected) { "Video pronunciation phrase list failed its checksum" }
            write(path, it)
        }
        PronunciationPhrases(Json.parseToJsonElement(raw).jsonArray.mapIndexed { rank, phrase -> phrase.jsonPrimitive.content to rank }.toMap())
    }

    suspend fun delete(lang: LanguageSpec) = mutex.withLock {
        indexes -= lang.code
        fs.deleteRecursively(root / lang.code, mustExist = false)
    }

    private suspend fun index(lang: LanguageSpec): PronunciationIndex {
        indexes[lang.code]?.let { return it }
        val path = root / lang.code / "index.json"
        val fresh = runCatching { fetch(lang, "index.json").also { parsePronunciationIndex(it, lang) } }
        fresh.getOrNull()?.let { write(path, it) }
        val raw = fresh.getOrNull() ?: read(path) ?: throw fresh.exceptionOrNull()!!
        return parsePronunciationIndex(raw, lang).also { indexes[lang.code] = it }
    }

    /** A cached shard is used only while its sha256 still matches the index, so a republished shard is refetched. */
    private suspend fun shard(lang: LanguageSpec, key: String, sha256: String): String {
        val path = root / lang.code / "$key.json"
        read(path)?.takeIf { it.encodeUtf8().sha256().hex() == sha256 }?.let { return it }
        val raw = fetch(lang, "shards/$key.json")
        check(raw.encodeUtf8().sha256().hex() == sha256) { "Video pronunciation shard $key failed its checksum" }
        write(path, raw)
        return raw
    }

    private suspend fun fetch(lang: LanguageSpec, name: String): String {
        val response = http.get("${baseUrl(lang)}/${lang.code}/$name")
        check(response.status.value in 200..299) { "Video pronunciation HTTP ${response.status.value}" }
        return response.bodyAsText()
    }

    private fun read(path: Path): String? = if (fs.exists(path)) fs.read(path) { readUtf8() } else null
    private fun write(path: Path, raw: String) {
        fs.createDirectories(requireNotNull(path.parent))
        val tmp = path.parent!! / "${path.name}.tmp"
        fs.write(tmp) { writeUtf8(raw) }
        fs.atomicMove(tmp, path)
    }
}
