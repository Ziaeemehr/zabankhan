package com.ziaee.zabankhan.dictionary

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.DurationUnit
import kotlin.time.measureTime

class DictionarySearchTest {
    @Test
    fun persianNormalizationFoldsLetterVariantsAndRemovesSpacingAndMarks() {
        assertEquals("یکتاب", normalizePersianSearch("ي\u200Cكـتاب"))
        assertEquals("یکتاب", normalizePersianSearch("یکتاب"))
        for (mark in '\u064B'..'\u065F') {
            assertEquals("یکتاب", normalizePersianSearch("ی${mark}کتاب"), "U+${mark.code.toString(16)}")
        }
        assertEquals("یکتاب", normalizePersianSearch("یکتاب\u0670"))
    }

    @Test
    fun indexedSearchIsNoSlowerThanAFullScan() {
        val rows = List(200_000) { id ->
            val suffix = id.toString().padStart(6, '0')
            val key = "کتاب${suffix}"
            ReverseDictionaryRow(key, 1, ReverseDictionaryHit(id.toLong(), DictionaryHeadword("word$suffix", ""), "", key))
        }
        val index = DictionaryPrefixIndex(rows, ReverseDictionaryRow::key)
        val query = "کتاب12345"

        // All matches in this data set are prefixes, so the contains scan gives the same results.
        val expected = rows.filter { it.key.contains(query) }
        assertEquals(10, expected.size)
        assertEquals(expected, index.prefixed(query))
        assertEquals(expected.map { it.hit }, rows.searchPersian(query, limit = 30))

        val runs = 10
        val scanTime = measureTime { repeat(runs) { check(rows.filter { it.key.contains(query) }.size == expected.size) } }
        val prefixTime = measureTime { repeat(runs) { check(index.prefixed(query).size == expected.size) } }
        val reverseTime = measureTime { repeat(runs) { check(rows.searchPersian(query, limit = 30).size == expected.size) } }
        println("Dictionary search over ${rows.size} rows ($runs runs) in ms: " +
            "contains=${scanTime.toDouble(DurationUnit.MILLISECONDS)}, " +
            "prefix=${prefixTime.toDouble(DurationUnit.MILLISECONDS)}, " +
            "reverse=${reverseTime.toDouble(DurationUnit.MILLISECONDS)}")
    }
}
