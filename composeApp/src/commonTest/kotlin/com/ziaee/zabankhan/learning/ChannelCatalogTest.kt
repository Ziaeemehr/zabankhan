package com.ziaee.zabankhan.learning

import kotlin.test.Test
import kotlin.test.assertEquals

class ChannelCatalogTest {
    private val json = """{"schemaVersion":1,"channel":"sorbonne_fr","entries":[
        {"id":"sorbonne.1","title":"Le Journal de Mickey 1 Mai 2025","series":"Le Journal de Mickey","category":"magazines","subcategory":"children","level":"A2","fileType":"pdf","sizeBytes":5242880,"date":"2025-05-01","messageId":1,"url":"https://t.me/sorbonne_fr/1"},
        {"id":"sorbonne.2","title":"Écoute N°13","series":"Écoute","category":"fle","subcategory":"magazine","messageId":2,"url":"https://t.me/sorbonne_fr/2"},
        {"id":"sorbonne.3","title":"Bad","series":"Bad","category":"magazines","messageId":3,"url":"http://evil.example/3"}]}"""

    @Test
    fun parsesOnlyTelegramLinks() {
        val items = parseChannelCatalog(json)
        assertEquals(listOf("sorbonne.1", "sorbonne.2"), items.map { it.id })
        assertEquals(listOf("A2"), items[0].levels)
    }

    @Test
    fun searchIgnoresAccentsAndCaseAndFiltersLevelAndKind() {
        val rows = parseChannelCatalog(json).mapNotNull { it.toRow() }
        assertEquals("sorbonne.2", filterDirectory(rows, "ECOUTE", null, null).single().id)
        assertEquals("sorbonne.1", filterDirectory(rows, "journal mickey", null, null).single().id)
        assertEquals("sorbonne.1", filterDirectory(rows, "", "A2", null).single().id)
        assertEquals(2, filterDirectory(rows, "", null, DirectoryKind.BOOKS).size)
        assertEquals(emptyList(), filterDirectory(rows, "", null, DirectoryKind.VIDEO))
        assertEquals("ecole oeuvre", foldForSearch("École Œuvre"))
    }

    @Test
    fun formatsSize() {
        assertEquals("5.0 MB", formatResourceSize(5242880))
        assertEquals("500 KB", formatResourceSize(512000))
    }
}
