package com.ziaee.zabankhan.dictionary

import com.ziaee.zabankhan.lang.LanguageSpec
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.lang.Script
import com.ziaee.zabankhan.lang.LemmaLexicon
import com.ziaee.zabankhan.lang.normalizeForMatch
import com.ziaee.zabankhan.datapack.LanguageDataPacks
import com.ziaee.zabankhan.pdf.AppFiles
import com.ziaee.zabankhan.resources.Res
import com.ziaee.zabankhan.translate.ExampleSource
import com.ziaee.zabankhan.translate.ExampleTranslation
import com.ziaee.zabankhan.translate.TranslationRepository
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath

private val dictionaryWhitespace = Regex("\\s+")

private val accents = buildMap<Char, Char> {
    listOf("àáâãäåāăąǎ" to 'a', "çćĉċč" to 'c', "ď" to 'd', "èéêëēĕėęě" to 'e',
        "ĝğġģ" to 'g', "ĥ" to 'h', "ìíîïĩīĭįǐ" to 'i', "ĵ" to 'j', "ķ" to 'k',
        "ĺļľ" to 'l', "ñńņň" to 'n', "òóôõöōŏőǒ" to 'o', "ŕŗř" to 'r',
        "śŝşš" to 's', "ţť" to 't', "ùúûüũūŭůűųǔ" to 'u', "ŵẁẃẅ" to 'w',
        "ýÿŷ" to 'y', "źżž" to 'z', "ё" to 'е').forEach { (letters, plain) -> letters.forEach { put(it, plain) } }
}

// Keep ß in v2 keys. The German pack handles ss and ae/oe/ue spellings with redirects.
fun normalizeDictionaryQuery(value: String): String = buildString {
    value.lowercase().forEach { c ->
        // Decomposed й is a letter of its own, not an accented и.
        if (c == '\u0306' && lastOrNull() == 'и') set(lastIndex, 'й')
        else if (c.category != CharCategory.NON_SPACING_MARK && c.category != CharCategory.COMBINING_SPACING_MARK &&
            c.category != CharCategory.ENCLOSING_MARK) append(accents[c] ?: if (c == '’') '\'' else c)
    }
}.trim().split(dictionaryWhitespace).filter(String::isNotEmpty).joinToString(" ")

/** Exact query first, followed by headword candidates with known leading articles removed. */
fun dictionaryLookupCandidates(value: String, lang: LanguageSpec): List<String> =
    dictionarySpellings(value, lang).map(::normalizeDictionaryQuery).distinct()

private fun dictionarySpelling(value: String): String =
    value.replace('’', '\'').trim().split(dictionaryWhitespace).joinToString(" ")

private fun dictionarySpellings(value: String, lang: LanguageSpec): List<String> {
    val trimmed = value.trim { it.isWhitespace() || it in lang.dictionaryIgnoredPunctuation }
    // Stress marks are a reading aid; headwords are spelled without them.
    val unquoted = if (lang.script == Script.CYRILLIC) trimmed.replace("\u0301", "") else trimmed
    var rest = dictionarySpelling(if (lang.code == Languages.GERMAN.code) unquoted else unquoted.lowercase())
    if (rest.isEmpty()) return emptyList()
    val candidates = mutableListOf(rest)
    val articles = lang.dictionaryLeadingArticles.map(::normalizeDictionaryQuery).sortedByDescending { it.length }
    while (rest.isNotEmpty()) {
        val normalized = normalizeDictionaryQuery(rest)
        val article = articles.firstOrNull { token ->
            if (token.endsWith("'")) normalized.startsWith(token)
            else normalized.startsWith("$token ")
        } ?: break
        rest = rest.substringAfter(if (article.endsWith("'")) '\'' else ' ').trim()
        if (rest.isNotEmpty()) candidates += rest
    }
    return candidates
}

// Shard file names stay a-z; must match shard_key in the dictionary builder.
private val cyrillicShardLetters: Map<Char, Char> =
    "абвгдежзийклмнопрстуфхцчшщъыьэюя".toList().zip("abvgdejziyklmnoprstufhcqww_y_eua".toList()).toMap()

fun dictionaryShardKey(word: String, split: Set<String> = emptySet()): String =
    dictionaryShardKey(word, split::contains)

private fun dictionaryShardKey(word: String, shouldSplit: (String) -> Boolean): String {
    val first = normalizeDictionaryQuery(word).substringBefore(' ')
    var width = 2
    fun key(size: Int) = first.take(size).map { if (it in 'a'..'z') it else cyrillicShardLetters[it] ?: '_' }.joinToString("").padEnd(size, '_')
    var result = key(width)
    while (shouldSplit(result)) { width += 1; result = key(width) }
    return result
}

// Compare significant accents within the shared accent-folded v2 shards.
private fun matchDictionarySpelling(
    value: String, query: String, lang: LanguageSpec, prefix: Boolean = false,
): Boolean {
    if (lang.matchDistinctAccents.isEmpty()) return true
    val normalized = normalizeForMatch(dictionarySpelling(value), lang)
    return if (prefix) normalized.startsWith(query) else normalized == query
}

private fun dictionaryWords(value: String): List<String> = normalizeDictionaryQuery(value)
    .map { if (it.isLetterOrDigit() || it in "'_-" ) it else ' ' }.joinToString("")
    .split(' ').filter { it.any(Char::isLetterOrDigit) }

fun dictionaryIdiomMatches(expression: String, query: String): Boolean = orderedIdiomMatch(dictionaryWords(expression), dictionaryWords(query))
private fun orderedIdiomMatch(needle: List<String>, query: List<String>): Boolean {
    if (needle.size < 2) return false
    var next = 0
    for (word in query) if (word == needle[next] && ++next == needle.size) return true
    return false
}

data class Example(val text: String, val en: String, val fa: String)
data class MonolingualSense(val definition: String, val tags: List<String>, val example: String = "")
data class MonolingualEntry(val word: String, val pos: String, val gender: String, val senses: List<MonolingualSense>)
data class LearnerSense(val definition: String, val example: String = "", val register: String = "", val synonyms: List<String> = emptyList(), val antonyms: List<String> = emptyList())
data class LearnerPhrase(val phrase: String, val definition: String)
data class LearnerEntry(val word: String, val pos: String, val senses: List<LearnerSense>, val more: List<String>, val phrases: List<LearnerPhrase>, val pattern: String, val note: String, val family: List<String>)
data class Sense(val en: String, val fa: String, val tags: List<String>, val examples: List<Example>, val synonyms: List<String>, val antonyms: List<String> = emptyList())
data class DictionaryHeadword(val word: String, val pos: String)
private fun List<MonolingualEntry>.missingHeadwords(bilingual: List<Entry>): List<Entry> {
    val existing = bilingual.map { DictionaryHeadword(it.word, it.pos) }.toSet()
    return groupBy { DictionaryHeadword(it.word, it.pos) }.filterKeys { it !in existing }
        .values.mapIndexed { index, definitions ->
            val headword = definitions.first()
            // Pack IDs are positive. These IDs are local to a result and never saved.
            Entry(-1L - index, headword.word, headword.pos, 0, "", headword.gender, "",
                emptyList(), emptyMap(), emptyList(), emptyList(),
                monolingualDefinitions = definitions.flatMap { it.senses }.distinct())
        }
}
data class Entry(
    val id: Long, val word: String, val pos: String, val freq: Int, val ipa: String, val gender: String,
    val audio: String, val senses: List<Sense>, val forms: Map<String, List<String>>,
    val expressions: List<String>, val moreExamples: List<String>, val monolingualDefinitions: List<MonolingualSense> = emptyList(),
    val learner: LearnerEntry? = null,
    val wordFamily: List<DictionaryHeadword> = emptyList(),
    /** Prefix-negation partner (compréhensible ↔ incompréhensible); [negative] is true when this entry is the negated form. */
    val opposite: DictionaryHeadword? = null,
    val negative: Boolean = false,
    /** English packs: UK IPA and plain family words (no part of speech). */
    val ipaUk: String = "",
    val familyWords: List<String> = emptyList(),
) {
    val rank: Int get() = if (freq > 0) 6 - freq else Int.MAX_VALUE
    val en: List<String> get() = senses.map { it.en }.filter(String::isNotBlank)
    val persian: List<String> get() = senses.map { it.fa }.filter(String::isNotBlank)
    val formLabels: List<String> get() = forms.flatMap { (name, values) -> values.map { "$name: $it" } }
    val example: String? get() = senses.flatMap { it.examples }.firstOrNull()?.let { listOf(it.text, it.en, it.fa).filter(String::isNotBlank).joinToString("\t") }
}
internal fun Entry.wordFamilyMeaning(target: String, lang: LanguageSpec): String = when (target) {
    lang.code -> learner?.senses?.firstOrNull { it.definition.isNotBlank() }?.definition
        ?: monolingualDefinitions.firstOrNull { it.definition.isNotBlank() }?.definition.orEmpty()
    Languages.PERSIAN.code -> senses.firstOrNull { it.fa.isNotBlank() }?.fa.orEmpty()
    Languages.ENGLISH.code -> senses.firstOrNull { it.en.isNotBlank() }?.en.orEmpty()
    else -> ""
}

typealias OwnDictionaryEntry = Entry
data class DictionaryRedirect(val form: String, val lemma: String, val pos: String, val labels: List<String>, val entryId: Long)
data class DictionaryLookup(val query: String, val entries: List<Entry>, val via: List<DictionaryRedirect>, val idioms: List<Entry>)
data class SenseMeaning(val text: String, val translation: ExampleTranslation? = null)
data class DictionaryMeaning(val entry: Entry, val meanings: List<String>, val machineTranslated: Boolean = false, val translations: List<ExampleTranslation> = emptyList())
data class DictionaryDownload(val completed: Int, val total: Int, val bytes: Long) { val complete get() = total > 0 && completed == total }

data class DictionaryIndex(
    val lang: String, val format: Int, val version: JsonElement, val entries: Int, val persian: Int,
    val shards: List<String>, val split: Map<String, JsonElement>, val audio_prefixes: List<String>,
    val reverse: Map<String, List<String>> = emptyMap(),
) {
    internal val shardKeys = shards.toSet()
    internal val splitChildren = split.keys.associateWith { parent -> shards.filter { it.startsWith(parent) } }
    internal val downloadKeys = (shards + reverse.values.flatten()).distinct()
}
data class DictionaryShard(val entries: List<Entry>, val redirects: Map<String, List<DictionaryRedirect>>, val targets: Map<String, Pair<String, String>>, val formLabels: List<String>) {
    internal val headwords = DictionaryPrefixIndex(entries) { normalizeDictionaryQuery(it.word) }
    internal val redirectForms = DictionaryPrefixIndex(redirects.entries) { normalizeDictionaryQuery(it.key) }
    internal val entriesById = entries.groupBy(Entry::id)
    internal fun redirectsFor(query: String): List<DictionaryRedirect> = redirectForms.exact(query).flatMap { it.value }
}

private fun List<DictionaryRedirect>.preferSpelling(spelling: String, preferCase: Boolean): List<DictionaryRedirect> {
    val matches = filter { dictionarySpelling(it.form).lowercase() == spelling.lowercase() }.ifEmpty { this }
    return if (preferCase) matches.sortedByDescending { dictionarySpelling(it.form) == spelling } else matches
}

private fun headwordSpellingOrder(spellings: List<String>, preferCase: Boolean): Comparator<Entry> {
    val folded = spellings.map { it.lowercase() }.toSet()
    return compareByDescending<Entry> {
        val spelling = dictionarySpelling(it.word)
        when {
            preferCase && spelling in spellings -> 2
            spelling.lowercase() in folded -> 1
            else -> 0
        }
    }
}

/** German only: a folded headword (Ware for "wäre") must not outrank the form that was typed (sein). */
private fun List<Entry>.typedSpellingsFirst(spellings: List<String>, redirects: List<DictionaryRedirect>): List<Entry> {
    val folded = spellings.map { it.lowercase() }.toSet()
    val typedForms = redirects.filter { dictionarySpelling(it.form).lowercase() in folded }.map { it.entryId }.toSet()
    return sortedByDescending { dictionarySpelling(it.word).lowercase() in folded || it.id in typedForms }
}

private fun List<MonolingualEntry>.excludeOtherSpellings(
    allRedirects: List<DictionaryRedirect>, chosenRedirects: List<DictionaryRedirect>,
): List<MonolingualEntry> {
    val otherLemmas = allRedirects.map { it.lemma }.toSet() - chosenRedirects.map { it.lemma }.toSet()
    return filterNot { it.word in otherLemmas }
}

private fun DictionaryIndex.prefixShardKeys(query: String): List<String> {
    val firstWordLength = query.substringBefore(' ').length
    val key = dictionaryShardKey(query) { it.length < firstWordLength && it in split }
    return splitChildren[key] ?: listOf(key)
}

private fun JsonElement?.stringOrEmpty() = (this as? JsonPrimitive)?.contentOrNull.orEmpty()
private fun JsonElement?.intOrZero() = (this as? JsonPrimitive)?.intOrNull ?: 0
private fun JsonElement.longOrZero() = (this as? JsonPrimitive)?.longOrNull ?: 0L
private fun JsonElement?.stringList(): List<String> = (this as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
private fun JsonArray.at(index: Int): JsonElement = getOrNull(index) ?: JsonNull
private fun JsonElement.asStringList(): List<String> = when (this) {
    is JsonPrimitive -> contentOrNull?.let(::listOf).orEmpty()
    is JsonArray -> mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
    else -> emptyList()
}

fun decodeDictionaryEntry(element: JsonElement, audioPrefixes: List<String> = emptyList()): Entry {
    val row = element as? JsonArray ?: JsonArray(emptyList())
    val audioRaw = row.at(6)
    val audio = when (audioRaw) {
        is JsonArray -> audioPrefixes.getOrNull(audioRaw.getOrNull(0)?.intOrZero() ?: 0).orEmpty() + audioRaw.getOrNull(1).stringOrEmpty()
        is JsonPrimitive -> audioRaw.contentOrNull.orEmpty()
        else -> ""
    }
    val senses = (row.at(7) as? JsonArray).orEmpty().mapNotNull { senseRaw ->
        val s = senseRaw as? JsonArray ?: return@mapNotNull null
        val examples = (s.getOrNull(4) as? JsonArray).orEmpty().mapNotNull { exampleRaw ->
            val e = exampleRaw as? JsonArray ?: return@mapNotNull null
            Example(e.at(0).stringOrEmpty(), e.at(1).stringOrEmpty(), e.at(2).stringOrEmpty())
        }
        Sense(s.at(0).stringOrEmpty(), s.at(1).stringOrEmpty(), s.at(2).stringList(), examples, s.at(3).stringList(), s.at(5).stringList())
    }
    // Pack stores long tense names; the UI keys on short codes.
    val forms = (row.at(8) as? JsonObject).orEmpty().entries.associate { (key, value) ->
        // The Italian pack writes "both" for verbs that take either helper verb.
        (FORM_KEY_CODES[key] ?: key) to value.asStringList().flatMap { if (key == "auxiliary" && it == "both") listOf("avere", "essere") else listOf(it) }
    }
    // English wire shape: slot 11 is family words (strings) and slot 12 the UK IPA string.
    val english = (row.at(12) as? JsonPrimitive)?.isString == true
    val monolingual = (row.at(11) as? JsonArray).takeIf { !english }.orEmpty().mapNotNull { raw ->
        when (raw) {
            is JsonPrimitive -> raw.contentOrNull?.takeIf(String::isNotBlank)?.let { MonolingualSense(it, emptyList()) }
            is JsonObject -> raw["definition"].stringOrEmpty().takeIf(String::isNotBlank)?.let {
                MonolingualSense(it, raw["tags"].stringList(), raw["example"].stringOrEmpty())
            }
            else -> null
        }
    }
    val family = (row.at(12) as? JsonArray).orEmpty().mapNotNull { raw ->
        val pair = raw as? JsonArray ?: return@mapNotNull null
        val word = pair.at(0).stringOrEmpty()
        val pos = pair.at(1).stringOrEmpty()
        if (word.isBlank() || pos.isBlank()) null else DictionaryHeadword(word, pos)
    }
    return Entry(row.at(0).longOrZero(), row.at(1).stringOrEmpty(), row.at(2).stringOrEmpty(), row.at(3).intOrZero(),
        row.at(4).stringOrEmpty(), row.at(5).stringOrEmpty(), audio, senses, forms, row.at(9).stringList(), row.at(10).stringList(), monolingual, wordFamily = family,
        ipaUk = if (english) row.at(12).stringOrEmpty() else "", familyWords = if (english) row.at(11).stringList() else emptyList())
}

fun decodeDictionaryShard(element: JsonElement, audioPrefixes: List<String> = emptyList()): DictionaryShard {
    val root = element as? JsonObject ?: JsonObject(emptyMap())
    val labels = root["form_labels"].stringList()
    val targets = (root["targets"] as? JsonObject).orEmpty().mapNotNull { (id, target) ->
        val pair = target as? JsonArray ?: return@mapNotNull null
        id to (pair.at(0).stringOrEmpty() to pair.at(1).stringOrEmpty())
    }.toMap()
    val redirects = (root["redirects"] as? JsonObject).orEmpty().mapValues { (form, list) ->
        (list as? JsonArray).orEmpty().mapNotNull { raw ->
            val r = raw as? JsonArray ?: return@mapNotNull null
            val id = r.at(0).longOrZero()
            val target = targets[id.toString()] ?: return@mapNotNull null
            val labelCodes = labels.getOrNull(r.at(1).intOrZero())?.split(';')?.filter(String::isNotBlank).orEmpty()
            DictionaryRedirect(form, target.first, target.second, labelCodes, id)
        }
    }
    val entries = (root["entries"] as? JsonArray).orEmpty().map { decodeDictionaryEntry(it, audioPrefixes) }
    return DictionaryShard(entries, redirects, targets, labels)
}

fun decodeMonolingualShard(element: JsonElement): List<MonolingualEntry> =
    (element.jsonObject["entries"] as? JsonArray).orEmpty().mapNotNull { raw ->
        val row = raw as? JsonObject ?: return@mapNotNull null
        val senses = (row["senses"] as? JsonArray).orEmpty().mapNotNull { value ->
            val sense = value as? JsonObject ?: return@mapNotNull null
            val definition = sense["definition"].stringOrEmpty()
            if (definition.isBlank()) null else MonolingualSense(definition, sense["tags"].stringList(), sense["example"].stringOrEmpty())
        }
        if (senses.isEmpty()) null else MonolingualEntry(row["word"].stringOrEmpty(), row["pos"].stringOrEmpty(), row["gender"].stringOrEmpty(), senses)
    }

fun decodeLearnerShard(element: JsonElement): List<LearnerEntry> =
    ((element as? JsonObject)?.get("entries") as? JsonArray).orEmpty().mapNotNull { raw ->
        val row = raw as? JsonObject ?: return@mapNotNull null
        val senses = (row["senses"] as? JsonArray).orEmpty().mapNotNull { value ->
            val sense = value as? JsonObject ?: return@mapNotNull null
            val definition = sense["d"].stringOrEmpty()
            if (definition.isBlank()) null else LearnerSense(definition, sense["ex"].stringOrEmpty(), sense["reg"].stringOrEmpty(), sense["syn"].stringList(), sense["ant"].stringList())
        }
        if (senses.isEmpty()) null else LearnerEntry(row["word"].stringOrEmpty(), row["pos"].stringOrEmpty(), senses,
            row["more"].stringList(), (row["phrases"] as? JsonArray).orEmpty().mapNotNull { phrase ->
                val p = phrase as? JsonObject ?: return@mapNotNull null
                LearnerPhrase(p["p"].stringOrEmpty(), p["d"].stringOrEmpty())
            }, row["pattern"].stringOrEmpty(), row["note"].stringOrEmpty(), row["family"].stringList())
    }

fun lookupMonolingualDefinitions(word: String, lexicon: LemmaLexicon, entries: List<MonolingualEntry>, lang: LanguageSpec): List<MonolingualEntry> {
    val normalized = normalizeForMatch(word, lang)
    val lemmas = lexicon.lemmas(normalized).map { normalizeForMatch(it, lang) }.toSet() + normalized
    return entries.filter { normalizeForMatch(it.word, lang) in lemmas }
}

fun resolveDictionaryRedirects(shard: DictionaryShard, lemmaShard: DictionaryShard?): List<Entry> = shard.redirects.values.flatten().mapNotNull { redirect ->
    lemmaShard?.entries?.firstOrNull { it.id == redirect.entryId && it.word == redirect.lemma && it.pos == redirect.pos }
}.distinctBy { it.id }

fun formLabelTokens(code: String): List<List<String>> = code.split(';').filter(String::isNotBlank).map { analysis ->
    analysis.split('.').flatMap { part ->
        if (part.contains(',')) {
            val bits = part.split(',')
            listOf(bits.first()) + bits.drop(1)
        } else listOf(part)
    }
}
private val FORM_KEY_CODES = mapOf(
    "present" to "pres", "imperfect" to "impf", "future" to "fut", "conditional" to "cond", "subjunctive" to "subj",
    "past_participle" to "pp", "present_participle" to "ppr", "infinitive" to "inf", "auxiliary" to "aux",
)
private val formNames = mapOf("ind" to "indicative", "subj" to "subjunctive", "cond" to "conditional", "imp" to "imperative",
    "pres" to "present", "impf" to "imperfect", "fut" to "future", "past" to "past", "pp" to "past participle", "ppr" to "present participle", "inf" to "infinitive",
    "1s" to "1st singular", "2s" to "2nd singular", "3s" to "3rd singular", "1p" to "1st plural", "2p" to "2nd plural", "3p" to "3rd plural",
    "1" to "1st person", "2" to "2nd person", "3" to "3rd person", "m" to "masculine", "f" to "feminine", "sg" to "singular", "pl" to "plural", "refl" to "reflexive", "form" to "form")
fun formLabelText(code: String, nameOf: (String) -> String = { formNames[it] ?: it }): String = formLabelTokens(code).joinToString("; ") { it.joinToString(" ") { token -> nameOf(token) } }

class OwnDictionary(private val http: HttpClient, @Suppress("UNUSED_PARAMETER") cache: com.ziaee.zabankhan.translate.KeyValueCache,
    private val root: Path = "${AppFiles.filesDir}/own-dictionary".toPath(), private val fs: FileSystem = FileSystem.SYSTEM,
    /** Reads a file (path relative to the dictionary root) from the sibling dictionary app, or null. */
    private val readPeer: suspend (String) -> String? = { null },
    private val readNegationLinks: suspend (LanguageSpec) -> String = {
        Res.readBytes("files/${it.code}/lexicon/dictionary_negation_links.tsv").decodeToString()
    },
    private val readFamilyExclusions: suspend (LanguageSpec) -> String = {
        Res.readBytes("files/${it.code}/lexicon/dictionary_family_exclusions.tsv").decodeToString()
    },
    private val loadLemmas: suspend (LanguageSpec) -> LemmaLexicon? = { LanguageDataPacks.load(it.code)?.lemmas },
    private val readAdverbLinks: suspend (LanguageSpec) -> String = {
        Res.readBytes("files/${it.code}/lexicon/dictionary_adverb_links.tsv").decodeToString()
    },
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()
    private val indexes = DictionaryLru<Path, DictionaryIndex>(8)
    private val forwardShards = DictionaryLru<Path, DictionaryShard>(12)
    private val reverseShards = DictionaryLru<Path, List<ReverseDictionaryRow>>(4)
    private val definitionIndexes = DictionaryLru<Path, List<String>>(8)
    private val monolingualShards = DictionaryLru<Path, List<Pair<String, MonolingualEntry>>>(8)
    private val learnerShards = DictionaryLru<Path, List<Pair<String, LearnerEntry>>>(8)
    private val checkedBilingualIndexes = mutableSetOf<String>()
    private val checkedReverseIndexes = mutableSetOf<String>()
    private val reverseShardName = Regex("reverse-[a-z]+-(?:[0-9a-f]{4}){1,2}")
    private val adverbLinks = mutableMapOf<String, Map<DictionaryHeadword, List<DictionaryHeadword>>>()
    private val negationLinks = mutableMapOf<String, Map<DictionaryHeadword, Pair<DictionaryHeadword, Boolean>>>()
    private val familyExclusions = mutableMapOf<String, Map<DictionaryHeadword, Set<DictionaryHeadword>>>()

    private suspend fun bundledFamilyExclusions(lang: LanguageSpec): Map<DictionaryHeadword, Set<DictionaryHeadword>> {
        if (!lang.hasBundledDictionaryLinks) return emptyMap()
        familyExclusions[lang.code]?.let { return it }
        val raw = try {
            readFamilyExclusions(lang)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return emptyMap()
        }
        val exclusions = mutableMapOf<DictionaryHeadword, MutableSet<DictionaryHeadword>>()
        raw.lineSequence().filterNot { it.startsWith('#') }.forEach { line ->
            val parts = line.split('\t')
            if (parts.size == 4 && parts.none(String::isBlank)) {
                val (word, pos, relative, relativePos) = parts
                val a = DictionaryHeadword(word, pos)
                val b = DictionaryHeadword(relative, relativePos)
                exclusions.getOrPut(a) { mutableSetOf() }.add(b)
                exclusions.getOrPut(b) { mutableSetOf() }.add(a)
            }
        }
        familyExclusions[lang.code] = exclusions
        return exclusions
    }

    private suspend fun bundledAdverbLinks(lang: LanguageSpec): Map<DictionaryHeadword, List<DictionaryHeadword>> {
        if (!lang.hasBundledDictionaryLinks) return emptyMap()
        adverbLinks[lang.code]?.let { return it }
        val raw = try {
            readAdverbLinks(lang)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return emptyMap()
        }
        val links = mutableMapOf<DictionaryHeadword, MutableList<DictionaryHeadword>>()
        raw.lineSequence().filterNot { it.startsWith('#') }.forEach { line ->
            val parts = line.split('\t')
            if (parts.size == 3) {
                val (word, pos, adverb) = parts
                val base = DictionaryHeadword(word, pos)
                val derived = DictionaryHeadword(adverb, "adverb")
                links.getOrPut(base) { mutableListOf() }.add(derived)
                links.getOrPut(derived) { mutableListOf() }.add(base)
            }
        }
        adverbLinks[lang.code] = links
        return links
    }
    /** headword -> (opposite, headword is the negated form), both directions. */
    private suspend fun bundledNegationLinks(lang: LanguageSpec): Map<DictionaryHeadword, Pair<DictionaryHeadword, Boolean>> {
        if (!lang.hasBundledDictionaryLinks) return emptyMap()
        negationLinks[lang.code]?.let { return it }
        val raw = try {
            readNegationLinks(lang)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return emptyMap()
        }
        val links = mutableMapOf<DictionaryHeadword, Pair<DictionaryHeadword, Boolean>>()
        raw.lineSequence().filterNot { it.startsWith('#') }.forEach { line ->
            val parts = line.split('\t')
            if (parts.size == 3) {
                val (word, pos, negated) = parts
                val base = DictionaryHeadword(word, pos)
                val negative = DictionaryHeadword(negated, pos)
                // First pair wins, so a word never shows two opposites.
                if (base !in links && negative !in links) {
                    links[base] = negative to false
                    links[negative] = base to true
                }
            }
        }
        negationLinks[lang.code] = links
        return links
    }
    private fun Entry.withOpposite(links: Map<DictionaryHeadword, Pair<DictionaryHeadword, Boolean>>): Entry =
        links[DictionaryHeadword(word, pos)]?.let { (other, isNegative) -> copy(opposite = other, negative = isNegative) } ?: this
    private fun directory(lang: LanguageSpec) = root / lang.code / "v2"
    private fun packDirectory(lang: LanguageSpec, pack: String) = root / lang.code / pack.substringAfter('/') / "v1"
    private fun read(path: Path): String? = if (fs.exists(path)) fs.read(path) { readUtf8() } else null
    private fun write(path: Path, raw: String) { fs.createDirectories(requireNotNull(path.parent)); val tmp = path.parent!! / "${path.name}.tmp"; fs.write(tmp) { writeUtf8(raw) }; fs.atomicMove(tmp, path) }
    /** Shard from the sibling app's cache when its index version matches ours, so installing both apps downloads once. */
    private suspend fun peerShard(dir: String, name: String): String? = try {
        fun version(raw: String?) = raw?.let { json.parseToJsonElement(it).jsonObject["version"] }
        val peer = version(readPeer("$dir/index.json"))
        if (peer == null || peer == JsonNull || peer != version(read(root.resolve(dir) / "index.json"))) null
        else readPeer("$dir/$name.json")
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }
    private suspend fun fetch(lang: LanguageSpec, name: String): String {
        readDictionaryPreviewFile("${lang.code}/v2/$name.json")?.let { return it }
        if (name != "index") peerShard("${lang.code}/v2", name)?.let { return it }
        val response = http.get("${lang.dictionaryBase}${lang.code}/v2/$name.json")
        check(response.status.value in 200..299) { "Dictionary HTTP ${response.status.value}" }
        return response.bodyAsText()
    }
    private fun decodeIndex(raw: String, lang: LanguageSpec, format: Int): JsonObject =
        json.parseToJsonElement(raw).jsonObject.also { obj ->
            require(obj["lang"].stringOrEmpty() == lang.code && obj["format"].intOrZero() == format)
            val shards = obj["shards"] as? JsonArray ?: error("Missing dictionary shards")
            require(shards.all { it is JsonPrimitive && it.isString && it.content.isNotBlank() })
        }

    private suspend fun decodeBilingualIndex(raw: String, lang: LanguageSpec): DictionaryIndex =
        withContext(Dispatchers.Default) {
            val obj = decodeIndex(raw, lang, 2)
            DictionaryIndex(lang.code, 2, obj["version"] ?: JsonNull, obj["entries"].intOrZero(), obj["persian"].intOrZero(),
                obj["shards"].stringList(), (obj["split"] as? JsonObject).orEmpty(), obj["audio_prefixes"].stringList(),
                (obj["reverse"] as? JsonObject).orEmpty().mapValues { (_, keys) ->
                    keys.stringList().filter(reverseShardName::matches)
                })
        }

    private suspend fun cachedIndex(lang: LanguageSpec): DictionaryIndex? {
        val path = directory(lang) / "index.json"
        return indexes[path] ?: read(path)?.let { raw ->
            cachedDecode { decodeBilingualIndex(raw, lang) }?.also { indexes[path] = it }
        }
    }

    private fun invalidateBilingual(base: Path) {
        indexes.removeKeys { it.parent == base }
        forwardShards.removeKeys { it.parent == base }
        reverseShards.removeKeys { it.parent == base }
    }

    private suspend fun index(
        lang: LanguageSpec, refresh: Boolean = false, checkReverse: Boolean = false,
        checkForUpdates: Boolean = true,
    ): DictionaryIndex {
        val base = directory(lang)
        val cached = cachedIndex(lang)
        val needsReverse = checkReverse && Languages.PERSIAN.code !in cached?.reverse.orEmpty() &&
            lang.code !in checkedReverseIndexes
        val needsUpdate = checkForUpdates && lang.code !in checkedBilingualIndexes
        if (!refresh && !needsReverse && !needsUpdate && cached != null) return cached
        val (freshRaw, fresh) = try {
            val raw = fetch(lang, "index")
            raw to decodeBilingualIndex(raw, lang).also { require(it.version is JsonPrimitive && it.version != JsonNull) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            if (checkReverse) checkedReverseIndexes += lang.code
            if (cached != null) checkedBilingualIndexes += lang.code
            return cached ?: throw IllegalStateException("Dictionary index unavailable", failure)
        }
        if (cached?.version != fresh.version) {
            fs.deleteRecursively(base, mustExist = false)
            invalidateBilingual(base)
        } else if (cached?.audio_prefixes != fresh.audio_prefixes) {
            forwardShards.removeKeys { it.parent == base }
        }
        val path = base / "index.json"
        write(path, freshRaw)
        indexes[path] = fresh
        checkedBilingualIndexes += lang.code
        if (checkReverse) checkedReverseIndexes += lang.code
        return fresh
    }

    private suspend fun <T> cachedDecode(decode: suspend () -> T): T? = try {
        decode()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    private suspend fun <T : Any> loadShard(
        path: Path, fetch: suspend () -> String, decode: (String) -> T,
    ): T {
        read(path)?.let { cached ->
            cachedDecode { withContext(Dispatchers.Default) { decode(cached) } }?.let { return it }
        }
        val raw = fetch()
        val decoded = withContext(Dispatchers.Default) { decode(raw) }
        write(path, raw)
        return decoded
    }

    private fun decodeForwardShard(raw: String, index: DictionaryIndex): DictionaryShard =
        decodeDictionaryShard(json.parseToJsonElement(raw), index.audio_prefixes)

    private suspend fun shard(lang: LanguageSpec, index: DictionaryIndex, key: String): DictionaryShard {
        require(key in index.shardKeys)
        val path = directory(lang) / "$key.json"
        return forwardShards[path] ?: loadShard(path, { fetch(lang, key) }) { decodeForwardShard(it, index) }
            .also { forwardShards[path] = it }
    }

    private suspend fun safeShard(lang: LanguageSpec, index: DictionaryIndex, key: String): DictionaryShard? =
        cachedDecode { shard(lang, index, key) }

    internal suspend fun searchPersian(prefix: String, lang: LanguageSpec, limit: Int = 30): List<ReverseDictionaryHit> =
        withContext(Dispatchers.IO) {
            val query = normalizePersianSearch(prefix)
            if (!lang.ownDictionaryAvailable || query.isEmpty() || limit <= 0) return@withContext emptyList()
            mutex.withLock {
                val index = index(lang, checkReverse = true, checkForUpdates = false)
                val code = Languages.PERSIAN.code
                val shards = index.reverse[code].orEmpty()
                fun hex(c: Char) = c.code.toString(16).padStart(4, '0')
                // Oversized first-letter shards (English) are split by the first two letters.
                val key = "reverse-$code-${hex(query.first())}".takeIf { it in shards }
                    ?: query.getOrNull(1)?.let { "reverse-$code-${hex(query.first())}${hex(it)}" }?.takeIf { it in shards }
                    ?: return@withLock emptyList()
                val path = directory(lang) / "$key.json"
                val rows = reverseShards[path] ?: loadShard(path, { fetch(lang, key) }, ::decodeReverseDictionaryShard)
                    .also { reverseShards[path] = it }
                rows.searchPersian(query, limit)
            }
        }

    private suspend fun packIndex(lang: LanguageSpec, pack: String): List<String>? {
        val base = packDirectory(lang, pack)
        val path = base / "index.json"
        definitionIndexes[path]?.let { return it }
        val cached = read(path)?.let { raw ->
            cachedDecode { withContext(Dispatchers.Default) { decodeIndex(raw, lang, 1) } }
        }
        val fresh = cachedDecode {
            val raw = fetchDefinitionPack(pack, "index")
            val index = withContext(Dispatchers.Default) { decodeIndex(raw, lang, 1) }
            val version = index["version"]
            require(version is JsonPrimitive && version != JsonNull)
            raw to index
        }
        val index = fresh?.second ?: cached ?: return null
        if (fresh != null) {
            val previousVersion = cached?.get("version")
            if (previousVersion != null && previousVersion != index["version"]) {
                fs.list(base).filter { it.name != "index.json" }.forEach { fs.delete(it) }
                invalidateDefinitions(base)
            }
            write(path, fresh.first)
        }
        return index["shards"].stringList().also { definitionIndexes[path] = it }
    }

    private suspend fun fetchDefinitionPack(pack: String, key: String): String {
        if (key != "index") peerShard("$pack/v1", key)?.let { return it }
        val response = http.get("${(Languages.byCode(pack.substringBefore('/')) ?: Languages.FRENCH).dictionaryBase}$pack/v1/$key.json")
        check(response.status.value in 200..299) { "Dictionary HTTP ${response.status.value}" }
        return response.bodyAsText()
    }

    private fun decodeDefinitionShard(raw: String): JsonObject =
        json.parseToJsonElement(raw).jsonObject.also { require(it["entries"] is JsonArray) }

    private suspend fun <T : Any> packShard(
        lang: LanguageSpec, pack: String, key: String, cache: DictionaryLru<Path, T>, decode: (JsonObject) -> T,
    ): T? {
        val path = packDirectory(lang, pack) / "$key.json"
        return cache[path] ?: cachedDecode {
            loadShard(path, { fetchDefinitionPack(pack, key) }) { decode(decodeDefinitionShard(it)) }
        }?.also { cache[path] = it }
    }

    private suspend fun packEntries(lang: LanguageSpec, pack: String?, words: List<String>): List<MonolingualEntry> {
        if (pack == null || words.isEmpty()) return emptyList()
        val lexicon = try {
            loadLemmas(lang)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        val available = packIndex(lang, pack)?.toSet() ?: return emptyList()
        val candidates = words.flatMap { word ->
            val normalized = normalizeForMatch(word, lang)
            listOf(normalized) + lexicon?.lemmas(normalized).orEmpty().map { normalizeForMatch(it, lang) }
        }.toSet()
        val keys = candidates.map(::dictionaryShardKey).distinct().filter { it in available }
        val entries = keys.flatMap { key ->
            packShard(lang, pack, key, monolingualShards) { shard ->
                decodeMonolingualShard(shard).map { normalizeForMatch(it.word, lang) to it }
            }.orEmpty()
        }
        return entries.mapNotNull { (word, entry) -> entry.takeIf { word in candidates } }
    }

    private suspend fun monolingualEntries(lang: LanguageSpec, words: List<String>): List<MonolingualEntry> =
        try {
            packEntries(lang, lang.monolingualPackId, words)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            emptyList()
        }

    // Looks up by the resolved headwords, not the tapped form: "abandonne" must find "abandonner".
    private suspend fun learnerEntries(lang: LanguageSpec, headwords: List<String>): List<LearnerEntry> {
        val pack = lang.learnerPackId ?: return emptyList()
        if (headwords.isEmpty()) return emptyList()
        val available = packIndex(lang, pack)?.toSet() ?: return emptyList()
        val wanted = headwords.map(::normalizeDictionaryQuery).toSet()
        val keys = headwords.map(::dictionaryShardKey).distinct().filter { it in available }
        return keys.flatMap { key ->
            packShard(lang, pack, key, learnerShards) { shard ->
                decodeLearnerShard(shard).map { normalizeDictionaryQuery(it.word) to it }
            }.orEmpty()
        }.mapNotNull { (word, entry) -> entry.takeIf { word in wanted } }
    }

    suspend fun lookup(word: String, lang: LanguageSpec, sentence: String? = null, exactEntry: DictionaryHeadword? = null): DictionaryLookup = withContext(Dispatchers.IO) {
        if (!lang.ownDictionaryAvailable || word.isBlank()) return@withContext DictionaryLookup(word, emptyList(), emptyList(), emptyList())
        mutex.withLock {
            val index = index(lang)
            val splitParents = index.split.keys
            val spellings = dictionarySpellings(word, lang)
            val preferCase = lang.code == Languages.GERMAN.code
            val candidates = spellings.map(::normalizeDictionaryQuery).distinct()
            val exact = mutableListOf<Entry>()
            val redirects = mutableListOf<DictionaryRedirect>()
            val allRedirects = mutableListOf<DictionaryRedirect>()
            spellings.forEach { spelling ->
                val query = normalizeDictionaryQuery(spelling)
                val key = dictionaryShardKey(query, splitParents)
                val queryShard = if (key in index.shardKeys) shard(lang, index, key) else null
                val spellingKey = normalizeForMatch(spelling, lang)
                exact += queryShard?.headwords?.exact(query).orEmpty()
                    .filter { matchDictionarySpelling(it.word, spellingKey, lang) }
                val matches = queryShard?.redirectsFor(query).orEmpty()
                    .filter { matchDictionarySpelling(it.form, spellingKey, lang) }
                allRedirects += matches
                redirects += matches.preferSpelling(spelling, preferCase)
            }
            val resolved = redirects.distinctBy { it.entryId to it.pos }.mapNotNull { redirect ->
                val key = dictionaryShardKey(redirect.lemma, splitParents)
                val targetShard = if (key in index.shardKeys) shard(lang, index, key) else null
                targetShard?.entriesById?.get(redirect.entryId)?.firstOrNull { it.pos == redirect.pos }
            }.distinctBy { it.id }
            // Same headword, several POS: the more frequent POS leads (pendant: preposition before noun), then the richer entry.
            val direct = exact.distinctBy { it.id }.sortedWith(headwordSpellingOrder(spellings, preferCase)
                .thenByDescending { it.freq }.thenByDescending { it.senses.size })
            val queriedDefinitions = monolingualEntries(lang, candidates)
            val supplemental = queriedDefinitions.excludeOtherSpellings(allRedirects, redirects).missingHeadwords(direct + resolved)
            val bases = (direct + supplemental + resolved).distinctBy { it.id }
                .let { if (preferCase) it.typedSpellingsFirst(spellings, redirects) else it }
                .filter { exactEntry == null || (it.word == exactEntry.word && it.pos == exactEntry.pos) }
            val idiomWords = sentence?.let(::dictionaryWords).orEmpty()
            val idiomNames = bases.flatMap { it.expressions }.filter { dictionaryIdiomMatches(it, sentence.orEmpty()) }.distinct()
            val idioms = idiomNames.mapNotNull { expression ->
                val key = dictionaryShardKey(expression, splitParents)
                if (key !in index.shardKeys) null else safeShard(lang, index, key)?.headwords?.exact(normalizeDictionaryQuery(expression))?.firstOrNull()
            }.distinctBy { it.id }.filter { entry -> idiomWords.isNotEmpty() && dictionaryIdiomMatches(entry.word, sentence.orEmpty()) }
            val queriedHeadwords = queriedDefinitions.map { DictionaryHeadword(it.word, it.pos) }.toSet()
            val missingDefinitions = bases.filter { DictionaryHeadword(it.word, it.pos) !in queriedHeadwords }.map { it.word }.distinct()
            val definitions = (queriedDefinitions + monolingualEntries(lang, missingDefinitions)).distinct().groupBy { it.word }
            val learnerEntries = try { learnerEntries(lang, bases.map { it.word }.distinct()) } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { emptyList() }
            val adverbs = if (bases.isEmpty()) emptyMap() else bundledAdverbLinks(lang)
            val negations = if (bases.isEmpty()) emptyMap() else bundledNegationLinks(lang)
            val exclusions = if (bases.isEmpty()) emptyMap() else bundledFamilyExclusions(lang)
            val enriched = bases.map { entry ->
                val headword = DictionaryHeadword(entry.word, entry.pos)
                val mono = definitions[entry.word].orEmpty().filter { it.word == entry.word && it.pos == entry.pos }
                val headwordMatches = learnerEntries.filter { normalizeDictionaryQuery(it.word) == normalizeDictionaryQuery(entry.word) }
                val learner = headwordMatches.firstOrNull { it.pos == entry.pos }
                val additionalRelatives = adverbs[headword].orEmpty()
                val opposite = negations[headword]?.first
                val excluded = exclusions[headword].orEmpty() + headword
                entry.withOpposite(negations).copy(
                    gender = entry.gender.ifBlank { mono.firstOrNull()?.gender.orEmpty() },
                    monolingualDefinitions = mono.flatMap { it.senses }.ifEmpty { entry.monolingualDefinitions },
                    learner = learner,
                    wordFamily = (listOfNotNull(opposite) + entry.wordFamily + additionalRelatives)
                        .filterNot { it in excluded }.distinct(),
                )
            }
            DictionaryLookup(word, enriched, if (exactEntry == null) redirects else emptyList(), idioms)
        }
    }
    /** The entries of [expressions] that have one, by expression, with their definitions in the learning language. */
    suspend fun expressionEntries(expressions: List<String>, lang: LanguageSpec): Map<String, Entry> = withContext(Dispatchers.IO) {
        if (expressions.isEmpty()) return@withContext emptyMap()
        mutex.withLock {
            val index = index(lang, checkForUpdates = false)
            val shards = expressions.map { dictionaryShardKey(it, index.split.keys) }.distinct()
                .filter { it in index.shardKeys }.associateWith { safeShard(lang, index, it) }
            val definitions = monolingualEntries(lang, expressions).groupBy { it.word }
            expressions.mapNotNull { expression ->
                val found = shards[dictionaryShardKey(expression, index.split.keys)]?.entries?.firstOrNull { it.word == expression }
                    ?: return@mapNotNull null
                expression to found.copy(monolingualDefinitions = found.monolingualDefinitions.ifEmpty {
                    definitions[expression].orEmpty().flatMap { it.senses }
                })
            }.toMap()
        }
    }

    suspend fun wordFamily(entry: Entry, lang: LanguageSpec): List<Entry> = withContext(Dispatchers.IO) {
        if (entry.wordFamily.isEmpty()) return@withContext emptyList()
        mutex.withLock {
            val index = index(lang, checkForUpdates = false)
            val negations = bundledNegationLinks(lang)
            val self = DictionaryHeadword(entry.word, entry.pos)
            val excluded = bundledFamilyExclusions(lang)[self].orEmpty() + self
            // Each relative brings its opposite along so the UI can show the pair together.
            val relatives = buildSet {
                entry.wordFamily.forEach { relative ->
                    if (relative !in excluded) {
                        add(relative)
                        negations[relative]?.first?.takeUnless { it in excluded }?.let(::add)
                    }
                }
            }
            val shards = relatives.map { dictionaryShardKey(it.word, index.split.keys) }
                .distinct().associateWith { safeShard(lang, index, it) }
            val learners = try {
                learnerEntries(lang, relatives.map { it.word })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                emptyList()
            }.associateBy { DictionaryHeadword(it.word, it.pos) }
            relatives.mapNotNull { relative ->
                val key = dictionaryShardKey(relative.word, index.split.keys)
                val target = shards[key]?.entries?.firstOrNull { it.word == relative.word && it.pos == relative.pos }
                    ?: return@mapNotNull null
                val learner = learners[relative]
                val mono = if (learner != null || target.monolingualDefinitions.isNotEmpty()) emptyList()
                    else monolingualEntries(lang, listOf(relative.word)).filter { it.word == relative.word && it.pos == relative.pos }
                target.copy(
                    learner = learner,
                    gender = target.gender.ifBlank { mono.firstOrNull()?.gender.orEmpty() },
                    monolingualDefinitions = target.monolingualDefinitions.ifEmpty { mono.flatMap { it.senses } },
                ).withOpposite(negations)
            }
        }
    }

    suspend fun completeHeadwords(prefix: String, lang: LanguageSpec): List<String> = withContext(Dispatchers.IO) {
        val spelling = prefix.trim { it.isWhitespace() || it in lang.dictionaryIgnoredPunctuation }
        val query = normalizeDictionaryQuery(spelling)
        val spellingKey = normalizeForMatch(dictionarySpelling(spelling), lang)
        if (!lang.ownDictionaryAvailable || query.length < 2) return@withContext emptyList()
        mutex.withLock {
            val index = index(lang)
            val suggestions = linkedSetOf<String>()
            for (shardKey in index.prefixShardKeys(query)) {
                val entries = safeShard(lang, index, shardKey)?.headwords?.prefixed(query, excludeExact = true).orEmpty()
                for (entry in entries.sortedBy { it.rank }) {
                    if (!matchDictionarySpelling(entry.word, spellingKey, lang, prefix = true)) continue
                    suggestions += entry.word
                    if (suggestions.size == 6) break
                }
                if (suggestions.size == 6) break
            }
            suggestions.toList()
        }
    }

    suspend fun search(prefix: String, lang: LanguageSpec, limit: Int = 30): List<Entry> {
        val exact = searchSpelling(prefix, lang, limit)
        if (lang.matchDistinctAccents.isEmpty() || exact.size >= limit) return exact
        if (!lang.dictionarySearchFoldsTypedAccents) {
            val typed = normalizeForMatch(prefix, lang)
            if (lang.matchDistinctAccents.any { it in typed }) return exact
        }
        // Fold accents for the second pass, keeping words spelled as typed first.
        return (exact + searchSpelling(prefix, lang.copy(matchDistinctAccents = ""), limit)).distinctBy { it.id }.take(limit)
    }

    private suspend fun searchSpelling(prefix: String, lang: LanguageSpec, limit: Int): List<Entry> = withContext(Dispatchers.IO) {
        if (!lang.ownDictionaryAvailable || prefix.isBlank() || limit <= 0) return@withContext emptyList()
        mutex.withLock {
            val index = index(lang)
            val spellings = dictionarySpellings(prefix, lang)
            val preferCase = lang.code == Languages.GERMAN.code
            val loadedShards = mutableMapOf<String, DictionaryShard>()
            suspend fun load(key: String) = loadedShards[key] ?: shard(lang, index, key).also { loadedShards[key] = it }
            val exact = mutableListOf<Entry>()
            val exactRedirects = mutableListOf<Entry>()
            val allRedirects = mutableListOf<DictionaryRedirect>()
            val chosenRedirects = mutableListOf<DictionaryRedirect>()
            val prefixMatches = mutableListOf<Entry>()
            for (spelling in spellings) {
                val query = normalizeDictionaryQuery(spelling)
                val key = dictionaryShardKey(query, index.split.keys)
                suspend fun resolve(redirect: DictionaryRedirect): Entry? {
                    val lemmaKey = dictionaryShardKey(redirect.lemma, index.split.keys)
                    return if (lemmaKey !in index.shardKeys) null else load(lemmaKey).entriesById[redirect.entryId]?.firstOrNull { it.pos == redirect.pos }
                }
                val shard = if (key in index.shardKeys) load(key) else null
                val spellingKey = normalizeForMatch(spelling, lang)
                exact += shard?.headwords?.exact(query).orEmpty()
                    .filter { matchDictionarySpelling(it.word, spellingKey, lang) }
                val matches = shard?.redirectsFor(query).orEmpty()
                    .filter { matchDictionarySpelling(it.form, spellingKey, lang) }
                allRedirects += matches
                val chosen = matches.preferSpelling(spelling, preferCase)
                chosenRedirects += chosen
                chosen.mapNotNullTo(exactRedirects) { resolve(it) }
                for (prefixKey in index.prefixShardKeys(query)) {
                    val prefixShard = if (prefixKey == key) shard else safeShard(lang, index, prefixKey)
                    prefixMatches += prefixShard?.headwords?.prefixed(query).orEmpty()
                        .filter { matchDictionarySpelling(it.word, spellingKey, lang, prefix = true) }
                }
                for ((_, redirects) in shard?.redirectForms?.prefixed(query, excludeExact = true).orEmpty()) {
                    ensureActive()
                    redirects.filter { matchDictionarySpelling(it.form, spellingKey, lang, prefix = true) }
                        .mapNotNullTo(prefixMatches) { resolve(it) }
                }
            }
            val candidates = spellings.map(::normalizeDictionaryQuery).distinct()
            val supplemental = monolingualEntries(lang, candidates).excludeOtherSpellings(allRedirects, chosenRedirects)
                .missingHeadwords(exact + exactRedirects + prefixMatches)
            val direct = exact.sortedWith(headwordSpellingOrder(spellings, preferCase).thenBy { it.rank })
            val redirected = if (preferCase) exactRedirects else exactRedirects.sortedBy { it.rank }
            val matches = (direct + supplemental + redirected).distinctBy { it.id }
                .let { if (preferCase) it.typedSpellingsFirst(spellings, chosenRedirects) else it }
            (matches + prefixMatches.sortedBy { it.rank }).distinctBy { it.id }.take(limit)
        }
    }
    suspend fun senseMeanings(entry: Entry, target: String, translations: TranslationRepository): List<SenseMeaning> = entry.senses.map { sense ->
        if (target != Languages.PERSIAN.code) SenseMeaning(sense.en)
        // Pack Persian meanings are generated automatically, without human review.
        else if (sense.fa.isNotBlank()) SenseMeaning(sense.fa, ExampleTranslation(sense.fa, ExampleSource.MODEL))
        else if (sense.en.isNotBlank()) {
            val translated = translations.translateTextWithSource(sense.en, Languages.ENGLISH.code, target).getOrNull()?.takeIf { it.text.isNotBlank() }
            SenseMeaning(translated?.text ?: sense.en, translated)
        } else SenseMeaning("")
    }
    suspend fun meaning(entry: Entry, lang: LanguageSpec, target: String, translations: TranslationRepository): DictionaryMeaning {
        val meanings = senseMeanings(entry, target, translations)
        return DictionaryMeaning(entry, meanings.map { it.text }.filter(String::isNotBlank), meanings.any { it.translation?.source in setOf(ExampleSource.MODEL, ExampleSource.GOOGLE) }, meanings.mapNotNull { it.translation })
    }
    suspend fun downloadAll(lang: LanguageSpec, onProgress: (done: Int, total: Int) -> Unit) = withContext(Dispatchers.IO) {
        require(lang.ownDictionaryAvailable)
        mutex.withLock {
            val index = index(lang, refresh = true, checkReverse = true)
            val base = directory(lang)
            downloadShards(index.downloadKeys, onProgress) { key ->
                val path = base / "$key.json"
                if (key in index.shardKeys) {
                    loadShard(path, { fetch(lang, key) }) { decodeForwardShard(it, index) }
                } else {
                    loadShard(path, { fetch(lang, key) }, ::decodeReverseDictionaryShard)
                }
            }
        }
    }

    suspend fun downloadAllMonolingual(lang: LanguageSpec, onProgress: (Int, Int) -> Unit) = withContext(Dispatchers.IO) {
        require(lang.monolingualPackId != null)
        mutex.withLock {
            val jobs = listOfNotNull(lang.monolingualPackId, lang.learnerPackId).flatMap { pack ->
                val keys = packIndex(lang, pack) ?: error("Dictionary index unavailable: $pack")
                keys.map { pack to it }
            }
            downloadShards(jobs, onProgress) { (pack, key) ->
                loadShard(packDirectory(lang, pack) / "$key.json",
                    { fetchDefinitionPack(pack, key) }, ::decodeDefinitionShard)
            }
        }
    }

    // The caller holds the pack mutex for the batch. Workers write distinct files without touching the LRUs.
    private suspend fun <T> downloadShards(
        jobs: List<T>, onProgress: (Int, Int) -> Unit, download: suspend (T) -> Unit,
    ) {
        val progressMutex = Mutex()
        var done = 0
        var failed = 0
        onProgress(0, jobs.size)
        coroutineScope {
            repeat(4) { worker ->
                launch {
                    for (i in worker until jobs.size step 4) {
                        var succeeded = false
                        repeat(2) {
                            if (!succeeded) succeeded = cachedDecode { download(jobs[i]); true } ?: false
                        }
                        progressMutex.withLock {
                            if (succeeded) onProgress(++done, jobs.size) else failed++
                        }
                    }
                }
            }
        }
        check(failed == 0) { "Dictionary download failed: $failed shards unavailable" }
    }

    suspend fun status(lang: LanguageSpec): DictionaryDownload = withContext(Dispatchers.IO) { mutex.withLock {
        val keys = cachedIndex(lang)?.downloadKeys.orEmpty()
        val files = keys.map { directory(lang) / "$it.json" }.filter(fs::exists)
        DictionaryDownload(files.size, keys.size, files.sumOf { fs.metadata(it).size ?: 0L })
    } }
    suspend fun monolingualStatus(lang: LanguageSpec): DictionaryDownload = withContext(Dispatchers.IO) { mutex.withLock {
        val packs = listOfNotNull(lang.monolingualPackId, lang.learnerPackId)
        val keysByPack = packs.associateWith { pack ->
            val base = packDirectory(lang, pack)
            read(base / "index.json")?.let { raw ->
                runCatching {
                    val obj = json.parseToJsonElement(raw).jsonObject
                    if (obj["lang"].stringOrEmpty() == lang.code && obj["format"].intOrZero() == 1) {
                        obj["shards"].stringList().takeIf { it.isNotEmpty() }
                    } else null
                }.getOrNull()
            }
        }
        val files = keysByPack.flatMap { (pack, keys) ->
            keys.orEmpty().map { packDirectory(lang, pack) / "$it.json" }
        }.filter(fs::exists)
        val total = if (keysByPack.values.any { it == null }) 0 else keysByPack.values.sumOf { it.orEmpty().size }
        DictionaryDownload(files.size, total, files.sumOf { fs.metadata(it).size ?: 0L })
    } }
    private fun invalidateDefinitions(base: Path) {
        definitionIndexes.removeKeys { it.parent == base }
        monolingualShards.removeKeys { it.parent == base }
        learnerShards.removeKeys { it.parent == base }
    }

    suspend fun deleteMonolingual(lang: LanguageSpec) = withContext(Dispatchers.IO) {
        mutex.withLock {
            for (pack in listOfNotNull(lang.monolingualPackId, lang.learnerPackId)) {
                val base = packDirectory(lang, pack)
                fs.deleteRecursively(base, mustExist = false)
                invalidateDefinitions(base)
            }
        }
    }

    suspend fun delete(lang: LanguageSpec) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val base = directory(lang)
            fs.deleteRecursively(base, mustExist = false)
            invalidateBilingual(base)
            checkedBilingualIndexes -= lang.code
            checkedReverseIndexes -= lang.code
        }
    }
}

suspend fun OwnDictionary.lookupOrEmpty(word: String, lang: LanguageSpec, sentence: String? = null): DictionaryLookup = try { lookup(word, lang, sentence) } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { DictionaryLookup(word, emptyList(), emptyList(), emptyList()) }
suspend fun OwnDictionary.meaningOrEnglish(entry: Entry, lang: LanguageSpec, target: String, translations: TranslationRepository): DictionaryMeaning = try {
    meaning(entry, lang, target, translations)
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    val persian = entry.persian.takeIf { target == Languages.PERSIAN.code }.orEmpty()
    DictionaryMeaning(entry, persian.ifEmpty { entry.en }, machineTranslated = persian.isNotEmpty(),
        translations = persian.map { ExampleTranslation(it, ExampleSource.MODEL) })
}
