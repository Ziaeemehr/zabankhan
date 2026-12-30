package com.ziaee.zabankhan.assistant

import com.ziaee.zabankhan.data.AppSettings
import com.ziaee.zabankhan.data.SettingsRepository
import com.ziaee.zabankhan.data.cloudProviderId
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.translate.llm.LlmClient
import com.ziaee.zabankhan.translate.llm.LlmError
import com.ziaee.zabankhan.translate.llm.LlmPrompt
import com.ziaee.zabankhan.translate.llm.LlmProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow

enum class AssistantProvider { OFFLINE, CLOUD }

fun chooseAssistantProvider(saved: String, offlineReady: Boolean, cloudConfigured: Boolean): AssistantProvider? {
    val available = buildList {
        if (offlineReady) add(AssistantProvider.OFFLINE)
        if (cloudConfigured) add(AssistantProvider.CLOUD)
    }
    return AssistantProvider.entries.firstOrNull { it.name == saved && it in available }
        ?: available.firstOrNull()
}

class AssistantService(
    val offline: OfflineAssistant,
    private val settings: SettingsRepository,
    private val cloudClient: (AppSettings) -> LlmClient?,
) {
    fun cloudConfigured(settings: AppSettings): Boolean = cloudClient(settings) != null
    fun availableProviders(settings: AppSettings): List<AssistantProvider> = buildList {
        if (offline.activeModel.value != null) add(AssistantProvider.OFFLINE)
        if (cloudConfigured(settings)) add(AssistantProvider.CLOUD)
    }
    fun chosenProvider(settings: AppSettings): AssistantProvider? = chooseAssistantProvider(
        settings.assistantProvider, offline.activeModel.value != null, cloudConfigured(settings)
    )
    suspend fun chooseProvider(provider: AssistantProvider) = settings.setAssistantProvider(provider.name)
    fun cloudProviderName(settings: AppSettings): String = LlmProvider.entries.firstOrNull { it.name == settings.cloudProviderId }?.let {
        when (it) { LlmProvider.OPENROUTER -> "OpenRouter"; LlmProvider.DEEPSEEK -> "DeepSeek"; LlmProvider.QWEN -> "Qwen"; LlmProvider.KIMI -> "Kimi"; LlmProvider.CUSTOM -> "Custom" }
    }
        ?: settings.cloudProviderId.takeIf { it.startsWith("https://") }?.let { "Custom" }.orEmpty()
    /** Tells the answers of one cloud model from those of another. */
    fun cloudModelId(settings: AppSettings): String = "${settings.cloudProviderId}:${settings.llmModel}"
    fun providerLabel(provider: AssistantProvider, settings: AppSettings): String = when (provider) {
        AssistantProvider.OFFLINE -> "On-device · ${offline.activeModel.value?.displayName ?: "Gemma"}"
        AssistantProvider.CLOUD -> "Cloud · ${cloudProviderName(settings)}"
    }
    fun ask(provider: AssistantProvider, system: String, user: String): Flow<String> = when (provider) {
        AssistantProvider.OFFLINE -> offline.ask("$system\n\n$user")
        AssistantProvider.CLOUD -> flow {
            val latest = settings.settings.first()
            val client = cloudClient(latest) ?: throw LlmError(LlmError.Kind.MISSING_KEY)
            emit(client.completeText(LlmPrompt(system, user)))
        }
    }
}

fun assistantSystemPrompt(meaningLangCode: String, targetLanguageName: String): String {
    val meaningLanguage = Languages.byCode(meaningLangCode)?.englishName ?: "the user's meaning language"
    return "You are a $targetLanguageName tutor. Reply in $meaningLanguage. " +
        "Answer the learner's question directly in the first sentence. No greeting, no self-introduction, no summary of what you will do, no closing offer. " +
        "A reference text may be attached: use it only when the question is about it; if the question is about something else, just answer it. " +
        "Quote $targetLanguageName words only inside backticks or on their own line. No English glosses in parentheses. " +
        "Keep it short: 1-4 sentences or a few bullets. If unsure, say so."
}
