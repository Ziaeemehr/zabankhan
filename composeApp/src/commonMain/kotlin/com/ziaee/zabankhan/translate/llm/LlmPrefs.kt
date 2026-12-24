package com.ziaee.zabankhan.translate.llm

enum class TranslationEngine { GOOGLE, COMPUTER, ONLINE }

/** Stored in place of a provider when translation runs on a model installed on this computer. */
const val LOCAL_LLM = "LOCAL"

internal fun translationEngine(storedProvider: String) = when (storedProvider) {
    "" -> TranslationEngine.GOOGLE
    LOCAL_LLM -> TranslationEngine.COMPUTER
    else -> TranslationEngine.ONLINE
}

data class LlmPrefs(
    val engine: TranslationEngine = TranslationEngine.GOOGLE,
    val computerManual: Boolean = false,
    val computerUrl: String = "http://127.0.0.1:8080",
    val computerModel: String = "gemma4",
    val onlineProvider: LlmProvider = LlmProvider.OPENROUTER,
    val customBaseUrl: String = "",
    val onlineModel: String = onlineProvider.defaultModel,
    val experimentalAccepted: Boolean = false
) {
    /** What the key is stored under and what the settings name as the provider. */
    val onlineProviderId: String get() = if (onlineProvider == LlmProvider.CUSTOM) customBaseUrl.trim().trimEnd('/') else onlineProvider.name
    val currentModel: String? get() = when (engine) {
        TranslationEngine.GOOGLE -> null
        TranslationEngine.COMPUTER -> computerModel
        TranslationEngine.ONLINE -> onlineModel
    }
}
