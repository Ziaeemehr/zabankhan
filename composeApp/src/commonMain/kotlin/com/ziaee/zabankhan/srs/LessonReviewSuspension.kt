package com.ziaee.zabankhan.srs

import com.ziaee.zabankhan.data.VocabEntry
import com.ziaee.zabankhan.data.VocabList
import com.ziaee.zabankhan.data.vocabDeckParents
import com.ziaee.zabankhan.lang.LanguageSpec

internal fun vocabularyLessonNumbers(entry: VocabEntry, language: LanguageSpec): Set<Int> {
    val tag = language.vocabularyLessonTag ?: return emptySet()
    return entry.meaning.orEmpty().lineSequence().mapNotNull { line ->
        // Prefixing a separator also handles cards whose meaning is only the lesson label.
        tag.find("— $line")?.groupValues?.getOrNull(1)?.toIntOrNull()
    }.toSet()
}

// Lesson numbers in the legacy preference are positive. Zero suspends the entire deck.
internal fun VocabList.suspensionPreference(): Pair<String, Int> {
    val lesson = datasetLesson?.toIntOrNull()?.takeIf { it > 0 }
    val parent = parentSyncId
    return if (lesson != null && parent != null) parent to lesson else syncId to 0
}

internal fun suspendedDeckIds(decks: List<VocabList>, preferences: Map<String, Set<Int>>): Set<Long> {
    if (preferences.isEmpty()) return emptySet()
    val parents = vocabDeckParents(decks)
    val direct = decks.filter { deck ->
        val (key, number) = deck.suspensionPreference()
        number in preferences[key].orEmpty()
    }.mapTo(mutableSetOf()) { it.id }
    return decks.mapNotNullTo(mutableSetOf()) { deck ->
        deck.id.takeIf { generateSequence(it) { id -> parents[id] }.any(direct::contains) }
    }
}

/** Returns the cards eligible for review without modifying their schedules. */
internal fun excludeSuspendedLessons(
    entries: List<VocabEntry>,
    decks: List<VocabList>,
    language: LanguageSpec,
    suspendedLessons: Map<String, Set<Int>>,
): List<VocabEntry> {
    if (suspendedLessons.isEmpty()) return entries
    val suspendedDecks = suspendedDeckIds(decks, suspendedLessons)
    val legacyByDeck = decks.associate { it.id to suspendedLessons[it.syncId].orEmpty() }
    return entries.filterNot { entry ->
        val deckId = entry.listId ?: return@filterNot false
        if (deckId in suspendedDecks) return@filterNot true
        val legacy = legacyByDeck[deckId].orEmpty()
        legacy.isNotEmpty() && vocabularyLessonNumbers(entry, language).any { it in legacy }
    }
}
