package com.ziaee.zabankhan.assistant

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlin.test.Test
import kotlin.test.assertEquals

class RecommendedModelTest {
    private class Fake(ramGb: Long) : OfflineAssistant {
        override val models = listOf(6L, 8L, 16L, 24L, 32L).map { OfflineModel("m$it", "m$it", "", it, it shl 30) }
        override val deviceRamBytes = ramGb shl 30
        override val modelStates = MutableStateFlow(emptyMap<String, AssistantState>())
        override val activeModel = MutableStateFlow<OfflineModel?>(null)
        override val isSupported = true
        override val state = MutableStateFlow<AssistantState>(AssistantState.NotInstalled)
        override fun download(modelId: String) = Unit
        override fun cancelDownload(modelId: String) = Unit
        override fun delete(modelId: String) = Unit
        override fun ask(prompt: String) = emptyFlow<String>()
    }

    @Test fun recommendsTheLargestComfortableModel() {
        val expected = mapOf(4L to null, 6L to "m6", 8L to "m8", 12L to "m8", 16L to "m8", 24L to "m16", 32L to "m16", 36L to "m24", 64L to "m32")
        expected.forEach { (ram, id) -> assertEquals(id, Fake(ram).recommendedModel?.id, "$ram GB") }
    }
}
