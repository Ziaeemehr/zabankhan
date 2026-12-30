package com.ziaee.zabankhan.assistant

import kotlin.test.Test
import kotlin.test.assertEquals

class SpeakableSegmentsTest {
    @Test fun onlyWholeTargetLanguageLines() {
        assertEquals(listOf("Bonjour tout le monde"), speakableSegments("Bonjour tout le monde"))
        assertEquals(emptyList(), speakableSegments("سلام دنیا"))
        assertEquals(emptyList(), speakableSegments("سلام `bonjour` دنیا"))
        assertEquals(listOf("Heading", "Bullet"), speakableSegments("## Heading\n- Bullet"))
        assertEquals(listOf("Lundi, je retourne à l’école."), speakableSegments("`Lundi, je retourne à l’école.`"))
        assertEquals(emptyList(), speakableSegments("`سلام`"))
        assertEquals(listOf("2 * 3 = six"), speakableSegments("2 * 3 = six"))
        assertEquals(listOf("très bien"), speakableSegments("*très* bien"))
    }

    @Test fun latexFromSmallModelsBecomesPlainText() {
        assertEquals("* `je prendre` → `je voudrais` یا", withoutLatex("* `je prendre` $\\rightarrow$ `je voudrais` یا"))
        assertEquals("`a` → `b`", withoutLatex("`a` \\to `b`"))
        assertEquals("a → bon", withoutLatex("a $\\Rightarrow$ $\\text{bon}$"))
        assertEquals("5 $ et 6 $", withoutLatex("5 $ et 6 $"))
        assertEquals("one\n → two", withoutLatex("one\n\\rightarrow two"))
    }
}
