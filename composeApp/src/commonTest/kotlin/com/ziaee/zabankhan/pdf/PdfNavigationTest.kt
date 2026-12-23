package com.ziaee.zabankhan.pdf

import androidx.compose.ui.geometry.Size
import kotlin.test.*

class PdfNavigationTest {
    private fun stroke(x: Float) = InkStroke("primary", .002f, listOf(x, x, x + .1f, x))

    @Test fun undoRestoresErasedStrokesOnTheirOwnPage() {
        val history = PdfInkHistory()
        history.record(2, emptyList(), listOf(stroke(.1f)))
        history.record(5, listOf(stroke(.2f), stroke(.3f)), listOf(stroke(.3f)))
        assertEquals(5 to listOf(stroke(.2f), stroke(.3f)), history.undo())
        assertEquals(2 to emptyList(), history.undo())
        assertNull(history.undo())
        assertEquals(2 to listOf(stroke(.1f)), history.redo())
        assertTrue(history.canRedo)
    }

    @Test fun drawingAfterUndoDropsRedo() {
        val history = PdfInkHistory()
        history.record(0, emptyList(), listOf(stroke(.1f)))
        history.undo()
        history.record(0, emptyList(), listOf(stroke(.4f)))
        assertFalse(history.canRedo)
        assertEquals(0 to emptyList(), history.undo())
    }

    @Test fun zoomChangesPageWidthBelowFullWidthAndTheDrawingAbove() {
        assertEquals(.75f to 1f, splitZoom(.6f, 1f, 1.25f))
        val (wide, rest) = splitZoom(.9f, 1f, 1.25f)
        assertEquals(1f, wide); assertEquals(1.125f, rest, .001f)
        // Zooming out first undoes the drawing zoom, then narrows the page.
        assertEquals(1f to .8f, splitZoom(1f, 2f, .8f))
        // An unchanged page width must be exactly equal, or the reader would leave the zoomed view.
        for (page in listOf(.7f, .3333f, .81f)) assertEquals(page, splitZoom(page, 2.3f, 1f / 1.1f).first)
        val (narrow, left) = splitZoom(1f, 1.1f, .8f)
        assertEquals(.88f, narrow, .001f); assertEquals(1f, 1.1f * left, .001f)
        assertEquals(PDF_MIN_PAGE_SCALE, splitZoom(.3f, 1f, .5f).first)
    }

    @Test fun wholePageFitsTheWindow() {
        assertEquals(.5f, fitPageScale(Size(1000f, 700f), 1.4f), .001f)
        assertEquals(1f, fitPageScale(Size(400f, 900f), 1.4f))
        assertEquals(1f, fitPageScale(Size.Zero, 1.4f))
    }

    @Test fun scrollbarPositionAndTargetAgree() {
        for (fraction in listOf(0f, .25f, .6f, 1f)) {
            val (page, hidden) = pdfScrollTarget(fraction, 1.5f, 40)
            assertEquals(fraction, pdfScrollFraction(page, hidden, 1.5f, 40), .001f)
        }
        assertEquals(38, pdfScrollTarget(1f, 1.5f, 40).first)
        assertEquals(0f, pdfScrollFraction(0, .2f, 3f, 2))
        assertEquals(0 to 0f, pdfScrollTarget(.7f, 3f, 2))
    }
}
