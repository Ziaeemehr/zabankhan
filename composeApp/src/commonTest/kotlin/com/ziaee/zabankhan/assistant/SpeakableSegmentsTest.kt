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
    }
}
