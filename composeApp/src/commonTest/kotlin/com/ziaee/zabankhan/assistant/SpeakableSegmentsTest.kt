package com.ziaee.zabankhan.assistant

import kotlin.test.Test
import kotlin.test.assertEquals

class SpeakableSegmentsTest {
    @Test fun targetLanguageBlocksAndInlineSpans() {
        assertEquals(listOf("Bonjour tout le monde"), speakableSegments("Bonjour tout le monde"))
        assertEquals(emptyList(), speakableSegments("سلام دنیا"))
        assertEquals(listOf("bonjour"), speakableSegments("سلام `bonjour` دنیا"))
        assertEquals(listOf("Heading", "Bullet"), speakableSegments("## Heading\n- Bullet"))
        assertEquals(listOf("hello", "world"), speakableSegments("`hello` سلام `world`", blocks = false))
        assertEquals(emptyList(), speakableSegments("`سلام`"))
    }
}
