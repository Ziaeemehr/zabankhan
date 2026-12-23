package com.ziaee.zabankhan.pdf

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlin.math.abs

internal data class PdfVisiblePage(val index: Int, val offset: Int, val size: Int)
internal fun pageAtCentre(pages: List<PdfVisiblePage>, viewportStart: Int, viewportEnd: Int): Int? {
    val centre = (viewportStart + viewportEnd) / 2f
    return pages.minByOrNull {
        when {
            centre < it.offset -> it.offset - centre
            centre > it.offset + it.size -> centre - it.offset - it.size
            else -> 0f
        }
    }?.index
}

/**
 * Zoom is a transform: pages stay laid out at screen width and their drawing is scaled by [zoom]
 * from the top-left corner and moved by [pan] (screen px, never positive), like a photo viewer.
 */
internal data class PdfView(val zoom: Float, val pan: Offset)

/** Keeps the scaled drawing covering the viewport. */
internal fun clampPan(zoom: Float, pan: Offset, viewport: Size): Offset = Offset(
    pan.x.coerceIn(-(zoom - 1f) * viewport.width, 0f), pan.y.coerceIn(-(zoom - 1f) * viewport.height, 0f))

/**
 * One pinch event: the content under the previous centroid ends up under the moved centroid.
 * Returns the new view and the vertical screen px the pan could not absorb; the caller scrolls
 * the page list by that amount instead.
 */
internal fun pinchView(view: PdfView, factor: Float, centroid: Offset, move: Offset, viewport: Size): Pair<PdfView, Float> {
    val zoom = (view.zoom * factor).coerceIn(1f, 4f)
    val wanted = centroid + move - (centroid - view.pan) * (zoom / view.zoom)
    val pan = clampPan(zoom, wanted, viewport)
    return PdfView(zoom, pan) to (wanted.y - pan.y)
}

internal const val PDF_MIN_PAGE_SCALE = .25f

/** Page width as a part of the viewport that shows one whole page. */
internal fun fitPageScale(viewport: Size, aspect: Float): Float =
    if (viewport.width <= 0f || viewport.height <= 0f || aspect <= 0f) 1f
    else (viewport.height / (viewport.width * aspect)).coerceIn(PDF_MIN_PAGE_SCALE, 1f)

/**
 * Splits a zoom step between the page width in the layout ([page], 1 = the full viewport width) and the drawing
 * transform ([zoom], never below 1). Returns the new page width and the factor left for the transform.
 */
internal fun splitZoom(page: Float, zoom: Float, factor: Float): Pair<Float, Float> {
    if (factor > 1f) {
        if (zoom > 1f || page >= 1f) return page to factor
        val grown = (page * factor).coerceAtMost(1f)
        return grown to page * factor / grown
    }
    if (zoom * factor >= 1f) return page to factor
    val left = 1f / zoom
    return (page * factor / left).coerceIn(PDF_MIN_PAGE_SCALE, 1f) to left
}

/** Position in the document from 0 (first page at the top) to 1 (end of the last page), for the scrollbar. */
internal fun pdfScrollFraction(firstPage: Int, hiddenPart: Float, visiblePages: Float, pageCount: Int): Float {
    val range = pageCount - visiblePages
    return if (range <= 0f) 0f else ((firstPage + hiddenPart) / range).coerceIn(0f, 1f)
}

/** The page at the top of the screen, with the hidden part of it, for a scrollbar position. */
internal fun pdfScrollTarget(fraction: Float, visiblePages: Float, pageCount: Int): Pair<Int, Float> {
    val position = (fraction.coerceIn(0f, 1f) * (pageCount - visiblePages).coerceAtLeast(0f))
    val page = position.toInt().coerceIn(0, (pageCount - 1).coerceAtLeast(0))
    return page to position - page
}
