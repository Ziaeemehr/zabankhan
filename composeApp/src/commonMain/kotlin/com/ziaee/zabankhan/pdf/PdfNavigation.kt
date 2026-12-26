package com.ziaee.zabankhan.pdf

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardReturn
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import com.ziaee.zabankhan.resources.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt
import com.ziaee.zabankhan.ui.IconButton
import com.ziaee.zabankhan.ui.Icon

/** Page number, slider and page size, always in reach under the document on a computer. */
@Composable
internal fun PdfPageBar(
    page: Int, pageCount: Int, percent: Int, fitsPage: Boolean, backPage: Int?,
    onPage: (Int) -> Unit, onZoom: (Float) -> Unit, onFit: (page: Boolean) -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val roomy = maxWidth >= 640.dp
            Row(Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                BarButton(Icons.Default.ChevronLeft, stringResource(Res.string.pdf_previous_page), page > 0) { onPage(page - 1) }
                PageNumberField(page, pageCount, onPage)
                Text("/ $pageCount", Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                BarButton(Icons.Default.ChevronRight, stringResource(Res.string.pdf_next_page), page < pageCount - 1) { onPage(page + 1) }
                backPage?.let { previous ->
                    TextButton(onClick = { onPage(previous) }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardReturn, stringResource(Res.string.pdf_back_to_page, previous + 1), Modifier.size(16.dp))
                        Text("${previous + 1}", Modifier.padding(start = 4.dp), style = MaterialTheme.typography.labelMedium)
                    }
                }
                Box(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                    if (pageCount > 1) PageSlider(page, pageCount, onPage)
                }
                BarButton(Icons.Default.Remove, stringResource(Res.string.pdf_zoom_out)) { onZoom(1f / 1.25f) }
                if (roomy) Text("$percent%", Modifier.width(44.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium)
                BarButton(Icons.Default.Add, stringResource(Res.string.pdf_zoom_in)) { onZoom(1.25f) }
                BarButton(if (fitsPage) Icons.Default.WidthFull else Icons.Default.FitScreen,
                    stringResource(if (fitsPage) Res.string.pdf_fit_width else Res.string.pdf_fit_page)) { onFit(!fitsPage) }
            }
        }
    }
}

@Composable
private fun BarButton(icon: ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    IconButton(onClick, Modifier.size(36.dp), enabled = enabled) { Icon(icon, label, Modifier.size(20.dp)) }
}

@Composable
private fun PageNumberField(page: Int, pageCount: Int, onPage: (Int) -> Unit) {
    val focus = LocalFocusManager.current
    val label = stringResource(Res.string.pdf_go_to_page)
    var focused by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf(TextFieldValue()) }
    LaunchedEffect(page, focused) {
        val number = "${page + 1}"
        input = TextFieldValue(number, if (focused) TextRange(0, number.length) else TextRange(number.length))
    }
    val colors = MaterialTheme.colorScheme
    BasicTextField(
        input, { value -> if (value.text.length <= 6 && value.text.all(Char::isDigit)) input = value },
        Modifier.width(56.dp).onFocusChanged { focused = it.isFocused }.semantics { contentDescription = label }
            .border(1.dp, if (focused) colors.primary else colors.outlineVariant, RoundedCornerShape(8.dp))
            .padding(vertical = 5.dp, horizontal = 6.dp),
        singleLine = true,
        textStyle = MaterialTheme.typography.labelLarge.copy(color = colors.onSurface, textAlign = TextAlign.Center),
        cursorBrush = SolidColor(colors.primary),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
        keyboardActions = KeyboardActions(onGo = {
            input.text.toIntOrNull()?.let { onPage((it - 1).coerceIn(0, pageCount - 1)) }
            focus.clearFocus()
        }),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PageSlider(page: Int, pageCount: Int, onPage: (Int) -> Unit) {
    var dragged by remember { mutableStateOf<Float?>(null) }
    val label = stringResource(Res.string.pdf_go_to_page)
    val interactions = remember { MutableInteractionSource() }
    Slider(
        value = dragged ?: page.toFloat(),
        onValueChange = { dragged = it },
        onValueChangeFinished = { dragged?.let { onPage(it.roundToInt()) }; dragged = null },
        valueRange = 0f..(pageCount - 1).toFloat(),
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
        interactionSource = interactions,
        thumb = {
            Box(contentAlignment = Alignment.Center) {
                Box(Modifier.size(16.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
                // The target page shows above the thumb while it moves; the document follows on release.
                dragged?.let {
                    val lift = with(LocalDensity.current) { 30.dp.roundToPx() }
                    Popup(Alignment.TopCenter, IntOffset(0, -lift)) {
                        Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.inverseSurface) {
                            Text("${it.roundToInt() + 1}", Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        },
        track = { SliderDefaults.Track(it, Modifier.height(4.dp), drawStopIndicator = null, thumbTrackGapSize = 0.dp) },
    )
}

/** Scrollbar over the whole document; dragging it shows the page number. */
@Composable
internal fun PdfScrollbar(list: LazyListState, page: Int, pageCount: Int, modifier: Modifier = Modifier) {
    var trackHeight by remember { mutableIntStateOf(0) }
    var dragged by remember { mutableStateOf<Float?>(null) }
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val visible by remember(list) { derivedStateOf {
        val info = list.layoutInfo
        info.visibleItemsInfo.sumOf { item ->
            val shown = minOf(item.offset + item.size, info.viewportEndOffset) - maxOf(item.offset, info.viewportStartOffset)
            (shown.coerceAtLeast(0) / item.size.coerceAtLeast(1).toFloat()).toDouble()
        }.toFloat()
    } }
    val position by remember(list, pageCount) { derivedStateOf {
        val first = list.layoutInfo.visibleItemsInfo.firstOrNull()
        when {
            first == null || !list.canScrollBackward -> 0f
            !list.canScrollForward -> 1f
            else -> pdfScrollFraction(first.index, -first.offset.toFloat() / first.size.coerceAtLeast(1), visible, pageCount)
        }
    } }
    if (visible >= pageCount) return
    val density = LocalDensity.current
    val thumbHeight = with(density) { maxOf(40.dp.toPx(), trackHeight * visible / pageCount) }.coerceAtMost(trackHeight.toFloat().coerceAtLeast(1f))
    val room = (trackHeight - thumbHeight).coerceAtLeast(1f)
    val latest by rememberUpdatedState { top: Float ->
        val fraction = (top / room).coerceIn(0f, 1f)
        dragged = fraction
        val (target, hidden) = pdfScrollTarget(fraction, visible, pageCount)
        val size = list.layoutInfo.visibleItemsInfo.let { items -> items.firstOrNull { it.index == target } ?: items.firstOrNull() }?.size ?: 0
        list.requestScrollToItem(target, (hidden * size).toInt())
    }
    val geometry by rememberUpdatedState(position * room to thumbHeight)
    Box(modifier.width(14.dp).fillMaxHeight().onSizeChanged { trackHeight = it.height }.hoverable(interactions)
        .pointerInput(pageCount) {
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                val (top, height) = geometry
                // Pressing the track jumps there; pressing the thumb keeps the point that was taken hold of.
                val grip = if (down.position.y in top..(top + height)) down.position.y - top else height / 2
                try {
                    if (grip == height / 2) latest(down.position.y - grip)
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        change.consume()
                        if (!change.pressed) break
                        latest(change.position.y - grip)
                    }
                } finally { dragged = null }
            }
        }) {
        val top = ((dragged ?: position) * room).roundToInt()
        val active = hovered || dragged != null
        Box(Modifier.offset { IntOffset(0, top) }.align(Alignment.TopCenter).padding(vertical = 2.dp)
            .size(width = if (active) 10.dp else 6.dp, height = with(density) { thumbHeight.toDp() } - 4.dp)
            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (active) .7f else .4f), CircleShape))
        if (dragged != null) Surface(
            Modifier.align(Alignment.TopStart).wrapContentSize(Alignment.TopEnd, unbounded = true)
                .offset { IntOffset(-20.dp.roundToPx(), top + (thumbHeight / 2).toInt() - 16.dp.roundToPx()) },
            shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.inverseSurface,
        ) {
            Text("${page + 1} / $pageCount", Modifier.padding(horizontal = 10.dp, vertical = 6.dp), maxLines = 1, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** Small pictures of the pages; a click opens the page. */
@Composable
internal fun PdfThumbnails(handle: PdfDocumentHandle, layout: PdfPageWords, page: Int, onPage: (Int) -> Unit) {
    val list = rememberLazyListState((page - 1).coerceAtLeast(0))
    val images = remember(handle) { LinkedHashMap<Int, ImageBitmap>() }
    LaunchedEffect(page) {
        val info = list.layoutInfo
        val shown = info.visibleItemsInfo.any { it.index == page && it.offset >= info.viewportStartOffset && it.offset + it.size <= info.viewportEndOffset }
        if (!shown && !list.isScrollInProgress) list.scrollToItem((page - 1).coerceAtLeast(0))
    }
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.width(136.dp).fillMaxHeight(), color = colors.surfaceContainerLow) {
        LazyColumn(state = list, contentPadding = PaddingValues(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(handle.pageCount, key = { it }) { index ->
                val current = index == page
                val label = stringResource(Res.string.pdf_page_indicator, index + 1, handle.pageCount)
                var image by remember(handle) { mutableStateOf(images[index]) }
                val width = with(LocalDensity.current) { 100.dp.roundToPx() }
                LaunchedEffect(handle, width) {
                    if (image != null) return@LaunchedEffect
                    // Pages that only flash past are never drawn.
                    delay(150)
                    try {
                        image = handle.renderPage(index, width).also {
                            images[index] = it
                            if (images.size > 80) images.remove(images.keys.first())
                        }
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { /* The page itself reports a damaged file; the thumbnail stays blank. */ }
                }
                Column(Modifier.fillMaxWidth().clickable { onPage(index) }.semantics { contentDescription = label },
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.width(100.dp).aspectRatio(1f / (layout.aspects[index] ?: 1.414f))
                        .border(if (current) 2.dp else 1.dp, if (current) colors.primary else colors.outlineVariant)
                        .padding(if (current) 2.dp else 1.dp).background(colors.surface)) {
                        image?.let { Image(it, null, Modifier.fillMaxSize()) }
                    }
                    Text("${index + 1}", Modifier.padding(top = 2.dp), style = MaterialTheme.typography.labelSmall,
                        color = if (current) colors.primary else colors.onSurfaceVariant)
                }
            }
        }
    }
}
