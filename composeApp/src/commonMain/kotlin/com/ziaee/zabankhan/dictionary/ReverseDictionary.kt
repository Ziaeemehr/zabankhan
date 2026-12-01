package com.ziaee.zabankhan.dictionary

import com.ziaee.zabankhan.ui.reader.dictionaryNormalizeCompatibility
import kotlinx.serialization.json.*

internal fun hasPersianSearchInput(value: String): Boolean =
    dictionaryNormalizeCompatibility(value).any { it in '\u0600'..'\u06ff' && it.isLetter() }

internal fun normalizePersianSearch(value: String): String = buildString {
    dictionaryNormalizeCompatibility(value).forEach { char ->
        if (char.isLetterOrDigit() && char != 'ـ') {
            append(when (char) {
                'ي', 'ى' -> 'ی'
                'ك' -> 'ک'
                else -> char.lowercaseChar()
            })
        }
    }
}

internal data class ReverseDictionaryHit(
    val id: Long,
    val headword: DictionaryHeadword,
    val ipa: String,
    val meaning: String,
)

internal data class ReverseDictionaryRow(
    val key: String,
    val frequency: Int,
    val hit: ReverseDictionaryHit,
)

internal fun decodeReverseDictionaryShard(raw: String): List<ReverseDictionaryRow> =
    Json.parseToJsonElement(raw).jsonArray.map { element ->
        val row = element.jsonArray
        ReverseDictionaryRow(row[0].jsonPrimitive.content, row[4].jsonPrimitive.int,
            ReverseDictionaryHit(row[1].jsonPrimitive.long,
                DictionaryHeadword(row[2].jsonPrimitive.content, row[3].jsonPrimitive.content),
                row[5].jsonPrimitive.content, row[6].jsonPrimitive.content))
    }

internal fun List<ReverseDictionaryRow>.searchPersian(query: String, limit: Int): List<ReverseDictionaryHit> {
    // The builder sorts by normalized meaning, so a prefix occupies one contiguous range.
    val start = prefixStart(query, ReverseDictionaryRow::key)
    return (start until size).asSequence().map { this[it] }.takeWhile { it.key.startsWith(query) }
        .sortedWith(compareBy<ReverseDictionaryRow> { it.key != query }
            .thenByDescending { it.frequency }
            .thenBy { it.hit.headword.word }
            .thenBy { it.hit.headword.pos }
            .thenBy { it.hit.id })
        .distinctBy { it.hit.id }
        .take(limit)
        .map { it.hit }
        .toList()
}
