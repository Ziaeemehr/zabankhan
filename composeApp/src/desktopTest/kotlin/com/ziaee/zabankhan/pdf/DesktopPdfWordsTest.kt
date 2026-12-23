package com.ziaee.zabankhan.pdf

import androidx.compose.ui.graphics.toComposeImageBitmap
import com.ziaee.zabankhan.data.DesktopOs
import java.io.File
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class DesktopPdfWordsTest {
    @Test fun rebasesPathsFromWindowsAndUnixProfiles() {
        assertEquals("/new/pdfs/report.pdf", rebasePdfPath("C:\\old\\pdfs\\report.pdf", "/new"))
        assertEquals("C:\\new\\pdfs\\report.pdf", rebasePdfPath("/old/pdfs/report.pdf", "C:\\new"))
    }

    @Test fun readsScannedTextWithTheMacsOwnRecognition() = runTest {
        if (DesktopOs.current != DesktopOs.MAC) return@runTest
        val scan = java.awt.image.BufferedImage(900, 200, java.awt.image.BufferedImage.TYPE_INT_RGB)
        val centers = mutableListOf<Float>()
        scan.createGraphics().apply {
            color = java.awt.Color.WHITE; fillRect(0, 0, 900, 200)
            color = java.awt.Color.BLACK; font = java.awt.Font("Helvetica", java.awt.Font.PLAIN, 60)
            drawString("Bonjour tout le monde", 40, 120)
            centers += listOf("Bonjour", " tout", " le", " monde").runningFold("") { line, word -> line + word }
                .zipWithNext { before, after -> 40f + (fontMetrics.stringWidth("$before ") + fontMetrics.stringWidth(after)) / 2f }
            dispose()
        }
        val words = createOcrEngine().recognizeWords(scan.toComposeImageBitmap(), "fr")
        assertEquals(listOf("Bonjour", "tout", "le", "monde"), words.map { it.text })
        assertEquals(words, centers.map { hitTestWord(words, it / 900, 100f / 200) }, "$centers")
    }

    @Test fun readsNestedTableOfContents() = runTest {
        val file = File.createTempFile("zabankhan-outline-", ".pdf")
        try {
            PDDocument().use { pdf ->
                repeat(3) { pdf.addPage(PDPage()) }
                fun item(name: String, page: Int?) = PDOutlineItem().apply { title = name; page?.let { setDestination(pdf.getPage(it)) } }
                val outline = PDDocumentOutline().also { pdf.documentCatalog.documentOutline = it }
                val part = item("Partie", 0).also(outline::addLast)
                part.addLast(item("Chapitre 1", 1)); part.addLast(item("Sans page", null))
                outline.addLast(item("Fin", 2))
                pdf.save(file)
            }
            val document = openPdf(file.absolutePath)
            try {
                assertEquals(listOf(PdfOutlineItem("Partie", 0, 0), PdfOutlineItem("Chapitre 1", 1, 1),
                    PdfOutlineItem("Sans page", null, 1), PdfOutlineItem("Fin", 2, 0)), document.outline())
            } finally { document.close() }
        } finally { file.delete() }
        Unit
    }

    @Test fun extractsWordsWithNormalizedBoxes() = runTest {
        val file = File.createTempFile("zabankhan-pdf-", ".pdf")
        try {
            requireNotNull(javaClass.getResourceAsStream("/fr-sample.pdf")).use { source ->
                file.outputStream().use { source.copyTo(it) }
            }
            val document = openPdf(file.absolutePath)
            try {
                val words = document.words(0)
                val word = assertNotNull(words.firstOrNull {
                    it.text.startsWith("appartement") || it.text == "L'appartement"
                }, "Words: ${words.map { it.text }}")
                assertTrue(word.rect.top in 0.05f..0.12f && word.rect.right > word.rect.left, "Box: ${word.rect}")
            } finally { document.close() }
        } finally { file.delete() }
        Unit
    }
}
