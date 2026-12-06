package com.ziaee.zabankhan.grammar

import com.ziaee.zabankhan.lang.Languages
import java.io.File
import kotlin.test.*

class GrammarIndexPackTest {
    @Test fun bundledIndexLinksEveryLessonAndOwnsSubjonctifReview() {
        val root = File("src/commonMain/composeResources/files/fr/grammar")
        val notes = parseGrammarNotes(root.resolve("notes.json").readText(), Languages.FRENCH)
        val sections = parseGrammarIndex(root.resolve("index.json").readText(), Languages.FRENCH, notes)
        val ids = sections.flatMap { it.noteIds() }
        assertEquals(80, notes.size)
        assertEquals(notes.map { it.id }.toSet(), ids.toSet())
        assertEquals(ids.size, ids.distinct().size)
        assertEquals("genre-et-nombre", ids.first())
        val expected = listOf("subjonctif-emplois", "pour-que", "bien-que", "avant-que", "subjonctif-vs-indicatif", "subjonctif-passe")
        assertEquals(expected, grammarReviewPath(sections, notes, "sibjunctif", Languages.FRENCH).map { it.id })
    }
}
