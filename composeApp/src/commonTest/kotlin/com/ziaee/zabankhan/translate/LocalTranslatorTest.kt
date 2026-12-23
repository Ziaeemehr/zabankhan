package com.ziaee.zabankhan.translate

import com.ziaee.zabankhan.assistant.AssistantState
import com.ziaee.zabankhan.assistant.OfflineAssistant
import com.ziaee.zabankhan.assistant.offlineModels
import com.ziaee.zabankhan.translate.llm.LlmError
import com.ziaee.zabankhan.translate.llm.localTranslator
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class LocalTranslatorTest {
    private class Assistant(val answer: () -> Flow<String>) : OfflineAssistant {
        var prompt = ""
        override val deviceRamBytes = 0L
        override val modelStates = MutableStateFlow(emptyMap<String, AssistantState>())
        override val activeModel = MutableStateFlow(offlineModels.first())
        override val isSupported = true
        override val state = MutableStateFlow<AssistantState>(AssistantState.Ready)
        override fun download(modelId: String) = Unit
        override fun cancelDownload(modelId: String) = Unit
        override fun delete(modelId: String) = Unit
        override fun ask(prompt: String): Flow<String> { this.prompt = prompt; return answer() }
    }

    @Test fun joinsTheStreamedAnswerAndSendsBothPromptParts() = runTest {
        val assistant = Assistant { flowOf("{\"transla", "tions\": [\"one\", ", "\"two\"]}") }
        val lines = localTranslator(assistant, offlineModels.first()).translateLines(listOf("un", "deux"), null, null, "en", "fr")
        assertEquals(listOf("one", "two"), lines)
        assertTrue("JSON only" in assistant.prompt && "deux" in assistant.prompt)
    }

    @Test fun stuckModelFailsSoTheOtherTranslationCanTakeOver() = runTest {
        val stuck = Assistant { flow { awaitCancellation() } }
        assertFailsWith<LlmError> {
            localTranslator(stuck, offlineModels.first()).translateLines(listOf("un"), null, null, "en", "fr")
        }
    }
}
