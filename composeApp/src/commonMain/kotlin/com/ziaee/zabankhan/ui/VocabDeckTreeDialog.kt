package com.ziaee.zabankhan.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.data.*
import com.ziaee.zabankhan.resources.*
import org.jetbrains.compose.resources.stringResource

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
    counts: Map<Long, DeckCardCounts>? = null,
) {
    val visibleDecks = remember(decks) { decks.filterNot { it.archived } }
    val parents = remember(visibleDecks) { vocabDeckParents(visibleDecks) }
    var expandedIds by expandedState
    LaunchedEffect(selected, parents) {
        val ancestors = generateSequence(parents[selected]) { parents[it] }.toList()
        if (ancestors.isNotEmpty()) expandedIds = (expandedIds.toList() + ancestors).distinct().toLongArray()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title ?: stringResource(Res.string.vocab_deck_tree_title)) },
        text = {
            Column {
                if (showAll) {
                    TextButton(onClick = { onSelect(VOCAB_SCOPE_ALL) }) {
                        Text(allLabel ?: stringResource(Res.string.b_words_vocab_list_all))
                        if (selected == VOCAB_SCOPE_ALL) Icon(Icons.Default.Check, null, Modifier.padding(start = 8.dp))
                    }
                }
                if (onUnfiled != null) {
                    TextButton(onClick = onUnfiled) {
                        Text(stringResource(Res.string.b_words_vocab_list_uncategorized))
                        if (selected == VOCAB_SCOPE_UNFILED) Icon(Icons.Default.Check, null, Modifier.padding(start = 8.dp))
                    }
                }
                DeckTree(
                    decks = visibleDecks,
                    expandedIds = remember(expandedIds) { expandedIds.toSet() },
                    onToggle = { expandedIds = expandedIds.toggleExpandedDeck(it) },
                    onSelect = onSelect,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                    selectedId = selected,
                    suspendedIds = suspended,
                    counts = counts,
                )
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
