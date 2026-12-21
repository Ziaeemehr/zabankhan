package com.ziaee.zabankhan.assistant

import com.ziaee.zabankhan.lang.LanguageSpec
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

data class OfflineModel(val id: String, val displayName: String, val url: String, val sizeBytes: Long, val minRamBytes: Long)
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
    fun download() = models.firstOrNull()?.let { download(it.id) } ?: Unit
    fun cancelDownload() = models.firstOrNull()?.let { cancelDownload(it.id) } ?: Unit
    fun delete() = models.firstOrNull()?.let { delete(it.id) } ?: Unit
    fun ask(prompt: String): Flow<String>
    fun explainGrammar(sentence: String, language: LanguageSpec, meaningLang: String): Flow<String> =
        ask(buildGrammarPrompt(sentence, language, meaningLang))
}

sealed interface AssistantState {
    data object NotInstalled : AssistantState
    data class Downloading(val progress: Float) : AssistantState
    data object Ready : AssistantState
    data class Error(val message: String) : AssistantState
}

expect fun createOfflineAssistant(): OfflineAssistant

fun buildGrammarPrompt(
    sentence: String,
    language: LanguageSpec,
    meaningLanguageName: String = "Persian",
): String = """Explain grammar in $meaningLanguageName only. The target language is ${language.englishName}. Keep every target-language word or phrase inside backticks or on its own line. Use a short title, then 3–5 concise bullets with one point each. Use at most about 150 words.

## Grammar explanation
- Explain the sentence structure.
- Explain key forms and their role.
- Mention word order when useful.
- Keep the explanation clear and concise.

مثال
`${sentence}`"""
