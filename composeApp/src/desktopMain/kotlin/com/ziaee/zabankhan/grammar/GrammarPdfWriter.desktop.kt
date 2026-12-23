package com.ziaee.zabankhan.grammar

import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.common.PDRectangle
import java.awt.Font
import java.awt.font.FontRenderContext
import java.awt.font.LineBreakMeasurer
import java.awt.font.TextAttribute
import java.awt.font.TextLayout
import java.awt.geom.AffineTransform
import java.awt.geom.PathIterator
import java.io.File
import java.text.AttributedString

private const val margin = 44f
private val page = PDRectangle.A4
private val lineEnd = page.height - margin - 32f
private val contentWidth = page.width - 2 * margin
private val fontContext = FontRenderContext(null, true, true)

internal fun writeGrammarPdf(blocks: List<GrammarPdfBlock>, appName: String, target: File) {
    val typeface = requireNotNull(GrammarPdfBlock::class.java.getResourceAsStream("/desktop-grammar.ttf"))
        .use { Font.createFont(Font.TRUETYPE_FONT, it) }
    fun layout(value: GrammarPdfText, width: Float, size: Float, bold: Boolean = false): List<TextLayout> {
        val text = value.text.ifBlank { " " }.let { if (value.isRtl) it.replace('→', '←') else it }
        val styled = AttributedString(text)
        val regular = typeface.deriveFont(size)
        val heavy = regular.deriveFont(Font.BOLD)
        styled.addAttribute(TextAttribute.FONT, if (bold) heavy else regular)
        styled.addAttribute(TextAttribute.RUN_DIRECTION,
            if (value.isRtl) TextAttribute.RUN_DIRECTION_RTL else TextAttribute.RUN_DIRECTION_LTR)
        value.bold.filter { it.first >= 0 && it.last < text.length && !it.isEmpty() }.forEach {
            styled.addAttribute(TextAttribute.FONT, heavy, it.first, it.last + 1)
        }
        val iterator = styled.iterator
        val measurer = LineBreakMeasurer(iterator, fontContext)
        return buildList {
            while (measurer.position < iterator.endIndex) {
                val newline = text.indexOf('\n', measurer.position).takeIf { it >= 0 } ?: text.length
                if (newline == measurer.position) {
                    add(TextLayout(" ", regular, fontContext))
                    measurer.position++
                } else {
                    add(measurer.nextLayout(width.coerceAtLeast(1f), newline, false))
                    if (measurer.position == newline && newline < text.length) measurer.position++
                }
            }
        }
    }

    PDDocument().use { document ->
        var stream: PDPageContentStream? = null
        var y = margin
        fun finish() {
            val out = stream ?: return
            try {
                val footer = TextLayout(appName.ifBlank { "Zabankhan" }, typeface.deriveFont(8f), fontContext)
                out.drawText(footer, margin, page.height - margin)
                val number = TextLayout(document.numberOfPages.toString(), typeface.deriveFont(8f), fontContext)
                out.drawText(number, page.width - margin - number.advance, page.height - margin)
            } finally { out.close(); stream = null }
        }
        fun space(height: Float): PDPageContentStream {
            if (y + height > lineEnd) finish()
            stream?.let { return it }
            val sheet = PDPage(page)
            document.addPage(sheet)
            y = margin
            return PDPageContentStream(document, sheet).also { stream = it }
        }
        fun TextLayout.height() = (ascent + descent + leading) * 1.15f
        fun flow(value: GrammarPdfText, size: Float, indent: Float = 0f, bold: Boolean = false) {
            val width = contentWidth - 2 * indent
            val lines = layout(value, width, size, bold)
            if (bold) space(lines.first().height() + 24f)
            for (line in lines) {
                val out = space(line.height())
                val x = margin + indent + if (value.isRtl) width - line.advance else 0f
                out.drawText(line, x, y + line.ascent)
                y += line.height()
            }
            y += 6f
        }
        try {
            for (block in blocks) when (block) {
                is GrammarPdfBlock.Heading -> flow(GrammarPdfText(block.text), if (block.level == 1) 18f else 13f, bold = true)
                is GrammarPdfBlock.Paragraph -> flow(block.text, 11f, if (block.quote) 10f else 0f)
                is GrammarPdfBlock.Table -> {
                    val columns = block.header.size
                    if (columns == 0) continue
                    val width = contentWidth / columns
                    val rtl = block.header.any { it.isRtl } || block.rows.any { it.firstOrNull()?.isRtl == true }
                    for ((rowIndex, row) in (listOf(block.header) + block.rows).withIndex()) {
                        val cells = List(columns) { row.getOrElse(it) { GrammarPdfText("") } }
                        val lines = cells.map { layout(it, width - 10f, 9.5f, rowIndex == 0) }
                        for (index in 0 until lines.maxOf(List<TextLayout>::size)) {
                            val height = lines.mapNotNull { it.getOrNull(index)?.height() }.max() + 4f
                            val out = space(height)
                            for (column in cells.indices) {
                                val x = margin + (if (rtl) columns - 1 - column else column) * width
                                out.setStrokingColor(.78f, .78f, .78f)
                                out.addRect(x, page.height - y - height, width, height)
                                out.stroke()
                                lines[column].getOrNull(index)?.let { line ->
                                    val offset = if (cells[column].isRtl) width - 5f - line.advance else 5f
                                    out.drawText(line, x + offset, y + line.ascent + 2f)
                                }
                            }
                            y += height
                        }
                    }
                    y += 8f
                }
            }
            space(0f)
        } finally { finish() }
        document.save(target)
    }
}

/** AWT shapes and reorders mixed-script text before PDFBox writes its vector outlines. */
private fun PDPageContentStream.drawText(text: TextLayout, x: Float, baseline: Float) {
    val transform = AffineTransform.getTranslateInstance(x.toDouble(), (page.height - baseline).toDouble())
    transform.scale(1.0, -1.0)
    val path = text.getOutline(transform).getPathIterator(null)
    val points = FloatArray(6)
    var x0 = 0f
    var y0 = 0f
    if (path.isDone) return
    while (!path.isDone) {
        when (path.currentSegment(points)) {
            PathIterator.SEG_MOVETO -> { x0 = points[0]; y0 = points[1]; moveTo(x0, y0) }
            PathIterator.SEG_LINETO -> { x0 = points[0]; y0 = points[1]; lineTo(x0, y0) }
            PathIterator.SEG_QUADTO -> {
                curveTo(x0 + 2f / 3 * (points[0] - x0), y0 + 2f / 3 * (points[1] - y0),
                    points[2] + 2f / 3 * (points[0] - points[2]), points[3] + 2f / 3 * (points[1] - points[3]),
                    points[2], points[3])
                x0 = points[2]; y0 = points[3]
            }
            PathIterator.SEG_CUBICTO -> {
                curveTo(points[0], points[1], points[2], points[3], points[4], points[5])
                x0 = points[4]; y0 = points[5]
            }
            PathIterator.SEG_CLOSE -> closePath()
        }
        path.next()
    }
    fill()
}
