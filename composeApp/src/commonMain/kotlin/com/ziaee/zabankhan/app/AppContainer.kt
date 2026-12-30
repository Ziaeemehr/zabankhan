package com.ziaee.zabankhan.app

import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import androidx.compose.runtime.staticCompositionLocalOf
import com.ziaee.zabankhan.data.*
import com.ziaee.zabankhan.feedback.FeedbackClient
import com.ziaee.zabankhan.translate.*
import com.ziaee.zabankhan.translate.llm.*
import io.ktor.client.HttpClient
import io.ktor.client.plugins.websocket.WebSockets
import com.ziaee.zabankhan.speech.*
import com.ziaee.zabankhan.speech.offline.createOfflineTts
import com.ziaee.zabankhan.speech.offline.offlineInternetAvailable
import com.ziaee.zabankhan.speech.offline.offlineModelPresent
import com.ziaee.zabankhan.assistant.createOfflineAssistant
import com.ziaee.zabankhan.assistant.AssistantService
import com.ziaee.zabankhan.speech.edge.*
import com.ziaee.zabankhan.pdf.AppFiles
import com.ziaee.zabankhan.backup.driveSyncSupported
import com.ziaee.zabankhan.sync.DriveSyncCoordinator
import com.ziaee.zabankhan.sync.progress.finishedProgress
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

class AppContainer(
    val database: AppDatabase,
    val settings: SettingsRepository,
    http: HttpClient,
    feedbackEndpoint: String? = null,
) {
    val assistantChats = com.ziaee.zabankhan.assistant.AssistantChatStore("${AppFiles.filesDir}/assistant_chats.json") { kotlin.time.Clock.System.now().toEpochMilliseconds() }
    val offlineAssistant = createOfflineAssistant()
    val feedbackCache = com.ziaee.zabankhan.assistant.FeedbackCache(database)
    val assistantService = AssistantService(offlineAssistant, settings, ::llmClient)
    private val sourceHttp = http
    val http = http.config { install(WebSockets) }
    internal val feedback = feedbackEndpoint?.let { endpoint ->
        FeedbackClient(http.config { followRedirects = false }, endpoint)
    }
    internal val videoThumbnails = com.ziaee.zabankhan.watch.VideoThumbnailLoader(this.http)
    internal val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val syncDeviceId: String = loadOrCreateSyncDeviceId()
    val ttsCache = TtsCache("${AppFiles.cacheDir}/tts")
    private val tts = SelectedTts(
        EdgeTts(EdgeTtsClient(this.http), ttsCache, createAudioPlayer(), appScope),
        createDeviceTts(), appScope, createLocalTts(),
        offline = createOfflineTts(),
        internetAvailable = ::offlineInternetAvailable,
        modelPresent = ::offlineModelPresent,
    )
    val driveSync: DriveSyncCoordinator? by lazy { if (driveSyncSupported()) DriveSyncCoordinator(this) else null }
    init {
        SpeechEngine.current?.stop()
        SpeechEngine.current = tts
        appScope.launch {
            database.sync().setMetadata(SyncMetadataEntry("device_id", syncDeviceId))
        }
        driveSync?.let { sync ->
            appScope.launch {
                var previousCount: Int? = null
                database.sync().observeJournalCount().collect { count ->
                    if (previousCount != null && count > previousCount!!) sync.onLocalChange()
                    previousCount = count
                }
            }
        }
        driveSync?.let { sync ->
            appScope.launch {
                var first = true
                database.librarySync().observeLibraryStamp().distinctUntilChanged().collect {
                    if (!first) sync.onLibraryChange()
                    first = false
                }
            }
        }
        driveSync?.let { sync ->
            appScope.launch {
                var first = true
                database.librarySync().observeTextsStamp().distinctUntilChanged().collect {
                    if (!first) sync.onLibraryChange()
                    first = false
                }
            }
        }
        driveSync?.let { sync ->
            appScope.launch {
                var first = true
                settings.syncedStore.data.map(::finishedProgress).distinctUntilChanged().collect {
                    if (!first) sync.onLibraryChange()
                    first = false
                }
            }
        }
        appScope.launch {
            settings.settings.collect { value ->
                SpeechEngine.configure(value)
                ttsCache.configure(value.ttsCacheMaxSizeMb, value.ttsCacheMaxAgeDays)
            }
        }
        appScope.launch {
            settings.settings.map { it.feedbackCacheDays }.distinctUntilChanged().collect { days ->
                runCatching { feedbackCache.deleteOld(days) }
            }
        }
    }

    @OptIn(ExperimentalUuidApi::class)
    private fun loadOrCreateSyncDeviceId(): String {
        val secrets = createSecretStore()
        return secrets.get(SYNC_DEVICE_ID) ?: Uuid.random().toString().replace("-", "").also {
            secrets.set(SYNC_DEVICE_ID, it)
        }
    }
    /** Release container-owned background work before replacing it after restore. */
    fun close() {
        driveSync?.close()
        tts.stop()
        if (SpeechEngine.current === tts) SpeechEngine.current = null
        appScope.cancel()
        feedback?.close()
        league.close()
        http.close()
        sourceHttp.close()
    }
    val texts = database.texts()
    val vocab = database.vocab()
    val highlights = database.highlights()
    val cache: KeyValueCache = object : KeyValueCache {
        override suspend fun get(key: String) = database.cache().get(key)
        override suspend fun put(key: String, value: String) = database.cache().put(CacheEntry(key, value))
    }
    val league = com.ziaee.zabankhan.league.LeagueRepository(
        com.ziaee.zabankhan.league.LeagueClient(sourceHttp.config { followRedirects = false }), createSecretStore(), cache,
        { com.ziaee.zabankhan.progress.ProgressRepository(this).finishedWeek() })
    /** Dictionary clips ask the app shell to open a video at a time: (videoId, startMs). */
    val watchRequests = kotlinx.coroutines.flow.MutableSharedFlow<Pair<String, Long>>(extraBufferCapacity = 1)
    internal val dictationVoices by lazy { com.ziaee.zabankhan.learning.DictationVoices(http, appScope) }
    val videoPronunciation by lazy { com.ziaee.zabankhan.watch.VideoPronunciationRepository(http) }
    val ownDictionary by lazy { com.ziaee.zabankhan.dictionary.OwnDictionary(http, cache, readPeer = { com.ziaee.zabankhan.dictionary.readPeerDictionaryFile(it) }) }
    private val grammarPreferences = mutableMapOf<String, com.ziaee.zabankhan.grammar.GrammarPrefs>()
    fun grammarPreferences(languageCode: String) = grammarPreferences.getOrPut(languageCode) {
        com.ziaee.zabankhan.grammar.GrammarPrefs(cache, languageCode)
    }
    /** Drops what is held in memory about a language whose data was deleted. */
    internal fun forgetLanguage(languageCode: String) { grammarPreferences -= languageCode }
    private var translationConfig: List<String>? = null
    private var repository: TranslationRepository? = null
    private fun llmClient(settings: AppSettings): LlmClient? {
        val providerId = settings.cloudProviderId
        val provider = LlmProvider.entries.firstOrNull { it.name == providerId }
        val url = provider?.baseUrl ?: providerId.takeIf { it.startsWith("https://") }.orEmpty()
        val model = settings.llmModel.ifBlank { provider?.defaultModel.orEmpty() }
        return if (url.isNotBlank() && settings.llmApiKey.isNotBlank() && model.isNotBlank()) {
            LlmClient(http, url, model, settings.llmApiKey, false, provider)
        } else null
    }
    fun translations(settings: AppSettings): TranslationRepository {
        val local = offlineAssistant.activeModel.value.takeIf { settings.llmProvider == LOCAL_LLM }
        val config = listOf(settings.llmProvider, settings.llmApiKey, settings.llmModel, local?.id.orEmpty())
        if (config != translationConfig || repository == null) {
            val provider = LlmProvider.entries.firstOrNull { it.name == settings.llmProvider }
            val url = provider?.baseUrl ?: settings.llmProvider.takeIf { it.startsWith("https://") }.orEmpty()
            val model = settings.llmModel.ifBlank { provider?.defaultModel.orEmpty() }
            val llm = local?.let { localTranslator(offlineAssistant, it) } ?: llmClient(settings)
                ?.takeIf { translationEngine(settings.llmProvider) == TranslationEngine.ONLINE }?.let { LlmTranslator(it, "$url:$model") }
            repository = TranslationRepository(http, cache, llm)
            translationConfig = config
        }
        return requireNotNull(repository).also { it.cloudEnabled = settings.cloudTranslationEnabled }
    }

    suspend fun retellFeedback(settings: AppSettings, prompt: String, answer: String): String {
        val client = llmClient(settings) ?: throw LlmError(LlmError.Kind.MISSING_KEY)
        val response = client.complete(LlmPrompt(
            system = "$prompt\nReturn a JSON object with one field, \"feedback\": \"...\". Put the feedback as plain text in that field.",
            user = answer,
        ))
        return response["feedback"]?.jsonPrimitive?.contentOrNull
            ?: throw LlmError(LlmError.Kind.BAD_RESPONSE)
    }
}
val LocalAppContainer = staticCompositionLocalOf<AppContainer> { error("AppContainer not provided") }
