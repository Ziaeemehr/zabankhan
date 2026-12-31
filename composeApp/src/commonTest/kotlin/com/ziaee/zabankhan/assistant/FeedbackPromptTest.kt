package com.ziaee.zabankhan.assistant

import kotlin.test.Test
import kotlin.test.assertContains

class FeedbackPromptTest {
    @Test fun promptsUseBothLanguagesAndBackticksForEveryKind() {
        FeedbackKind.entries.forEach { kind ->
            val prompt = buildFeedbackSystemPrompt(kind, "French", "fa")
            assertContains(prompt, "Persian")
            assertContains(prompt, "French")
            assertContains(prompt, "backticks")
        }
    }
}
