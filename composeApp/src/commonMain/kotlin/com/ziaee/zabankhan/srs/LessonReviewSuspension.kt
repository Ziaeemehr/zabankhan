package com.ziaee.zabankhan.srs

import com.ziaee.zabankhan.data.VocabEntry
import com.ziaee.zabankhan.data.VocabList
import com.ziaee.zabankhan.lang.LanguageSpec

internal fun vocabularyLessonNumbers(entry: VocabEntry, language: LanguageSpec): Set<Int> {
    val tag = language.vocabularyLessonTag ?: return emptySet()
    return entry.meaning.orEmpty().lineSequence().mapNotNull { line ->
        // Prefixing a separator also handles cards whose meaning is only the lesson label.
        tag.find("— $line")?.groupValues?.getOrNull(1)?.toIntOrNull()
    }.toSet()
}

/** Returns the cards eligible for review without modifying their schedules. */
internal fun excludeSuspendedLessons(
    entries: List<VocabEntry>,
    decks: List<VocabList>,
    language: LanguageSpec,
    suspendedLessons: Map<String, Set<Int>>,
): List<VocabEntry> {
    if (suspendedLessons.isEmpty()) return entries
    val suspendedByDeckId = decks.mapNotNull { deck ->
        suspendedLessons[deck.syncId]?.takeIf { it.isNotEmpty() }?.let { deck.id to it }
    }.toMap()
    if (suspendedByDeckId.isEmpty()) return entries
    return entries.filterNot { entry ->
        val suspended = entry.listId?.let { suspendedByDeckId[it] } ?: return@filterNot false
        vocabularyLessonNumbers(entry, language).any { it in suspended }
    }
}
