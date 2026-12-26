package com.ziaee.zabankhan.content

import com.ziaee.zabankhan.data.VocabEntry
import com.ziaee.zabankhan.data.VocabList
import com.ziaee.zabankhan.data.vocabDeckParents
import com.ziaee.zabankhan.lang.LanguageSpec
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.lang.Script
import com.ziaee.zabankhan.srs.VocabSrs
import kotlinx.serialization.json.*
import kotlinx.datetime.TimeZone

data class AnkiCard(
    val deck: String, val front: String, val back: String,
    val type: Int, val interval: Int, val due: Int, val reps: Int, val lapses: Int
)
data class AnkiExport(val todayDay: Int?, val cards: List<AnkiCard>)
data class MappedAnkiCard(val word: String, val meaning: String?, val sentence: String)
data class PlannedAnkiWord(val listName: String, val card: AnkiCard, val mapped: MappedAnkiCard)
data class AnkiImportPlan(val newListNames: List<String>, val words: List<PlannedAnkiWord>, val skipped: Int)

private val SOUND = Regex("""\[sound:[^\]]*]""")
private val BREAKS = Regex("""<\s*(br|/div|/p)\s*/?>""", RegexOption.IGNORE_CASE)
private val TAGS = Regex("<[^>]+>")
private val GLOSS = Regex("""^(EN|FA):\s*(.*)$""")

internal fun parseAnkiExport(json: String): AnkiExport {
    val root = Json.parseToJsonElement(json).jsonObject
    require(root["version"]?.jsonPrimitive?.intOrNull == 1) { "Unsupported Anki export version" }
    val cards = root.getValue("cards").jsonArray.map { element ->
        val c = element.jsonObject
        fun string(key: String) = c.getValue(key).jsonPrimitive.content
        fun int(key: String) = c.getValue(key).jsonPrimitive.int
        AnkiCard(string("deck"), string("front"), string("back"), int("type"), int("interval"), int("due"), int("reps"), int("lapses"))
    }
    return AnkiExport(root["todayDay"]?.jsonPrimitive?.intOrNull, cards)
}

internal fun cleanAnkiText(html: String): String {
    val text = TAGS.replace(BREAKS.replace(SOUND.replace(html, ""), "\n"), "")
        .replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">")
        .replace("&quot;", "\"").replace("&apos;", "'")
        .let { decodeNumericEntities(it) }.replace("&amp;", "&")
    return text.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")
}

private val NUMERIC_ENTITY = Regex("&#(?:[xX]([0-9a-fA-F]{1,6})|([0-9]{1,7}));")

/** Decodes `&#39;` / `&#x27;` style entities; invalid code points stay as written. */
private fun decodeNumericEntities(text: String): String = NUMERIC_ENTITY.replace(text) { m ->
    val cp = m.groupValues[1].takeIf { it.isNotEmpty() }?.toIntOrNull(16) ?: m.groupValues[2].toIntOrNull()
    when {
        cp == null || cp == 0 || cp in 0xD800..0xDFFF || cp > 0x10FFFF -> m.value
        cp <= 0xFFFF -> cp.toChar().toString()
        else -> (cp - 0x10000).let { charArrayOf((0xD800 + (it shr 10)).toChar(), (0xDC00 + (it and 0x3FF)).toChar()).concatToString() }
    }
}

private fun Char.isLatinLetter() =
    isLetter() && (this in 'A'..'z' || this in 'À'..'ɏ' || this in 'Ḁ'..'ỿ')

private fun Char.isCyrillicLetter() = isLetter() && this in '\u0400'..'\u052F'

private fun Char.isArabicLetter() =
    isLetter() && (this in '؀'..'ۿ' || this in 'ݐ'..'ݿ' ||
        this in 'ࢠ'..'ࣿ' || this in 'ﭐ'..'﷿' || this in 'ﹰ'..'﻿')

internal fun mapAnkiCard(
    card: AnkiCard, spec: LanguageSpec? = null, meaningLang: String? = null,
): MappedAnkiCard? {
    val front = cleanAnkiText(card.front)
    val word = front.lines().joinToString(" ").trim()
    if (word.isEmpty()) return null
    val lines = cleanAnkiText(card.back).lines().filter { it.isNotEmpty() }
    val firstBack = lines.firstOrNull()
    val isLearningLetter: (Char) -> Boolean =
        if (spec?.script == Script.CYRILLIC) Char::isCyrillicLetter else Char::isLatinLetter
    if ((spec?.script == Script.LATIN || spec?.script == Script.CYRILLIC) && meaningLang?.let(Languages::byCode)?.script == Script.ARABIC &&
        front.any(Char::isArabicLetter) && front.none(isLearningLetter) &&
        firstBack != null && firstBack.any(isLearningLetter) && firstBack.none(Char::isArabicLetter)
    ) {
        return MappedAnkiCard(firstBack, front, lines.drop(1).joinToString(" "))
    }
    val gloss = lines.mapNotNull { GLOSS.matchEntire(it)?.groupValues?.get(2)?.takeIf { v -> v.isNotBlank() } }
    if (gloss.isEmpty()) {
        return MappedAnkiCard(word, lines.joinToString("\n").ifEmpty { null }, "")
    }
    val sentence = lines.filter { GLOSS.matchEntire(it) == null }.joinToString(" ")
    return MappedAnkiCard(word, gloss.joinToString("\n"), sentence)
}

internal fun boxForInterval(days: Int): Int = when {
    days >= 16 -> 5
    days >= 8 -> 4
    days >= 4 -> 3
    days >= 2 -> 2
    else -> 1
}

internal fun buildVocabEntry(
    card: AnkiCard, mapped: MappedAnkiCard, listId: Long, keepProgress: Boolean,
    todayDay: Int?, nowMs: Long, lang: String, meaningLang: String = "fa", zone: TimeZone = TimeZone.currentSystemDefault()
): VocabEntry {
    val base = VocabEntry(
        lang = lang, meaningLang = meaningLang, word = mapped.word, sentence = mapped.sentence,
        meaning = mapped.meaning, createdAtMs = nowMs, listId = listId,
        leitnerBox = 1, nextReviewAtMs = nowMs, lastReviewedAtMs = null
    )
    if (!keepProgress) return base
    return when (card.type) {
        2 -> {
            val box = boxForInterval(card.interval)
            val dueMs = if (todayDay != null) {
                VocabSrs.startOfDayMs(nowMs, zone) + (card.due.toLong() - todayDay) * VocabSrs.DAY_MS
            } else {
                VocabSrs.dueAtMs(box, nowMs, VocabSrs.DEFAULT_INTERVAL_DAYS, zone)
            }
            base.copy(leitnerBox = box, nextReviewAtMs = dueMs, lastReviewedAtMs = nowMs, learned = box >= 5)
        }
        1, 3 -> base.copy(lastReviewedAtMs = nowMs)
        else -> base
    }
}

private val ANKI_IMAGE = Regex(
    """<img\b[^>]*?\ssrc\s*=\s*(?:"([^"]+)"|'([^']+)'|([^\s>]+))""",
    RegexOption.IGNORE_CASE,
)

internal fun firstAnkiImage(html: String): String? =
    ANKI_IMAGE.find(html)?.groupValues?.drop(1)?.firstOrNull(String::isNotEmpty)
        ?.replace("&quot;", "\"")?.replace("&#39;", "'")?.replace("&amp;", "&")

internal fun existingAnkiDeckPaths(decks: List<VocabList>): Map<Long, String> {
    val parents = vocabDeckParents(decks)
    val byId = decks.associateBy { it.id }
    return decks.mapNotNull { deck ->
        val segments = generateSequence(deck) { parents[it.id]?.let(byId::get) }
            .map { it.name }.toList().asReversed()
        if (segments.any { "::" in it }) null else deck.id to segments.joinToString("::").lowercase()
    }.toMap()
}

internal fun ankiDeckPaths(name: String): List<String> {
    val segments = name.split("::").map(String::trim).filter(String::isNotEmpty).ifEmpty { listOf("Default") }
    return segments.indices.map { segments.take(it + 1).joinToString("::") }
}

internal fun planAnkiImport(
    export: AnkiExport,
    existingWordKeys: Set<Pair<String, String>>,
    spec: LanguageSpec? = null,
    meaningLang: String? = null,
): AnkiImportPlan {
    val seen = existingWordKeys.toMutableSet()
    val words = mutableListOf<PlannedAnkiWord>()
    val listNames = linkedMapOf<String, String>()
    var skipped = 0
    for (card in export.cards) {
        val mapped = mapAnkiCard(card, spec, meaningLang)
        val paths = ankiDeckPaths(card.deck)
        val key = mapped?.let { paths.last().lowercase() to it.word.lowercase() }
        if (mapped == null || key in seen) { skipped++; continue }
        seen += key!!
        paths.forEach { path -> if (path.lowercase() !in listNames) listNames[path.lowercase()] = path }
        words += PlannedAnkiWord(paths.last(), card, mapped)
    }
    return AnkiImportPlan(listNames.values.toList(), words, skipped)
}
