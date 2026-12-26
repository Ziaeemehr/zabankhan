package com.ziaee.zabankhan.learning

import com.ziaee.zabankhan.lang.Languages
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LessonWordSelectionTest {
    private val italian = requireNotNull(Languages.byCode("it"))

    @Test
    fun tappedWordKeepsItsPlaceInTheLine() {
        val line = "No, sono di Parma. E tu?"
        val selection = requireNotNull(lessonWordSelection(line, line.indexOf("Parma") + 2, italian))
        assertEquals("Parma", selection.word)
        assertEquals("Parma", line.substring(selection.range))
        assertEquals(line, selection.sentence)
    }

    @Test
    fun blankAndOutsideTapsOpenNothing() {
        assertNull(lessonWordSelection("_____, mi chiamo Giulia.", 2, italian))
        assertNull(lessonWordSelection("Ciao", -3, italian))
        assertNull(lessonWordSelection("Ciao", 9, italian))
    }

    @Test
    fun dictationCorrectionUsesTheCorrectSentence() {
        val shown = "Sono dii di Bologna."
        val sentence = "Sono di Bologna."
        assertNull(lessonWordSelection(shown, shown.indexOf("dii") + 1, italian, sentence))
        val selection = requireNotNull(lessonWordSelection(shown, shown.indexOf("Bologna") + 1, italian, sentence))
        assertEquals(sentence, selection.sentence)
        assertEquals("Bologna", sentence.substring(selection.range))
    }
}
