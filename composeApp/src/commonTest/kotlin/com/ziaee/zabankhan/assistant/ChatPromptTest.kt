package com.ziaee.zabankhan.assistant

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertContains
import kotlin.test.assertFalse

class ChatPromptTest {
    @Test fun truncatesContextAndLimitsHistory() {
        val history = (1..6).map { (it % 2 == 0) to "turn$it" }
        val prompt = buildChatUserPrompt(AssistantContext("Book", "abcdefgh", "fr"), history, "why?", 4)
        assertContains(prompt, "Reference text (Book; use only if the question is about it):\nabcd\n[context truncated]")
        assertFalse(prompt.contains("turn1"))
        assertContains(prompt, "turn3")
        assertContains(prompt, "turn6")
        assertContains(prompt, "Question: why?")
    }

    @Test
    fun generalChatHasNoReferenceText() {
        assertEquals("Question: why?", buildChatUserPrompt(generalAssistantContext("fr"), emptyList(), "why?", 100))
    }
}
