package com.ziaee.zabankhan.data

import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.pdf.PDF_ERASER_DEFAULT_SIZE
import com.ziaee.zabankhan.pdf.PDF_INK_DEFAULT_WIDTH
import com.ziaee.zabankhan.translate.llm.LlmPrefs
import com.ziaee.zabankhan.translate.llm.LlmProvider
import com.ziaee.zabankhan.translate.llm.LlmSecrets
import com.ziaee.zabankhan.translate.llm.TranslationEngine
import com.ziaee.zabankhan.translate.llm.LOCAL_LLM
import com.ziaee.zabankhan.translate.llm.translationEngine
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import okio.Path.Companion.toPath

const val PREFS_FILE = "zabankhan.preferences_pb"
/** Where a panel sits around the video in a wide window. */
enum class WatchPlace { RIGHT, LEFT, BELOW, FLOATING }

private val voiceEngines = setOf("online", "device", "local", "offline")

fun createPrefsStore(path: String, scope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob())): DataStore<Preferences> =
    PreferenceDataStoreFactory.createWithPath(scope = scope, produceFile = { path.toPath() })

data class AppSettings(
    /** Active learning language; null until onboarding picks one. */
    val learningLang: String? = null,
    /** Languages the user has added, comma-separated codes. */
    val learningLangs: List<String> = emptyList(),
    /** Language meanings are shown in ("fa" / "en"). */
    val meaningLang: String = Languages.PERSIAN.code,
    val dictionaryMeaningLang: String = "",
    /** UI language ("system", "en", "fa", "fr"). */
    val uiLang: String = "system",
    val themeMode: String = "SYSTEM",
    val dailyNewCards: Int = 10,
    val reviewIntervalDays: List<Long> = com.ziaee.zabankhan.srs.VocabSrs.DEFAULT_INTERVAL_DAYS,
    val dailyGoalMinutes: Int = 10,
    val weeklyPointsGoal: Int = com.ziaee.zabankhan.progress.DEFAULT_WEEKLY_GOAL,
    val readerFontSize: Int = 20,
    val readerFontScale: String = "MEDIUM",
    val dictionaryFontScale: String = "MEDIUM",
    val readingBackground: String = "SEPIA",
    val pageNavigation: String = "SCROLL",
    val readingHighlightColor: String = "YELLOW",
    /** A [com.ziaee.zabankhan.ui.theme.HighlightColor] for all saved words; empty colors them by learning stage. */
    val savedWordColor: String = "",
    val readerAutoFollow: Boolean = true,
    val lastHighlightColor: String = "yellow",
    val watchTranslationEnabled: Boolean = false,
    val expandedDictionarySections: List<String> = emptyList(),
    val videoSuggestionsEnabled: Boolean = false,
    val cloudTranslationEnabled: Boolean = true,
    val watchSubtitleSizePercent: Int = 100,
    val watchCompactPlayer: Boolean = false,
    val watchTranscriptBeside: Boolean = false,
    val watchTranscriptPlace: WatchPlace = WatchPlace.RIGHT,
    val watchDictionaryPlace: WatchPlace = WatchPlace.RIGHT,
    val watchSideFraction: Float = com.ziaee.zabankhan.watch.WATCH_SIDE_DEFAULT,
    val watchDictionaryFraction: Float = com.ziaee.zabankhan.watch.WATCH_SIDE_DEFAULT,
    val speechRate: Float = 1f,
    // How many times reader playback speaks each sentence before moving on.
    val speechRepeat: Int = 1,
    /** The engine of the current learning language; [voiceEngineFor] gives the one of any language. */
    val voiceEngine: String = "online",
    val defaultVoiceEngine: String = voiceEngine,
    val voiceEngines: Map<String, String> = emptyMap(),
    val offlineTtsPromptLaterCount: Map<String, Int> = emptyMap(),
    val reviewAudioAutoplay: AudioAutoplay = AudioAutoplay.OFF,
    val speechRecognitionEngine: String = "offline",
    val cardPronunciationPractice: Boolean = false,
    val ttsCacheMaxSizeMb: Int = 500,
    val ttsCacheMaxAgeDays: Int = 30,
    /** 0 keeps the feedback of the cloud model until the learner deletes it. */
    val feedbackCacheDays: Int = 0,
    val ttsVoices: Map<String, String> = emptyMap(),
    val lastDictionaryProviders: Map<String, String> = emptyMap(),
    val newsCategories: Map<String, String> = emptyMap(),
    val newsKeywords: Map<String, String> = emptyMap(),
    val newsMatchingFirst: Boolean = true,
    val newsOnlyMatching: Boolean = false,
    val reminderEnabled: Boolean = false,
    val reminderHour: Int = 19,
    val reminderMinute: Int = 0,
    val cloudModelPrefs: LlmPrefs? = null,
    val llmProvider: String = "",
    val llmApiKey: String = "",
    val llmModel: String = "",
    val assistantProvider: String = "",
    /** The entries the learner chose for the desktop rail, in order; null is the standard rail. */
    val railEntries: List<String>? = null,
    /** Sections on the bottom bar of the phone, or null for the standard ones. */
    val barEntries: List<String>? = null,
    val pdfInkPalette: List<String> = emptyList(),
    val pdfPenWidth: Float = PDF_INK_DEFAULT_WIDTH,
    val pdfHighlighterWidth: Float = PDF_INK_DEFAULT_WIDTH,
    val pdfEraserSize: Float = PDF_ERASER_DEFAULT_SIZE,
    val pdfPenColor: String = "primary",
    val pdfHighlighterColor: String = "primary",
    /** Suspended lesson numbers per deck sync ID. A local review preference. */
    val suspendedReviewLessons: Map<String, Set<Int>> = emptyMap(),
) {
    fun voiceEngineFor(lang: String): String = voiceEngines[lang] ?: defaultVoiceEngine
}

class SettingsRepository(private val store: DataStore<Preferences>, private val scope: CoroutineScope? = null, private val secrets: SecretStore = createSecretStore()) {
    private fun defaultEngine(p: Preferences) = p[K.engine]?.takeIf { it in voiceEngines } ?: "online"
    private fun languageEngines(p: Preferences): Map<String, String> =
        runCatching { kotlinx.serialization.json.Json.decodeFromString<Map<String, String>>(p[K.languageEngines] ?: "{}") }
            .getOrDefault(emptyMap()).filterValues { it in voiceEngines }
    suspend fun closeForRestore() {
        secrets.remove(LLM_API_KEY)
        scope?.coroutineContext?.get(Job)?.cancelAndJoin()
    }
    internal val feedbackPrompt = com.ziaee.zabankhan.feedback.FeedbackPromptPrefs(store)
    internal val releaseAnnouncements = com.ziaee.zabankhan.announcements.ReleaseAnnouncementPrefs(store)
    private val progressPrefs = com.ziaee.zabankhan.progress.ProgressPreferences(store)
    val backupPrefs = com.ziaee.zabankhan.backup.BackupPrefs(store)
    val lessonAnswers = com.ziaee.zabankhan.learning.LessonAnswerPrefs(store)
    val recapAnswers = com.ziaee.zabankhan.learning.LessonAnswerPrefs(store, "learning_unit_recap_best_correct")
    val dailyPlan = com.ziaee.zabankhan.plan.DailyPlanPrefs(store)
    val start = com.ziaee.zabankhan.ui.StartPrefs(store)
    internal val resourceProgress = com.ziaee.zabankhan.learning.ResourceProgressPrefs(store)
    internal val learningPractice = com.ziaee.zabankhan.learning.LearningPracticePrefs(store)
    internal val lessonFeedback = com.ziaee.zabankhan.learning.LessonFeedbackPrefs(store)
    internal val dictation = com.ziaee.zabankhan.learning.DictationPrefs(store)
    internal val syncedStore: DataStore<Preferences> get() = store
    private val secretMutex = Mutex()
    private val secretRevision = MutableStateFlow(0)

    private suspend fun migratePreferences() = secretMutex.withLock {
        store.edit { prefs ->
            val legacy = prefs[K.llmKey]
            if (!legacy.isNullOrBlank() && secrets.get(LLM_API_KEY) == null) secrets.set(LLM_API_KEY, legacy)
            prefs.remove(K.llmKey)
            // remove() is typed non-null but returns null for absent keys; read first.
            if (prefs[K.legacyOfflineFrenchAlwaysUse] == true) prefs[K.engine] = "offline"
            prefs.remove(K.legacyOfflineFrenchAlwaysUse)
        }
    }
    private object K {
        val lang = stringPreferencesKey("learning_lang")
        val langs = stringPreferencesKey("learning_langs")
        val meaning = stringPreferencesKey("meaning_lang")
        val dictionaryMeaning = stringPreferencesKey("dictionary_meaning_lang")
        val ui = stringPreferencesKey("ui_lang")
        val theme = stringPreferencesKey("theme_mode")
        val newCards = intPreferencesKey("daily_new_cards")
        val suspendedReviewLessons = stringPreferencesKey("suspended_review_lessons")
        val intervals = stringPreferencesKey("review_intervals")
        val dailyGoal = intPreferencesKey("daily_goal_minutes")
        val font = intPreferencesKey("reader_font_size")
        val fontScale = stringPreferencesKey("reader_font_scale")
        val dictionaryFontScale = stringPreferencesKey("dictionary_font_scale")
        val readingBackground = stringPreferencesKey("reading_background")
        val pageNavigation = stringPreferencesKey("page_navigation")
        val readingHighlight = stringPreferencesKey("reading_highlight_color")
        val savedWordColor = stringPreferencesKey("saved_word_color")
        val autoFollow = androidx.datastore.preferences.core.booleanPreferencesKey("reader_auto_follow")
        val lastHighlight = stringPreferencesKey("last_highlight_color")
        val railEntries = stringPreferencesKey("rail_entries")
        val barEntries = stringPreferencesKey("bar_entries")
        val pdfInkPalette = stringPreferencesKey("pdf_ink_palette")
        val pdfPenWidth = floatPreferencesKey("pdf_pen_width")
        val pdfHighlighterWidth = floatPreferencesKey("pdf_highlighter_width")
        val pdfEraserSize = floatPreferencesKey("pdf_eraser_size")
        val pdfPenColor = stringPreferencesKey("pdf_pen_color")
        val pdfHighlighterColor = stringPreferencesKey("pdf_highlighter_color")
        val expandedDictionarySections = stringPreferencesKey("expanded_dictionary_sections")
        val watchTranslation = androidx.datastore.preferences.core.booleanPreferencesKey("watch_translation_enabled")
        val videoSuggestions = androidx.datastore.preferences.core.booleanPreferencesKey("video_suggestions_enabled")
        val cloudTranslation = androidx.datastore.preferences.core.booleanPreferencesKey("cloud_translation_enabled")
        val watchSize = intPreferencesKey("watch_subtitle_size_percent")
        val watchTranscriptBeside = androidx.datastore.preferences.core.booleanPreferencesKey("watch_transcript_beside")
        val watchTranscriptPlace = stringPreferencesKey("watch_transcript_place")
        val watchDictionaryPlace = stringPreferencesKey("watch_dictionary_place")
        val watchSideFraction = androidx.datastore.preferences.core.floatPreferencesKey("watch_side_fraction")
        val watchDictionaryFraction = floatPreferencesKey("watch_dictionary_fraction")
        val languageEngines = stringPreferencesKey("voice_engines")
        val watchCompact = androidx.datastore.preferences.core.booleanPreferencesKey("watch_compact_player")
        val speechRate = androidx.datastore.preferences.core.floatPreferencesKey("speech_rate")
        val speechRepeat = intPreferencesKey("speech_repeat")
        val autoCards = androidx.datastore.preferences.core.booleanPreferencesKey("auto_pronounce_cards")
        val autoplay = stringPreferencesKey("review_audio_autoplay_sides")
        val recognitionEngine = stringPreferencesKey("speech_recognition_engine")
        val cardPractice = androidx.datastore.preferences.core.booleanPreferencesKey("card_practice")
        val cacheSize = intPreferencesKey("tts_cache_max_size_mb")
        val cacheAge = intPreferencesKey("tts_cache_max_age_days")
        val feedbackCacheDays = intPreferencesKey("feedback_cache_days")
        val engine = stringPreferencesKey("voice_engine")
        // Legacy key retained for storage compatibility.
        val legacyOfflineTtsExperimental = androidx.datastore.preferences.core.booleanPreferencesKey("offline_french_experimental")
        val legacyOfflineFrenchAlwaysUse = androidx.datastore.preferences.core.booleanPreferencesKey("offline_french_always_use")
        val offlineTtsPromptLaterCounts = Languages.all.associate { language ->
            val code = language.code
            code to intPreferencesKey(
                if (code == Languages.FRENCH.code) "offline_french_prompt_later_count"
                else "offline_tts_prompt_later_count_$code"
            )
        }
        val voices = stringPreferencesKey("tts_voices")
        val dictionaryProviders = stringPreferencesKey("last_dictionary_providers")
        val newsCategories = stringPreferencesKey("news_categories")
        val newsKeywords = stringPreferencesKey("news_keywords")
        val newsMatchingFirst = androidx.datastore.preferences.core.booleanPreferencesKey("news_matching_first")
        val newsOnlyMatching = androidx.datastore.preferences.core.booleanPreferencesKey("news_only_matching")
        val reminderEnabled = androidx.datastore.preferences.core.booleanPreferencesKey("review_reminder_enabled")
        val reminderHour = intPreferencesKey("review_reminder_hour")
        val reminderMinute = intPreferencesKey("review_reminder_minute")
        val llmProvider = stringPreferencesKey("llm_provider")
        val llmKey = stringPreferencesKey("llm_api_key")
        val llmModel = stringPreferencesKey("llm_model")
        val assistantProvider = stringPreferencesKey("assistant_provider")
    }

    val settings: Flow<AppSettings> = store.data.onStart { migratePreferences() }.combine(secretRevision) { p, _ ->
        val allowed = Languages.enabledLearning.map { it.code }.toSet()
        val storedLangs = p[K.langs]?.split(',')?.filter { it.isNotBlank() }.orEmpty()
        val storedActive = p[K.lang]
        val active = storedActive?.takeIf { it in allowed } ?: storedLangs.firstOrNull { it in allowed }
        val langs = (storedLangs.filter { it in allowed } + listOfNotNull(active)).distinct()
        AppSettings(
            learningLang = active,
            learningLangs = (langs + listOfNotNull(active)).distinct(),
            meaningLang = p[K.meaning]?.takeIf {
                it == Languages.PERSIAN.code || (it == Languages.ENGLISH.code && it != active)
            } ?: Languages.PERSIAN.code,
            dictionaryMeaningLang = p[K.dictionaryMeaning]?.takeIf { it.isBlank() || Languages.byCode(it) != null }.orEmpty(),
            uiLang = parseUiLang(p[K.ui]),
            themeMode = p[K.theme] ?: "SYSTEM",
            dailyNewCards = p[K.newCards] ?: 10,
            suspendedReviewLessons = readSuspendedReviewLessons(p),
            reviewIntervalDays = restoreReviewIntervals(p[K.intervals]),
            dailyGoalMinutes = (p[K.dailyGoal] ?: 10).coerceIn(1, 120),
            weeklyPointsGoal = com.ziaee.zabankhan.progress.ProgressPreferences.readGoal(p),
            readerFontSize = p[K.font] ?: 20,
            readerFontScale = p[K.fontScale]?.takeIf { value -> com.ziaee.zabankhan.ui.theme.FontScale.entries.any { it.name == value } } ?: "MEDIUM",
            dictionaryFontScale = p[K.dictionaryFontScale]?.takeIf { value -> com.ziaee.zabankhan.ui.theme.FontScale.entries.any { it.name == value } } ?: "MEDIUM",
            readingBackground = p[K.readingBackground]?.takeIf { value -> com.ziaee.zabankhan.ui.theme.ReadingBackground.entries.any { it.name == value } } ?: "SEPIA",
            pageNavigation = p[K.pageNavigation]?.takeIf { value -> com.ziaee.zabankhan.ui.theme.PageNavigation.entries.any { it.name == value } } ?: "SCROLL",
            readingHighlightColor = p[K.readingHighlight]?.takeIf { value -> com.ziaee.zabankhan.ui.theme.HighlightColor.entries.any { it.name == value } } ?: "YELLOW",
            savedWordColor = p[K.savedWordColor].orEmpty(),
            readerAutoFollow = p[K.autoFollow] ?: true,
            lastHighlightColor = p[K.lastHighlight] ?: "yellow",
            railEntries = readEntries(p, K.railEntries),
            barEntries = readEntries(p, K.barEntries),
            pdfInkPalette = p[K.pdfInkPalette]?.split(',').orEmpty(),
            pdfPenWidth = p[K.pdfPenWidth] ?: PDF_INK_DEFAULT_WIDTH,
            pdfHighlighterWidth = p[K.pdfHighlighterWidth] ?: PDF_INK_DEFAULT_WIDTH,
            pdfEraserSize = p[K.pdfEraserSize] ?: PDF_ERASER_DEFAULT_SIZE,
            pdfPenColor = p[K.pdfPenColor] ?: "primary",
            pdfHighlighterColor = p[K.pdfHighlighterColor] ?: "primary",
            watchTranslationEnabled = p[K.watchTranslation] ?: false,
            expandedDictionarySections = p[K.expandedDictionarySections]?.split(',')?.filter(String::isNotBlank).orEmpty(),
            videoSuggestionsEnabled = p[K.videoSuggestions] ?: false,
            cloudTranslationEnabled = p[K.cloudTranslation] ?: true,
            watchSubtitleSizePercent = (p[K.watchSize] ?: 100).takeIf { it in listOf(85, 100, 115, 130, 150, 175) } ?: 100,
            watchCompactPlayer = p[K.watchCompact] ?: false,
            watchTranscriptBeside = p[K.watchTranscriptBeside] ?: false,
            watchTranscriptPlace = WatchPlace.entries.firstOrNull { it.name == p[K.watchTranscriptPlace] && it != WatchPlace.FLOATING } ?: WatchPlace.RIGHT,
            watchDictionaryPlace = WatchPlace.entries.firstOrNull { it.name == p[K.watchDictionaryPlace] && it != WatchPlace.BELOW } ?: WatchPlace.RIGHT,
            watchSideFraction = p[K.watchSideFraction] ?: com.ziaee.zabankhan.watch.WATCH_SIDE_DEFAULT,
            // Both panels shared one width before.
            watchDictionaryFraction = p[K.watchDictionaryFraction] ?: p[K.watchSideFraction] ?: com.ziaee.zabankhan.watch.WATCH_SIDE_DEFAULT,
            speechRate = p[K.speechRate] ?: 1f,
            speechRepeat = (p[K.speechRepeat] ?: 1).coerceIn(1, 3),
            voiceEngine = languageEngines(p)[active] ?: defaultEngine(p),
            defaultVoiceEngine = defaultEngine(p),
            voiceEngines = languageEngines(p),
            offlineTtsPromptLaterCount = K.offlineTtsPromptLaterCounts.mapValues { (_, key) ->
                (p[key] ?: 0).coerceIn(0, 2)
            },
            reviewAudioAutoplay = AudioAutoplay.restored(p[K.autoplay], p[K.autoCards] ?: false),
            speechRecognitionEngine = p[K.recognitionEngine]?.takeIf { it in listOf("offline", "system") } ?: "offline",
            cardPronunciationPractice = p[K.cardPractice] ?: false,
            ttsCacheMaxSizeMb = (p[K.cacheSize] ?: 500).coerceIn(50, 5000),
            ttsCacheMaxAgeDays = (p[K.cacheAge] ?: 30).coerceIn(1, 365),
            feedbackCacheDays = (p[K.feedbackCacheDays] ?: 0).coerceAtLeast(0),
            ttsVoices = runCatching { kotlinx.serialization.json.Json.decodeFromString<Map<String, String>>(p[K.voices] ?: "{}") }.getOrDefault(emptyMap()),
            lastDictionaryProviders = runCatching { kotlinx.serialization.json.Json.decodeFromString<Map<String, String>>(p[K.dictionaryProviders] ?: "{}") }.getOrDefault(emptyMap()),
            newsCategories = runCatching { kotlinx.serialization.json.Json.decodeFromString<Map<String, String>>(p[K.newsCategories] ?: "{}") }.getOrDefault(emptyMap()),
            newsKeywords = runCatching { kotlinx.serialization.json.Json.decodeFromString<Map<String, String>>(p[K.newsKeywords] ?: "{}") }.getOrDefault(emptyMap()),
            newsMatchingFirst = p[K.newsMatchingFirst] ?: true,
            newsOnlyMatching = p[K.newsOnlyMatching] ?: false,
            reminderEnabled = p[K.reminderEnabled] ?: false,
            reminderHour = (p[K.reminderHour] ?: 19).coerceIn(0, 23),
            reminderMinute = (p[K.reminderMinute] ?: 0).coerceIn(0, 59),
            cloudModelPrefs = p[stringPreferencesKey("cloud_provider")]?.let { name ->
                val provider = LlmProvider.entries.firstOrNull { it.name == name }
                    ?: LlmProvider.OPENROUTER
                LlmPrefs(
                    engine = translationEngine(p[K.llmProvider].orEmpty().trim()),
                    onlineProvider = provider,
                    customBaseUrl = p[stringPreferencesKey("cloud_url")].orEmpty(),
                    onlineModel = p[stringPreferencesKey("cloud_model")] ?: provider.defaultModel
                )
            },
            llmProvider = p[K.llmProvider].orEmpty(),
            // A Keychain/Keystore failure must not take the whole settings flow (and app launch) down.
            llmApiKey = runCatching { secrets.get(LLM_API_KEY) }.getOrNull().orEmpty(),
            llmModel = p[K.llmModel].orEmpty(),
            assistantProvider = p[K.assistantProvider].orEmpty(),
        )
    }

    /** Persist defaults before a file-based backup, even on a fresh installation. */
    suspend fun persistForBackup() {
        migratePreferences()
        store.edit { if (it[K.theme] == null) it[K.theme] = "SYSTEM" }
    }

    suspend fun current(): AppSettings = settings.first()

    private fun readSuspendedReviewLessons(prefs: Preferences): Map<String, Set<Int>> {
        val raw = prefs[K.suspendedReviewLessons] ?: return emptyMap()
        return runCatching { Json.decodeFromString<Map<String, Set<Int>>>(raw) }.getOrDefault(emptyMap())
    }

    internal suspend fun reviewDeck(lang: String): String? =
        store.data.first()[stringPreferencesKey("review_deck_$lang")]

    internal suspend fun setReviewDeck(lang: String, deck: String) {
        store.edit { it[stringPreferencesKey("review_deck_$lang")] = deck }
    }

    internal suspend fun suspendedReviewLessons(): Map<String, Set<Int>> =
        readSuspendedReviewLessons(store.data.first())

    internal suspend fun setSuspendedReviewLessons(deckSyncId: String, toSuspend: Set<Int>, toResume: Set<Int>) {
        store.edit { prefs ->
            val saved = readSuspendedReviewLessons(prefs)
            val lessons = (saved[deckSyncId].orEmpty() + toSuspend) - toResume
            val updated = if (lessons.isEmpty()) saved - deckSyncId else saved + (deckSyncId to lessons)
            if (updated.isEmpty()) prefs.remove(K.suspendedReviewLessons)
            else prefs[K.suspendedReviewLessons] = Json.encodeToString(updated)
        }
    }

    suspend fun addLearningLang(code: String) = store.edit { p ->
        require(Languages.enabledLearning.any { it.code == code }) { "Unsupported learning language" }
        val list = p[K.langs]?.split(',')?.filter { it.isNotBlank() }.orEmpty()
        if (code !in list) p[K.langs] = (list + code).joinToString(",")
        p[K.lang] = code
    }

    suspend fun removeLearningLang(code: String) = store.edit { p ->
        require(Languages.enabledLearning.any { it.code == code }) { "Unsupported learning language" }
        val list = p[K.langs]?.split(',')?.filter { it.isNotBlank() && it != code }.orEmpty()
        p[K.langs] = list.joinToString(",")
        if (p[K.lang] == code) { if (list.isEmpty()) p.remove(K.lang) else p[K.lang] = list.first() }
    }

    /** Deletes the scores, drafts and plans of a language. [lessonIds] are its lessons, whose scores do not name the language. */
    internal suspend fun clearLanguage(code: String, lessonIds: Set<String>) = store.edit { clearLanguagePreferences(it, code, lessonIds) }

    suspend fun setReminderEnabled(enabled: Boolean) = store.edit { it[K.reminderEnabled] = enabled }
    suspend fun setReminderTime(hour: Int, minute: Int) = store.edit {
        require(hour in 0..23 && minute in 0..59)
        it[K.reminderHour] = hour; it[K.reminderMinute] = minute
    }
    suspend fun setLearningLang(code: String) = store.edit {
        require(Languages.enabledLearning.any { it.code == code }) { "Unsupported learning language" }
        it[K.lang] = code
    }
    suspend fun setLastDictionaryProvider(lang: String, provider: String) = store.edit {
        val providers = runCatching { kotlinx.serialization.json.Json.decodeFromString<Map<String, String>>(it[K.dictionaryProviders] ?: "{}") }.getOrDefault(emptyMap())
        it[K.dictionaryProviders] = kotlinx.serialization.json.Json.encodeToString(providers + (lang to provider))
    }
    suspend fun setNewsCategory(lang: String, category: String) = store.edit {
        val values = runCatching { kotlinx.serialization.json.Json.decodeFromString<Map<String, String>>(it[K.newsCategories] ?: "{}") }.getOrDefault(emptyMap())
        it[K.newsCategories] = kotlinx.serialization.json.Json.encodeToString(values + (lang to category))
    }
    suspend fun setNewsKeywords(lang: String, keywords: String) = store.edit {
        val values = runCatching { kotlinx.serialization.json.Json.decodeFromString<Map<String, String>>(it[K.newsKeywords] ?: "{}") }.getOrDefault(emptyMap())
        it[K.newsKeywords] = kotlinx.serialization.json.Json.encodeToString(values + (lang to keywords))
    }
    suspend fun setNewsMatchingFirst(enabled: Boolean) = store.edit { it[K.newsMatchingFirst] = enabled }
    suspend fun setNewsOnlyMatching(enabled: Boolean) = store.edit { it[K.newsOnlyMatching] = enabled }
    suspend fun setMeaningLang(code: String) = store.edit { it[K.meaning] = code }
    suspend fun setDictionaryMeaningLang(code: String) = store.edit { it[K.dictionaryMeaning] = code.takeIf { it.isBlank() || Languages.byCode(it) != null }.orEmpty() }
    suspend fun setUiLang(code: String) = store.edit { it[K.ui] = parseUiLang(code) }
    suspend fun setThemeMode(mode: String) = store.edit { it[K.theme] = mode }
    suspend fun setWeeklyPointsGoal(points: Int) = progressPrefs.setGoal(points)
    suspend fun claimProgress(summary: com.ziaee.zabankhan.progress.ProgressSummary) = progressPrefs.claim(summary)

    suspend fun setDailyGoalMinutes(minutes: Int) = store.edit { it[K.dailyGoal] = minutes.coerceIn(1, 120) }
    suspend fun setReviewIntervals(days: List<Long>) = store.edit {
        require(days.size == 5 && days.all { day -> day in 1..365 })
        it[K.intervals] = days.joinToString(",")
    }
    suspend fun resetReviewIntervals() = store.edit { it.remove(K.intervals) }
    suspend fun setDailyNewCards(n: Int) = store.edit { it[K.newCards] = n.coerceIn(0, 100) }
    suspend fun setReaderFontSize(sp: Int) = store.edit { it[K.font] = sp.coerceIn(12, 40) }
    suspend fun setReaderFontScale(value: String) = store.edit {
        require(com.ziaee.zabankhan.ui.theme.FontScale.entries.any { scale -> scale.name == value })
        it[K.fontScale] = value
    }
    suspend fun setDictionaryFontScale(value: String) = store.edit {
        require(com.ziaee.zabankhan.ui.theme.FontScale.entries.any { scale -> scale.name == value })
        it[K.dictionaryFontScale] = value
    }
    suspend fun setPageNavigation(value: String) = store.edit {
        require(com.ziaee.zabankhan.ui.theme.PageNavigation.entries.any { it.name == value })
        it[K.pageNavigation] = value
    }
    suspend fun setReadingBackground(value: String) = store.edit {
        require(com.ziaee.zabankhan.ui.theme.ReadingBackground.entries.any { background -> background.name == value })
        it[K.readingBackground] = value
    }
    suspend fun setReadingHighlightColor(value: String) = store.edit {
        require(com.ziaee.zabankhan.ui.theme.HighlightColor.entries.any { color -> color.name == value })
        it[K.readingHighlight] = value
    }
    suspend fun setSavedWordColor(value: String) = store.edit {
        require(value.isEmpty() || value == com.ziaee.zabankhan.ui.reader.NO_SAVED_WORD_COLOR || com.ziaee.zabankhan.ui.theme.HighlightColor.entries.any { color -> color.name == value })
        it[K.savedWordColor] = value
    }
    suspend fun setReaderAutoFollow(value: Boolean) = store.edit { it[K.autoFollow] = value }
    suspend fun setLastHighlightColor(value: String) = store.edit {
        require(value in setOf("yellow", "green", "blue", "pink", "orange"))
        it[K.lastHighlight] = value
    }
    private fun readEntries(p: Preferences, key: Preferences.Key<String>) = p[key]?.split(',')?.filter(String::isNotBlank)
    private suspend fun updateEntries(key: Preferences.Key<String>, change: (List<String>?) -> List<String>?) = store.edit { prefs ->
        val changed = change(readEntries(prefs, key))
        if (changed == null) prefs.remove(key) else prefs[key] = changed.joinToString(",")
    }
    /** [change] gets and returns null for the standard rail. */
    suspend fun updateRailEntries(change: (List<String>?) -> List<String>?) = updateEntries(K.railEntries, change)
    /** [change] gets and returns null for the standard bar. */
    suspend fun updateBarEntries(change: (List<String>?) -> List<String>?) = updateEntries(K.barEntries, change)
    suspend fun setPdfPenWidth(width: Float) = store.edit { it[K.pdfPenWidth] = width }
    suspend fun setAssistantProvider(name: String) = store.edit { it[K.assistantProvider] = name }
    suspend fun setPdfHighlighterWidth(width: Float) = store.edit { it[K.pdfHighlighterWidth] = width }
    suspend fun setPdfEraserSize(size: Float) = store.edit { it[K.pdfEraserSize] = size }
    suspend fun setPdfInkColor(highlighter: Boolean, color: String) = store.edit {
        it[if (highlighter) K.pdfHighlighterColor else K.pdfPenColor] = color
    }

    suspend fun addPdfInkColor(color: String) = store.edit {
        val saved = it[K.pdfInkPalette]?.split(',').orEmpty()
        it[K.pdfInkPalette] = (listOf(color) + saved).distinct().joinToString(",")
    }
    suspend fun setExpandedDictionarySections(sections: List<String>) = store.edit { it[K.expandedDictionarySections] = sections.joinToString(",") }
    suspend fun setWatchTranslationEnabled(enabled: Boolean) = store.edit { it[K.watchTranslation] = enabled }
    suspend fun setVideoSuggestionsEnabled(enabled: Boolean) = store.edit { it[K.videoSuggestions] = enabled }
    suspend fun setCloudTranslationEnabled(enabled: Boolean) = store.edit { it[K.cloudTranslation] = enabled }
    suspend fun setWatchTranscriptBeside(beside: Boolean) = store.edit { it[K.watchTranscriptBeside] = beside }
    /** Choosing a place also shows the transcript. */
    suspend fun setWatchTranscriptPlace(place: WatchPlace) = store.edit {
        it[K.watchTranscriptPlace] = place.name
        it[K.watchTranscriptBeside] = true
    }
    suspend fun setWatchDictionaryPlace(place: WatchPlace) = store.edit { it[K.watchDictionaryPlace] = place.name }
    internal suspend fun setWatchSides(sides: com.ziaee.zabankhan.watch.WatchSides) = store.edit {
        it[K.watchSideFraction] = sides.transcript
        it[K.watchDictionaryFraction] = sides.dictionary
    }
    suspend fun setWatchCompactPlayer(compact: Boolean) = store.edit { it[K.watchCompact] = compact }
    suspend fun setWatchSubtitleSizePercent(percent: Int) = store.edit {
        require(percent in listOf(85, 100, 115, 130, 150, 175))
        it[K.watchSize] = percent
    }
    suspend fun setSpeechRate(rate: Float) = store.edit { it[K.speechRate] = rate.coerceIn(.75f, 1.5f) }
    suspend fun setSpeechRepeat(times: Int) = store.edit { it[K.speechRepeat] = times.coerceIn(1, 3) }
    suspend fun setReviewAudioAutoplay(value: AudioAutoplay) = store.edit { it[K.autoplay] = value.name }
    suspend fun setSpeechRecognitionEngine(value: String) = store.edit {
        require(value == "offline" || value == "system")
        it[K.recognitionEngine] = value
    }
    suspend fun setCardPronunciationPractice(enabled: Boolean) = store.edit { it[K.cardPractice] = enabled }
    suspend fun setTtsCacheMaxSizeMb(value: Int) = store.edit { it[K.cacheSize] = value.coerceIn(50, 5000) }
    suspend fun setFeedbackCacheDays(value: Int) = store.edit { it[K.feedbackCacheDays] = value.coerceAtLeast(0) }
    suspend fun setTtsCacheMaxAgeDays(value: Int) = store.edit { it[K.cacheAge] = value.coerceIn(1, 365) }
    /** Without [lang] this is the engine of every language that has none of its own. */
    suspend fun setVoiceEngine(engine: String, lang: String? = null) = store.edit {
        require(engine in voiceEngines)
        if (lang == null) it[K.engine] = engine
        else it[K.languageEngines] = kotlinx.serialization.json.Json.encodeToString(languageEngines(it) + (lang to engine))
        it.remove(K.legacyOfflineFrenchAlwaysUse)
    }
    suspend fun incrementOfflineTtsPromptLaterCount(code: String) = store.edit { prefs ->
        val key = K.offlineTtsPromptLaterCounts.getValue(code)
        prefs[key] = ((prefs[key] ?: 0) + 1).coerceIn(0, 2)
    }

    suspend fun setOfflineTtsPromptLaterCount(code: String, count: Int) = store.edit {
        it[K.offlineTtsPromptLaterCounts.getValue(code)] = count.coerceIn(0, 2)
    }
    suspend fun setTtsVoice(lang: String, id: String?) = store.edit {
        com.ziaee.zabankhan.speech.learningSpeechLanguage(lang)
        val voices = runCatching { kotlinx.serialization.json.Json.decodeFromString<Map<String, String>>(it[K.voices] ?: "{}") }.getOrDefault(emptyMap())
        it[K.voices] = kotlinx.serialization.json.Json.encodeToString(if (id == null) voices - lang else voices + (lang to id))
    }
    /** Provider credentials remain in platform secret storage, including when another source is selected. */
    suspend fun cloudSecrets(provider: String): LlmSecrets = secretMutex.withLock {
        val saved = secrets.get("cloud_$provider")
            ?: if (store.data.first()[K.llmProvider] == provider) secrets.get(LLM_API_KEY) else null
        LlmSecrets(saved?.let { mapOf(provider to it) }.orEmpty())
    }

    suspend fun saveCloud(provider: String, key: String, prefs: LlmPrefs) = secretMutex.withLock {
        if (key.isBlank()) secrets.remove("cloud_$provider") else secrets.set("cloud_$provider", key)
        if (key.isBlank()) secrets.remove(LLM_API_KEY) else secrets.set(LLM_API_KEY, key)
        store.edit {
            it.remove(K.llmKey)
            it[K.llmProvider] = when (prefs.engine) {
                TranslationEngine.ONLINE -> provider
                TranslationEngine.COMPUTER -> LOCAL_LLM
                TranslationEngine.GOOGLE -> ""
            }
            // Choosing a model means using it, even if its button was off for an earlier one.
            if (prefs.engine != TranslationEngine.GOOGLE) it[K.cloudTranslation] = true
            it[K.llmModel] = prefs.onlineModel.trim()
            it[stringPreferencesKey("cloud_provider")] = prefs.onlineProvider.name
            it[stringPreferencesKey("cloud_url")] = prefs.customBaseUrl.trim()
            it[stringPreferencesKey("cloud_model")] = prefs.onlineModel.trim()
        }
        secretRevision.value += 1
    }

    /** Switches the translation engine and keeps the saved provider, key and model. */
    suspend fun chooseTranslationEngine(prefs: LlmPrefs) {
        val provider = prefs.onlineProviderId
        saveCloud(provider, cloudSecrets(provider).get(provider).orEmpty(), prefs)
    }

    suspend fun setLlm(provider: String, apiKey: String, model: String) = secretMutex.withLock {
        if (apiKey.isBlank()) secrets.remove(LLM_API_KEY) else secrets.set(LLM_API_KEY, apiKey)
        store.edit {
            it.remove(K.llmKey)
            it[K.llmProvider] = provider
            it[K.llmModel] = model
        }
        secretRevision.value += 1
    }
}

/** The saved engine choice, or the same choice read from the settings older versions wrote. */
internal val AppSettings.translationPrefs: LlmPrefs get() = cloudModelPrefs ?: LlmPrefs(
    engine = translationEngine(llmProvider),
    onlineProvider = LlmProvider.entries.firstOrNull { it.name == llmProvider } ?: if (llmProvider.startsWith("https://")) LlmProvider.CUSTOM else LlmProvider.OPENROUTER,
    customBaseUrl = llmProvider.takeIf { it.startsWith("https://") }.orEmpty(),
    onlineModel = llmModel.ifBlank { LlmProvider.OPENROUTER.defaultModel }
)

/** The provider the saved key belongs to. The assistant keeps using it while Google or a local model translates. */
internal val AppSettings.cloudProviderId: String get() =
    if (translationEngine(llmProvider) == TranslationEngine.ONLINE) llmProvider else cloudModelPrefs?.onlineProviderId.orEmpty()

/** French Reader VocabPrefs.getIntervals, with the bounds used by its settings stepper. */
internal fun restoreReviewIntervals(raw: String?): List<Long> = raw?.split(',')
    ?.mapNotNull(String::toLongOrNull)
    ?.takeIf { it.size == 5 && it.all { day -> day in 1..365 } }
    ?: com.ziaee.zabankhan.srs.VocabSrs.DEFAULT_INTERVAL_DAYS
