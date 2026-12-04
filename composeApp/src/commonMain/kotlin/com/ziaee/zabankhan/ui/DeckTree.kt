package com.ziaee.zabankhan.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.data.DeckCardCounts
import com.ziaee.zabankhan.data.VocabList
import com.ziaee.zabankhan.data.flattenVocabDeckTree
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.ui.reader.formatReaderNumber
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private val deckActionSize = 48.dp
private val deckIndent = 8.dp

@Composable
internal fun DeckTree(
    decks: List<VocabList>,
    expandedIds: Set<Long>,
    onToggle: (Long) -> Unit,
    onSelect: (Long) -> Unit,
    modifier: Modifier = Modifier,
    selectedId: Long? = null,
    suspendedIds: Set<Long> = emptySet(),
    counts: Map<Long, DeckCardCounts>? = null,
    overflow: (@Composable (VocabList) -> Unit)? = null,
    emptyContent: (@Composable () -> Unit)? = null,
    footer: LazyListScope.() -> Unit = {},
) {
    val rows = remember(decks, expandedIds, counts) { flattenVocabDeckTree(decks, expandedIds, counts.orEmpty()) }
    val trailingWidth = if (overflow == null) 8.dp else deckActionSize
    val colors = MaterialTheme.colorScheme
    EditorialCard(modifier) {
        LazyColumn(Modifier.fillMaxWidth()) {
            if (counts != null) {
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(start = deckActionSize, end = trailingWidth)
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            stringResource(Res.string.deck),
                            modifier = Modifier.weight(1f).padding(end = 4.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        DeckCountColumns()
                    }
                    HorizontalDivider()
                }
            }

            val scopes = if ((counts?.get(VOCAB_SCOPE_UNFILED)?.total ?: 0) > 0) {
                listOf(VOCAB_SCOPE_ALL, VOCAB_SCOPE_UNFILED)
            } else {
                listOf(VOCAB_SCOPE_ALL)
            }
            itemsIndexed(scopes, key = { _, id -> id }) { index, id ->
                if (index > 0) HorizontalDivider(color = colors.outlineVariant.copy(alpha = .6f))
                DeckRow(
                    name = stringResource(
                        if (id == VOCAB_SCOPE_ALL) Res.string.vocab_deck_all else Res.string.vocab_deck_default,
                    ),
                    selected = id == selectedId,
                    onSelect = { onSelect(id) },
                    trailingWidth = trailingWidth,
                    counts = counts?.get(id),
                    modifier = Modifier.background(colors.surfaceContainerLow),
                    isScope = true,
                )
            }

            itemsIndexed(rows, key = { _, row -> row.deck.id }) { index, row ->
                val deck = row.deck
                val depth = row.depth.coerceAtMost(4)
                HorizontalDivider(
                    modifier = Modifier.padding(start = if (index == 0) 0.dp else deckActionSize + deckIndent * depth),
                    color = if (index == 0) colors.outlineVariant else colors.outlineVariant.copy(alpha = .6f),
                )
                DeckRow(
                    name = deck.name,
                    selected = deck.id == selectedId,
                    onSelect = { onSelect(deck.id) },
                    trailingWidth = trailingWidth,
                    depth = depth,
                    expanded = row.expanded,
                    onToggle = if (row.hasChildren) ({ onToggle(deck.id) }) else null,
                    counts = row.counts.takeIf { counts != null },
                    paused = deck.id in suspendedIds,
                ) {
                    overflow?.invoke(deck)
                }
            }
            if (rows.isEmpty() && emptyContent != null) {
                item {
                    HorizontalDivider()
                    emptyContent()
                }
            }
            footer()
        }
    }
}

@Composable
private fun DeckRow(
    name: String,
    selected: Boolean,
    onSelect: () -> Unit,
    trailingWidth: Dp,
    modifier: Modifier = Modifier,
    isScope: Boolean = false,
    depth: Int = 0,
    expanded: Boolean = false,
    onToggle: (() -> Unit)? = null,
    counts: DeckCardCounts? = null,
    paused: Boolean = false,
    trailing: @Composable () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val guideColor = colors.outlineVariant
    Row(
        modifier.fillMaxWidth()
            .selectable(selected = selected, onClick = onSelect)
            .heightIn(min = deckActionSize)
            .drawBehind {
                repeat(depth) { level ->
                    val fromStart = (deckActionSize / 2 + deckIndent * level).toPx()
                    val x = if (layoutDirection == LayoutDirection.Ltr) fromStart else size.width - fromStart
                    drawLine(guideColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1.dp.toPx())
                }
            }
            .padding(start = deckIndent * depth),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onToggle != null) {
            val downAngle = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 90f else -90f
            val rotation by animateFloatAsState(if (expanded) downAngle else 0f, label = "Deck expansion")
            IconButton(onClick = onToggle, modifier = Modifier.size(deckActionSize)) {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = stringResource(
                        if (expanded) Res.string.vocab_deck_collapse else Res.string.vocab_deck_expand,
                    ),
                    modifier = Modifier.rotate(rotation),
                    tint = if (paused) colors.onSurfaceVariant.copy(alpha = .72f) else colors.onSurfaceVariant,
                )
            }
        } else {
            Spacer(Modifier.width(deckActionSize))
        }

        Row(
            Modifier.weight(1f).padding(end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val nameColor = when {
                selected -> colors.primary
                paused -> colors.onSurfaceVariant
                else -> colors.onSurface
            }.let { if (paused) it.copy(alpha = .72f) else it }
            if (paused) {
                Icon(Icons.Default.Pause, stringResource(Res.string.vocab_deck_paused), Modifier.size(14.dp), tint = nameColor)
            }
            Text(
                name,
                style = (if (isScope) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium)
                    .merge(contentStyle(name)),
                color = nameColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (counts != null) {
            val description = stringResource(Res.string.vocab_deck_counts, counts.due, counts.new, counts.total)
            DeckCountColumns(counts, paused, Modifier.clearAndSetSemantics { contentDescription = description })
        }
        Box(Modifier.width(trailingWidth), contentAlignment = Alignment.Center) {
            trailing()
        }
    }
}

@Composable
private fun DeckCountColumns(
    counts: DeckCardCounts? = null,
    paused: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        DeckCount(counts?.due, Res.string.vocab_deck_due, colors.primary, paused)
        DeckCount(counts?.new, Res.string.vocab_deck_new, colors.tertiary, paused)
        DeckCount(counts?.total, Res.string.vocab_deck_total, colors.onSurfaceVariant, paused)
    }
}

@Composable
private fun DeckCount(value: Int?, label: StringResource, color: Color, paused: Boolean) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Box(Modifier.width(42.dp), contentAlignment = Alignment.CenterEnd) {
        Text(
            text = if (value == null) stringResource(label) else formatReaderNumber(value),
            style = if (value == null) MaterialTheme.typography.labelSmall
            else MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            color = when {
                value == null -> muted
                value == 0 || paused -> muted.copy(alpha = .65f)
                else -> color
            },
            maxLines = if (value == null) 2 else 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

internal fun LongArray.toggleExpandedDeck(id: Long): LongArray =
    if (id in this) filter { it != id }.toLongArray() else this + id
