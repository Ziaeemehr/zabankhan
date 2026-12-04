package com.ziaee.zabankhan.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.data.*
import com.ziaee.zabankhan.resources.*
import org.jetbrains.compose.resources.stringResource

private data class DeckTreeRow(val deck: VocabList, val depth: Int, val hasChildren: Boolean)

@Composable
internal fun VocabDeckTreeDialog(
    decks: List<VocabList>,
    selected: Long,
    suspended: Set<Long>,
    onSelect: (Long) -> Unit,
    onDismiss: () -> Unit,
    onUnfiled: (() -> Unit)? = null,
    onNew: (() -> Unit)? = null,
    showAll: Boolean = true,
    title: String? = null,
    allLabel: String? = null,
    expandedState: MutableState<LongArray> = rememberSaveable { mutableStateOf(longArrayOf()) },
    actions: (@Composable (VocabList) -> Unit)? = null,
) {
    val parents = remember(decks) { vocabDeckParents(decks) }
    var expandedIds by expandedState
    LaunchedEffect(selected, parents) {
        val ancestors = generateSequence(parents[selected]) { parents[it] }.toList()
        if (ancestors.isNotEmpty()) expandedIds = (expandedIds.toList() + ancestors).distinct().toLongArray()
    }
    val rows = remember(decks, parents, expandedIds) {
        val expanded = expandedIds.toSet()
        val byParent = decks.groupBy { parents[it.id] }
        buildList {
            val pending = ArrayDeque<Pair<VocabList, Int>>()
            fun appendChildren(parent: Long?, depth: Int) {
                val children = byParent[parent].orEmpty().sortedWith(
                    compareBy<VocabList> { it.datasetLesson?.toIntOrNull() ?: Int.MAX_VALUE }
                        .thenBy { it.name.lowercase() },
                )
                children.asReversed().forEach { pending.addLast(it to depth) }
            }
            appendChildren(null, 0)
            while (pending.isNotEmpty()) {
                val (deck, depth) = pending.removeLast()
                val hasChildren = byParent[deck.id].orEmpty().isNotEmpty()
                add(DeckTreeRow(deck, depth, hasChildren))
                if (hasChildren && deck.id in expanded) appendChildren(deck.id, depth + 1)
            }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title ?: stringResource(Res.string.vocab_deck_tree_title)) },
        text = {
            LazyColumn(Modifier.heightIn(max = 440.dp)) {
                if (showAll) item {
                    TextButton(onClick = { onSelect(VOCAB_SCOPE_ALL) }) {
                        Text(allLabel ?: stringResource(Res.string.b_words_vocab_list_all))
                        if (selected == VOCAB_SCOPE_ALL) Icon(Icons.Default.Check, null, Modifier.padding(start = 8.dp))
                    }
                }
                if (onUnfiled != null) item {
                    TextButton(onClick = onUnfiled) { Text(stringResource(Res.string.b_words_vocab_list_uncategorized)) }
                }
                items(rows, key = { it.deck.id }) { row ->
                    val deck = row.deck
                    val textColor = if (deck.id == selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    Row(
                        Modifier.fillMaxWidth().padding(start = (row.depth.coerceAtMost(5) * 12).dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (row.hasChildren) {
                            val expanded = deck.id in expandedIds
                            IconButton(onClick = {
                                expandedIds = if (expanded) expandedIds.filter { it != deck.id }.toLongArray()
                                else expandedIds + deck.id
                            }) {
                                Icon(
                                    if (expanded) Icons.Default.ExpandMore else Icons.Default.KeyboardArrowRight,
                                    stringResource(if (expanded) Res.string.vocab_deck_collapse else Res.string.vocab_deck_expand),
                                )
                            }
                        } else Spacer(Modifier.width(20.dp))
                        Column(
                            Modifier.weight(1f).clickable { onSelect(deck.id) }.padding(vertical = 10.dp),
                        ) {
                            Text(deck.name, style = MaterialTheme.typography.bodyMedium.merge(contentStyle(deck.name)), color = textColor,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (deck.id in suspended) {
                                Text(stringResource(Res.string.vocab_deck_paused), style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        actions?.invoke(deck)
                    }
                }
            }
        },
        confirmButton = {
            if (onNew != null) TextButton(onClick = onNew) { Text(stringResource(Res.string.b_words_vocab_list_new)) }
            else TextButton(onClick = onDismiss) { Text(stringResource(Res.string.b_words_action_close)) }
        },
        dismissButton = {
            if (onNew != null) TextButton(onClick = onDismiss) { Text(stringResource(Res.string.b_words_action_close)) }
        },
    )
}
