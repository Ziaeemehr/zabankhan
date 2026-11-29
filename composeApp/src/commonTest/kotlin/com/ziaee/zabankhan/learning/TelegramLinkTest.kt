package com.ziaee.zabankhan.learning

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TelegramLinkTest {
    @Test fun detectsTelegramPostLinks() {
        assertTrue(isTelegramLink("https://t.me/sorbonne_fr/123"))
        assertTrue(isTelegramLink("https://telegram.me/sorbonne_fr/123"))
        assertFalse(isTelegramLink("https://example.com/t.me/file.pdf"))
    }
}
