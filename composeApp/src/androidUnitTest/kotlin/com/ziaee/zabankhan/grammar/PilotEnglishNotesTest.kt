package com.ziaee.zabankhan.grammar

import com.ziaee.zabankhan.lang.Languages
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PilotEnglishNotesTest {
    @Test fun parsesAllPilotEnglishNotes() {
        val notes = parseGrammarNotes(File("src/debug/assets/pilot/grammar-en-notes.json").readText(), Languages.ENGLISH)
        assertEquals(54, notes.size)
        assertTrue(notes.all { it.titleLearning.isNotBlank() })
    }
}
