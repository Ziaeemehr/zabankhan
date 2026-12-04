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

internal fun vocabDeckPath(deck: VocabList, decks: List<VocabList>): String {
    val parents = vocabDeckParents(decks)
    val byId = decks.associateBy { it.id }
    return generateSequence(deck) { parents[it.id]?.let(byId::get) }
        .map { it.name }.toList().asReversed().joinToString(" › ")
}
