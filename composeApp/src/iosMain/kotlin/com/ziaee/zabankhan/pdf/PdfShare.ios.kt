@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package com.ziaee.zabankhan.pdf

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGPDFPageGetBoxRect
import platform.CoreGraphics.CGPointMake
import platform.CoreGraphics.CGRectIntersection
import platform.CoreGraphics.CGRectIsEmpty
import platform.CoreGraphics.kCGPDFCropBox
import platform.CoreGraphics.kCGPDFMediaBox
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.PDFKit.PDFAnnotation
import platform.PDFKit.PDFAnnotationSubtypeInk
import platform.PDFKit.PDFBorder
import platform.PDFKit.addBezierPath
import platform.PDFKit.PDFDocument
import platform.PDFKit.PDFPage
import platform.PDFKit.kPDFDisplayBoxCropBox
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIBezierPath
import platform.UIKit.UIColor
import platform.UIKit.UIViewController
import platform.UIKit.popoverPresentationController

@Composable internal actual fun rememberPdfShare(): (String, Map<Int, List<InkStroke>>, (InkStroke) -> Color) -> Unit = remember { { path, ink, color ->
    val url = if (ink.isEmpty()) NSURL.fileURLWithPath(path) else annotatedCopy(path, ink, color)
    val controller = UIActivityViewController(listOf(url), null)
    var presenter: UIViewController? = UIApplication.sharedApplication.keyWindow?.rootViewController
    while (presenter?.presentedViewController != null) presenter = presenter?.presentedViewController
    presenter?.let {
        controller.popoverPresentationController?.sourceView = it.view
        controller.popoverPresentationController?.sourceRect = it.view.bounds
        it.presentViewController(controller, true, null)
    }
} }

// Read the unrotated crop rectangle from the underlying PDF, in annotation page space.
internal fun PDFPage.inkCropBounds() = pageRef?.let { pdfPage ->
    val media = CGPDFPageGetBoxRect(pdfPage, kCGPDFMediaBox)
    val crop = CGRectIntersection(CGPDFPageGetBoxRect(pdfPage, kCGPDFCropBox), media)
    if (CGRectIsEmpty(crop)) media else crop
} ?: boundsForBox(kPDFDisplayBoxCropBox)

/** Copy of the PDF with each stroke as a real ink annotation, so other readers can still edit or remove it. */
private fun annotatedCopy(path: String, ink: Map<Int, List<InkStroke>>, color: (InkStroke) -> Color): NSURL {
    val document = PDFDocument(NSURL.fileURLWithPath(path))
    for ((index, strokes) in ink) {
        val page = document.pageAtIndex(index.toULong()) ?: continue
        val bounds = page.inkCropBounds()
        val geometry = bounds.useContents { PdfInkExportGeometry(size.width, size.height, page.rotation.toInt()) }
        for (stroke in strokes) {
            // Ink paths are relative to the annotation bounds.
            val bezier = UIBezierPath()
            val p = stroke.points
            fun point(x: Float, y: Float) = CGPointMake(geometry.x(x, y), geometry.y(x, y))
            fun point(i: Int) = point(p[i], p[i + 1])
            bezier.moveToPoint(point(0))
            if (p.size == 2) bezier.addLineToPoint(point(0))
            else if (p.size == 4) bezier.addLineToPoint(point(2))
            else {
                inkCurveSegments(p).forEach { s ->
                    bezier.addQuadCurveToPoint(point(s.endX, s.endY), point(s.controlX, s.controlY))
                }
                bezier.addLineToPoint(point(p.size - 2))
            }
            val annotation = PDFAnnotation(bounds, PDFAnnotationSubtypeInk, null)
            annotation.border = PDFBorder().apply { lineWidth = stroke.width * geometry.displayedWidth }
            val c = color(stroke)
            annotation.color = UIColor(red = c.red.toDouble(), green = c.green.toDouble(), blue = c.blue.toDouble(), alpha = c.alpha.toDouble())
            annotation.addBezierPath(bezier)
            page.addAnnotation(annotation)
        }
    }
    val name = path.substringAfterLast('/').removeSuffix(".pdf").ifBlank { "document" }
    val out = NSTemporaryDirectory() + "$name-annotated.pdf"
    check(document.writeToFile(out)) { "PDF export failed" }
    return NSURL.fileURLWithPath(out)
}
