package com.ziaee.zabankhan.pdf

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import com.ziaee.zabankhan.files.saveDesktopFile
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.graphics.blend.BlendMode
import org.apache.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import java.io.File

@Composable
internal actual fun rememberPdfShare(): (String, Map<Int, List<InkStroke>>, (InkStroke) -> Color) -> Unit = remember {
    { path, ink, color ->
        val source = File(path)
        val name = if (ink.isEmpty()) source.name else "${source.nameWithoutExtension}-annotated.pdf"
        saveDesktopFile(name) { target ->
            if (ink.isEmpty()) source.copyTo(target, overwrite = true)
            else writeInkedPdf(source, target, ink, color)
        }
    }
}

/** Draws strokes into each page's content as vector paths; text and the original pages stay intact. */
private fun writeInkedPdf(source: File, target: File, ink: Map<Int, List<InkStroke>>, color: (InkStroke) -> Color) {
    PDDocument.load(source, org.apache.pdfbox.io.MemoryUsageSetting.setupTempFileOnly()).use { document ->
        for ((index, strokes) in ink) {
            if (index !in 0 until document.numberOfPages) continue
            val page = document.getPage(index)
            val box = page.cropBox
            val geometry = PdfInkExportGeometry(box.width.toDouble(), box.height.toDouble(), page.rotation)
            fun x(u: Float, v: Float) = (box.lowerLeftX + geometry.x(u, v)).toFloat()
            fun y(u: Float, v: Float) = (box.lowerLeftY + geometry.y(u, v)).toFloat()
            PDPageContentStream(document, page, PDPageContentStream.AppendMode.APPEND, true, true).use { out ->
                for (stroke in strokes) {
                    val c = color(stroke)
                    out.saveGraphicsState()
                    out.setGraphicsStateParameters(PDExtendedGraphicsState().apply {
                        strokingAlphaConstant = c.alpha
                        if (stroke.highlighter) blendMode = BlendMode.MULTIPLY
                    })
                    out.setStrokingColor(c.red, c.green, c.blue)
                    out.setLineWidth((stroke.width * geometry.displayedWidth).toFloat())
                    out.setLineCapStyle(1); out.setLineJoinStyle(1)
                    val p = stroke.points
                    out.moveTo(x(p[0], p[1]), y(p[0], p[1]))
                    when (p.size) {
                        2 -> out.lineTo(x(p[0], p[1]), y(p[0], p[1]))
                        4 -> out.lineTo(x(p[2], p[3]), y(p[2], p[3]))
                        else -> {
                            var cx = p[0]; var cy = p[1]
                            inkCurveSegments(p).forEach { s ->
                                // Quadratic to cubic: controls at 2/3 toward the quadratic control point.
                                val firstX = cx + 2f / 3f * (s.controlX - cx)
                                val firstY = cy + 2f / 3f * (s.controlY - cy)
                                val secondX = s.endX + 2f / 3f * (s.controlX - s.endX)
                                val secondY = s.endY + 2f / 3f * (s.controlY - s.endY)
                                out.curveTo(
                                    x(firstX, firstY), y(firstX, firstY),
                                    x(secondX, secondY), y(secondX, secondY),
                                    x(s.endX, s.endY), y(s.endX, s.endY),
                                )
                                cx = s.endX; cy = s.endY
                            }
                            out.lineTo(x(p[p.size - 2], p.last()), y(p[p.size - 2], p.last()))
                        }
                    }
                    out.stroke()
                    out.restoreGraphicsState()
                }
            }
        }
        document.save(target)
    }
}
