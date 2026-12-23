package com.ziaee.zabankhan.assistant

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

data class OfflineModel(val id: String, val displayName: String, val url: String, val sizeBytes: Long, val minRamBytes: Long) {
    val sizeGb: String get() = (sizeBytes / 100_000_000 / 10.0).toString()
}
val offlineModels = listOf(OfflineModel("gemma-4-e2b", "Gemma 4 E2B", "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm", 2_600_000_000L, 6L * 1024 * 1024 * 1024))

interface OfflineAssistant {
    val models: List<OfflineModel> get() = offlineModels
    val deviceRamBytes: Long
    val modelStates: StateFlow<Map<String, AssistantState>>
    val activeModel: StateFlow<OfflineModel?>
    val isSupported: Boolean
    val state: StateFlow<AssistantState>
    fun download(modelId: String)
    fun cancelDownload(modelId: String)
    fun delete(modelId: String)
    /** The largest model that leaves about a third of the RAM free, or the largest that fits at all. */
    val recommendedModel: OfflineModel? get() =
        (models.filter { it.minRamBytes * 3 / 2 <= deviceRamBytes }.ifEmpty { models.filter { it.minRamBytes <= deviceRamBytes } })
            .maxByOrNull { it.sizeBytes }
    fun download() = (recommendedModel ?: models.firstOrNull())?.let { download(it.id) } ?: Unit
    fun cancelDownload() = modelStates.value.filterValues { it is AssistantState.Downloading }.keys.forEach { cancelDownload(it) }
    fun delete() = models.firstOrNull()?.let { delete(it.id) } ?: Unit
    fun ask(prompt: String): Flow<String>
}

sealed interface AssistantState {
    data object NotInstalled : AssistantState
    data class Downloading(val progress: Float) : AssistantState
    data object Ready : AssistantState
    data class Error(val message: String) : AssistantState
}

expect fun createOfflineAssistant(): OfflineAssistant

