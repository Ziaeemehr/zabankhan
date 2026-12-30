package com.ziaee.zabankhan.pdf

import android.content.ClipData
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.graphics.blend.BlendMode
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import java.io.File

@Composable internal actual fun rememberPdfShare(): (String, Map<Int, List<InkStroke>>, (InkStroke) -> Color) -> Unit {
    val context = LocalContext.current
    return remember(context) { { path, ink, color ->
        // Reuse the registered cache provider; the source may live outside its exposed root.
        val name = File(path).nameWithoutExtension.ifBlank { "document" }
        val dir = File(context.cacheDir, "backups/pdf-share").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val exported = File(dir, if (ink.isEmpty()) "$name.pdf" else "$name-annotated.pdf")
        if (ink.isEmpty()) File(path).copyTo(exported, overwrite = true)
        else {
            PDFBoxResourceLoader.init(context.applicationContext)
            // shortcut: runs on the UI thread; move to a coroutine if large PDFs freeze the share tap.
            writeInkedPdf(File(path), exported, ink, color)
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.backupfiles", exported)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri("", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, null))
    } }
}

/** Draws strokes into each page's content as vector paths; text and the original pages stay intact. */
private fun writeInkedPdf(source: File, target: File, ink: Map<Int, List<InkStroke>>, color: (InkStroke) -> Color) {
    PDDocument.load(source, com.tom_roush.pdfbox.io.MemoryUsageSetting.setupTempFileOnly()).use { document ->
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
