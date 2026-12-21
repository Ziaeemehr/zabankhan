package com.ziaee.zabankhan.assistant

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow

private object UnsupportedOfflineAssistant : OfflineAssistant {
    override val deviceRamBytes = 0L
    override val modelStates = MutableStateFlow<Map<String, AssistantState>>(emptyMap()).asStateFlow()
    override val activeModel = MutableStateFlow<com.ziaee.zabankhan.assistant.OfflineModel?>(null).asStateFlow()
    override val isSupported = false
    override val state = MutableStateFlow<AssistantState>(AssistantState.NotInstalled).asStateFlow()
    override fun download(modelId: String) = Unit
    override fun cancelDownload(modelId: String) = Unit
    override fun delete(modelId: String) = Unit
    override fun ask(prompt: String): Flow<String> = emptyFlow()
}

actual fun createOfflineAssistant(): OfflineAssistant = UnsupportedOfflineAssistant
