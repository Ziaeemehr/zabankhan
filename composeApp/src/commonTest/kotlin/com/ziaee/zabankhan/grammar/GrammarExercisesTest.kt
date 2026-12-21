package com.ziaee.zabankhan.grammar

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GrammarExercisesTest {
    @Test fun parsesValidAndSkipsMalformedEntries() {
        val parsed = parseGrammarExercises("""{"version":1,"exercises":{"note":[{"id":"ok","type":"choice","prompt":"Pick","options":["a","b"],"answer":1,"explanationFa":"توضیح"},{"id":"bad","type":"choice","prompt":"x","options":["a"],"answer":4,"explanationFa":"x"},{"type":"choice"}]}}""")
        assertEquals(1, parsed.getValue("note").size)
        val exercise = parsed.getValue("note").single()
        assertTrue(isCorrectGrammarAnswer(exercise, 1))
        assertFalse(isCorrectGrammarAnswer(exercise, 0))
    }

    @Test fun missingOrMalformedFileIsEmpty() {
        assertEquals(emptyMap(), parseGrammarExercises(null))
        assertEquals(emptyMap(), parseGrammarExercises("not json"))
    }
}
