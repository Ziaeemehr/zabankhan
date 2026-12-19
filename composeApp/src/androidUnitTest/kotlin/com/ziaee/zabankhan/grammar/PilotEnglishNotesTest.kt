package com.ziaee.zabankhan.grammar

import com.ziaee.zabankhan.lang.Languages
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PilotEnglishNotesTest {
    @Test fun parsesAllPilotEnglishNotes() {
        val notes = parseGrammarNotes(File("src/androidMain/assets/pilot/grammar-en-notes.json").readText(), Languages.ENGLISH)
        assertEquals(54, notes.size)
        assertTrue(notes.all { it.titleLearning.isNotBlank() })
    }

    @Test fun pilotEnglishIndexCoversEveryNoteOnce() {
        val notes = parseGrammarNotes(File("src/androidMain/assets/pilot/grammar-en-notes.json").readText(), Languages.ENGLISH)
        val index = parseGrammarIndex(File("src/androidMain/assets/pilot/grammar-en-index.json").readText(), Languages.ENGLISH, notes)
        val ids = index.flatMap { it.noteIds() }
        assertEquals(notes.size, ids.size)
        assertEquals(notes.map { it.id }.toSet(), ids.toSet())
        assertTrue(File("src/androidMain/assets/pilot/grammar-en-labels.json").readText().contains("grammar_usage"))
    }
}
