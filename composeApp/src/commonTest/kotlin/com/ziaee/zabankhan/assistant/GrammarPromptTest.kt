package com.ziaee.zabankhan.assistant

import com.ziaee.zabankhan.lang.Languages
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GrammarPromptTest {
    @Test
    fun promptKeepsSentenceQuotedAndRequestsMeaningLanguageOnly() {
        val prompt = buildGrammarPrompt("Je suis ici.", Languages.FRENCH)
        assertContains(prompt, "in Persian only")
        assertContains(prompt, "`Je suis ici.`")
        assertContains(prompt, "3–5")
        assertFalse(prompt.contains("120"))
    }

    @Test
    fun rtlDetectionRecognizesArabicPersianRanges() {
        assertTrue(isRtlText("توضیح"))
        assertTrue(isRtlText("abc فارسی"))
        assertFalse(isRtlText("bonjour"))
    }
}
