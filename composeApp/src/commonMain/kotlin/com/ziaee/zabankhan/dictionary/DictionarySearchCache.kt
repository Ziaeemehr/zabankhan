package com.ziaee.zabankhan.dictionary

/** Access is serialized by OwnDictionary's pack mutex. */
internal class DictionaryLru<K, V : Any>(private val capacity: Int) {
    private val values = linkedMapOf<K, V>()

    operator fun get(key: K): V? = values.remove(key)?.also { values[key] = it }

    operator fun set(key: K, value: V) {
        values.remove(key)
        values[key] = value
        if (values.size > capacity) values.remove(values.keys.first())
    }

    fun removeKeys(predicate: (K) -> Boolean) {
        values.keys.removeAll(predicate)
    }
}

internal fun <T> List<T>.prefixStart(query: String, key: (T) -> String): Int {
    var low = 0
    var high = size
    while (low < high) {
        val middle = low + (high - low) / 2
        if (key(this[middle]) < query) low = middle + 1 else high = middle
    }
    return low
}

internal class DictionaryPrefixIndex<T>(values: Iterable<T>, normalize: (T) -> String) {
    private data class Row<T>(val key: String, val order: Int, val value: T)

    private val rows = values.mapIndexed { order, value -> Row(normalize(value), order, value) }.sortedBy { it.key }

    fun exact(query: String): List<T> = matchingFrom(query).takeWhile { it.key == query }.map { it.value }.toList()

    private fun matchingFrom(query: String): Sequence<Row<T>> =
        (rows.prefixStart(query, Row<T>::key) until rows.size).asSequence().map { rows[it] }

    fun prefixed(query: String, excludeExact: Boolean = false): List<T> {
        return matchingFrom(query).takeWhile { it.key.startsWith(query) }.filter { !excludeExact || it.key != query }
            .sortedBy { it.order }.map { it.value }.toList()
    }
}
