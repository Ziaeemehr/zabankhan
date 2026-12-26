package com.ziaee.zabankhan.pdf

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.lang.isRtlText
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.ui.LocalDesktopLayout
import com.ziaee.zabankhan.ui.contentStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import com.ziaee.zabankhan.ui.IconButton
import com.ziaee.zabankhan.ui.Icon

/** Search state of one open document; it outlives the panel, so results stay marked on the pages. */
@Stable
internal class PdfSearchState {
    var query by mutableStateOf("")
    var hits by mutableStateOf(emptyList<PdfHit>())
    var current by mutableIntStateOf(-1)
    /** Pages read for the current query, or null when the search is complete. */
    var progress by mutableStateOf<Int?>(null)
    var unread by mutableIntStateOf(0)
    fun clear() { query = "" }
    /** The result [by] steps from the current one; the first step starts at [page]. */
    fun next(by: Int, page: Int): Int = when {
        current >= 0 -> (current + by).mod(hits.size)
        by > 0 -> hits.indexOfFirst { it.page >= page }.coerceAtLeast(0)
        else -> hits.indexOfLast { it.page <= page }.takeIf { it >= 0 } ?: hits.lastIndex
    }
}

/** Runs the search while the query changes; results appear page by page. */
@Composable
internal fun PdfSearchEffect(state: PdfSearchState, layout: PdfPageWords, pageCount: Int) {
    val index = remember(layout) { PdfSearchIndex(layout) }
    LaunchedEffect(state, index, state.query) {
        state.hits = emptyList(); state.current = -1; state.unread = 0; state.progress = null
        val query = foldQuery(state.query)
        if (query.length < 2) return@LaunchedEffect
        state.progress = 0
        delay(250)
        for (page in 0 until pageCount) {
            val found = try {
                val text = index.text(page)
                if (text == null) state.unread++
                text?.let { withContext(Dispatchers.Default) { it.find(page, query) } }.orEmpty()
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { state.unread++; emptyList() } // One damaged page must not end the search.
            if (found.isNotEmpty()) state.hits = (state.hits + found).take(PDF_SEARCH_LIMIT)
            state.progress = page + 1
            if (state.hits.size >= PDF_SEARCH_LIMIT) break
        }
        state.progress = null
    }
}

@Composable
internal fun PdfSearchPanel(state: PdfSearchState, pageCount: Int, page: Int, focusRequest: Int, onOpen: (Int) -> Unit, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    val desktop = LocalDesktopLayout.current
    // On a phone the keyboard would cover the results the user came back to.
    LaunchedEffect(focusRequest) { if (desktop || state.query.isEmpty()) focus.requestFocus() }
    fun step(by: Int) { if (state.hits.isNotEmpty()) onOpen(state.next(by, page)) }
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            state.query, { state.query = it },
            Modifier.fillMaxWidth().padding(8.dp).focusRequester(focus).onPreviewKeyEvent { event ->
                when {
                    event.type != KeyEventType.KeyDown -> false
                    event.key == Key.Escape -> { onClose(); true }
                    event.key == Key.Enter || event.key == Key.NumPadEnter -> { step(if (event.isShiftPressed) -1 else 1); true }
                    else -> false
                }
            },
            singleLine = true, textStyle = MaterialTheme.typography.bodyMedium.merge(contentStyle(state.query)),
            placeholder = { Text(stringResource(Res.string.pdf_search_text), style = MaterialTheme.typography.bodyMedium) },
            leadingIcon = { Icon(Icons.Default.Search, null, Modifier.size(20.dp)) },
            trailingIcon = { IconButton(onClose) { Icon(Icons.Default.Close, stringResource(Res.string.close), Modifier.size(20.dp)) } },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { step(1) }),
        )
        val searching = state.progress != null
        if (foldQuery(state.query).length >= 2) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                val total = "${state.hits.size}${if (state.hits.size >= PDF_SEARCH_LIMIT) "+" else ""}"
                Text(
                    when {
                        state.hits.isEmpty() && !searching -> stringResource(Res.string.pdf_search_none)
                        state.current >= 0 -> stringResource(Res.string.pdf_search_position, state.current + 1, total)
                        else -> stringResource(Res.string.pdf_search_count, total)
                    },
                    Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant,
                )
                PdfSearchSteps(state.hits.isNotEmpty(), ::step)
            }
            if (searching) LinearProgressIndicator({ (state.progress ?: 0) / pageCount.toFloat() }, Modifier.fillMaxWidth())
            if (!searching && state.unread > 0) Text(stringResource(Res.string.pdf_search_scans, state.unread),
                Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        val list = rememberLazyListState()
        LaunchedEffect(state.current) {
            if (state.current >= 0 && list.layoutInfo.visibleItemsInfo.none { it.index == state.current }) list.scrollToItem(state.current)
        }
        LazyColumn(Modifier.weight(1f), state = list, contentPadding = PaddingValues(bottom = 12.dp)) {
            itemsIndexed(state.hits) { index, hit ->
                Column(Modifier.fillMaxWidth().background(if (index == state.current) colors.secondaryContainer else colors.surface.copy(alpha = 0f))
                    .clickable { onOpen(index) }.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text(stringResource(Res.string.pdf_page_number, hit.page + 1), style = MaterialTheme.typography.labelSmall, color = colors.primary)
                    Text(buildAnnotatedString {
                        if (hit.before.isNotEmpty()) append("${hit.before} ")
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = colors.primary)) { append(hit.match) }
                        if (hit.after.isNotEmpty()) append(" ${hit.after}")
                    }, Modifier.fillMaxWidth(), maxLines = 3, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall.merge(contentStyle(hit.match)).copy(fontSize = MaterialTheme.typography.bodySmall.fontSize))
                }
            }
        }
    }
}

@Composable
private fun PdfSearchSteps(enabled: Boolean, step: (Int) -> Unit) {
    IconButton({ step(-1) }, Modifier.size(36.dp), enabled) { Icon(Icons.Default.KeyboardArrowUp, stringResource(Res.string.pdf_search_previous)) }
    IconButton({ step(1) }, Modifier.size(36.dp), enabled) { Icon(Icons.Default.KeyboardArrowDown, stringResource(Res.string.pdf_search_next)) }
}

/** On a phone the result list closes to show the page; this bar steps through the results there. */
@Composable
internal fun PdfSearchBar(state: PdfSearchState, page: Int, onOpen: (Int) -> Unit, onList: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${state.query} · ${state.current + 1} / ${state.hits.size}", Modifier.weight(1f).clickable(onClick = onList).padding(vertical = 14.dp),
                maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
            PdfSearchSteps(state.hits.isNotEmpty()) { onOpen(state.next(it, page)) }
            IconButton(state::clear) { Icon(Icons.Default.Close, stringResource(Res.string.close)) }
        }
    }
}

@Composable
internal fun PdfOutlinePanel(items: List<PdfOutlineItem>?, page: Int, onPage: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize()) {
        Text(stringResource(Res.string.pdf_contents), Modifier.padding(horizontal = 16.dp, vertical = 12.dp), style = MaterialTheme.typography.titleSmall)
        when {
            items == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
            items.isEmpty() -> Text(stringResource(Res.string.pdf_contents_none), Modifier.padding(horizontal = 16.dp),
                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            else -> {
                val current = remember(items, page) { currentOutlineIndex(items, page) }
                val list = rememberLazyListState((current - 2).coerceAtLeast(0))
                LaunchedEffect(current) {
                    if (current >= 0 && list.layoutInfo.visibleItemsInfo.none { it.index == current }) list.scrollToItem((current - 2).coerceAtLeast(0))
                }
                // The indentation must be on the side where the titles start.
                val direction = if (items.count { isRtlText(it.title) } * 2 > items.size) LayoutDirection.Rtl else LayoutDirection.Ltr
                CompositionLocalProvider(LocalLayoutDirection provides direction) { LazyColumn(state = list, contentPadding = PaddingValues(bottom = 12.dp)) {
                    itemsIndexed(items) { index, item ->
                        val selected = index == current
                        val style = MaterialTheme.typography.bodyMedium
                        Row(Modifier.fillMaxWidth().background(if (selected) colors.secondaryContainer else colors.surface.copy(alpha = 0f))
                            .clickable(enabled = item.page != null) { item.page?.let(onPage) }
                            .padding(start = 16.dp + 14.dp * item.level.coerceAtMost(5), end = 12.dp, top = 7.dp, bottom = 7.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(item.title, Modifier.weight(1f), style = style.merge(contentStyle(item.title)).copy(fontSize = style.fontSize, lineHeight = style.lineHeight),
                                fontWeight = if (item.level == 0) FontWeight.Medium else null)
                            item.page?.let { Text("${it + 1}", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant) }
                        }
                    }
                } }
            }
        }
    }
}
