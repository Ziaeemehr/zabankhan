package com.ziaee.zabankhan.data

import kotlin.test.Test
import kotlin.test.assertEquals

class UiLangTest {
    @Test
    fun keepsSupportedCodesAndFallsBackToSystem() {
        for (code in listOf("system", "fa", "en", "fr")) {
            assertEquals(code, parseUiLang(code))
        }
        for (code in listOf(null, "", "de", "fr-CA")) {
            assertEquals("system", parseUiLang(code))
        }
    }
}
