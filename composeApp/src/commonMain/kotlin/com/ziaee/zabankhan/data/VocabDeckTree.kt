package com.ziaee.zabankhan.data

/** Every deck has one effective parent. Missing parents and cycles appear at the root. */
internal fun vocabDeckParents(decks: List<VocabList>): Map<Long, Long?> {
    val bySyncId = decks.associateBy { it.syncId }
    val raw = decks.associate { deck ->
        deck.id to deck.parentSyncId?.let(bySyncId::get)?.takeIf { it.lang == deck.lang }?.id
    }
    return raw.mapValues { (id, parent) ->
        val visited = mutableSetOf<Long>()
        var cursor = parent
        while (cursor != null && cursor != id && visited.add(cursor)) cursor = raw[cursor]
        parent.takeUnless { cursor == id }
    }
}

internal fun deckSubtreeIds(rootId: Long, decks: List<VocabList>): Set<Long> {
    val children = vocabDeckParents(decks).entries.groupBy({ it.value }, { it.key })
    val pending = ArrayDeque<Long>().apply { add(rootId) }
    return buildSet {
        while (pending.isNotEmpty()) {
            val id = pending.removeFirst()
            if (add(id)) pending.addAll(children[id].orEmpty())
        }
    }
}

internal fun archivedDeckIds(decks: List<VocabList>): Set<Long> = buildSet {
    for (deck in decks) {
        if (deck.archived && deck.id !in this) addAll(deckSubtreeIds(deck.id, decks))
    }
}

internal fun excludeArchivedCards(entries: List<VocabEntry>, decks: List<VocabList>): List<VocabEntry> {
    val archivedIds = archivedDeckIds(decks)
    return if (archivedIds.isEmpty()) entries else entries.filterNot { it.listId in archivedIds }
}

internal fun vocabDeckPath(deck: VocabList, decks: List<VocabList>): String {
    val parents = vocabDeckParents(decks)
    val byId = decks.associateBy { it.id }
    return generateSequence(deck) { parents[it.id]?.let(byId::get) }
        .map { it.name }.toList().asReversed().joinToString(" › ")
}

internal data class DeckCardCounts(val due: Int = 0, val new: Int = 0, val total: Int = 0) {
    operator fun plus(other: DeckCardCounts) =
        DeckCardCounts(due + other.due, new + other.new, total + other.total)
}

internal data class DeckTreeRow(
    val deck: VocabList,
    val depth: Int,
    val hasChildren: Boolean,
    val expanded: Boolean,
    val counts: DeckCardCounts,
)

/** Decks that hold cards themselves or in a deck below them. */
internal fun decksWithCards(decks: List<VocabList>, counts: Map<Long, DeckCardCounts>): List<VocabList> {
    val parents = vocabDeckParents(decks)
    val kept = mutableSetOf<Long>()
    for (deck in decks) {
        if ((counts[deck.id]?.total ?: 0) == 0) continue
        var id: Long? = deck.id
        while (id != null && kept.add(id)) id = parents[id]
    }
    return decks.filter { it.id in kept }
}

/** Counts per deck before aggregation. New counts are independent of the daily review limit. */
internal fun countVocabDeckCards(
    entries: List<VocabEntry>,
    reviewableEntries: List<VocabEntry>,
    nowMs: Long,
): Map<Long, DeckCardCounts> {
    val activeByDeck = reviewableEntries.filterNot { it.learned }.groupBy { it.listId }
    return entries.mapNotNull { it.listId }.groupingBy { it }.eachCount().mapValues { (id, total) ->
        val active = activeByDeck[id].orEmpty()
        DeckCardCounts(
            due = active.count { it.lastReviewedAtMs != null && it.nextReviewAtMs <= nowMs },
            new = active.count { it.lastReviewedAtMs == null },
            total = total,
        )
    }
}

/** Counts for the fixed "All decks" (-1) and "Unfiled" (-2) rows; keys match VOCAB_SCOPE_ALL/UNFILED. */
internal fun countVocabScopes(
    entries: List<VocabEntry>,
    reviewableEntries: List<VocabEntry>,
    nowMs: Long,
): Map<Long, DeckCardCounts> {
    fun counts(match: (VocabEntry) -> Boolean): DeckCardCounts {
        val active = reviewableEntries.filter { !it.learned && match(it) }
        return DeckCardCounts(
            due = active.count { it.lastReviewedAtMs != null && it.nextReviewAtMs <= nowMs },
            new = active.count { it.lastReviewedAtMs == null },
            total = entries.count(match),
        )
    }
    return mapOf(-1L to counts { true }, -2L to counts { it.listId == null })
}

internal fun flattenVocabDeckTree(
    decks: List<VocabList>,
    expandedIds: Set<Long>,
    counts: Map<Long, DeckCardCounts>,
): List<DeckTreeRow> {
    val parents = vocabDeckParents(decks)
    val deckOrder = compareBy<VocabList> { it.datasetLesson?.toIntOrNull() ?: Int.MAX_VALUE }
        .thenBy { it.name.lowercase() }
    val children = decks.groupBy { parents[it.id] }.mapValues { (_, siblings) -> siblings.sortedWith(deckOrder) }
    val ordered = buildList {
        val pending = ArrayDeque<Pair<VocabList, Int>>()
        fun appendChildren(parent: Long?, depth: Int) {
            children[parent].orEmpty().asReversed().forEach { pending.addLast(it to depth) }
        }
        appendChildren(null, 0)
        while (pending.isNotEmpty()) {
            val (deck, depth) = pending.removeLast()
            add(deck to depth)
            appendChildren(deck.id, depth + 1)
        }
    }
    val zero = DeckCardCounts()
    val totals = counts.toMutableMap()
    for ((deck, _) in ordered.asReversed()) {
        val parent = parents[deck.id] ?: continue
        totals[parent] = (totals[parent] ?: zero) + (totals[deck.id] ?: zero)
    }
    val visibleExpanded = mutableSetOf<Long>()
    return buildList {
        for ((deck, depth) in ordered) {
            val parent = parents[deck.id]
            if (parent != null && parent !in visibleExpanded) continue
            val hasChildren = deck.id in children
            val expanded = hasChildren && deck.id in expandedIds
            if (expanded) visibleExpanded.add(deck.id)
            add(DeckTreeRow(deck, depth, hasChildren, expanded, totals[deck.id] ?: zero))
        }
    }
}
