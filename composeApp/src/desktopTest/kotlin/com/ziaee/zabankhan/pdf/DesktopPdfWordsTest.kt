package com.ziaee.zabankhan.pdf

import java.io.File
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
