package com.ziaee.zabankhan.ui

import androidx.compose.ui.input.key.*
import com.ziaee.zabankhan.ui.TranslationSourceIcon
import com.ziaee.zabankhan.translate.ExampleTranslation

// Port of FrenchReader ui/VocabReviewScreen.kt + ui/VocabFlashcard.kt (overview, box ladder, flip card, answers, summary).
// Scheduling stays zabankhan's (srs package, VocabDao); French assumptions go through LanguageSpec / the entry's lang.
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ziaee.zabankhan.app.AppContainer
import com.ziaee.zabankhan.data.*
import com.ziaee.zabankhan.lang.*
import com.ziaee.zabankhan.learning.DictationScreen
import com.ziaee.zabankhan.learning.DictationSentence
import com.ziaee.zabankhan.learning.flashcardDictation
import com.ziaee.zabankhan.learning.interactiveLessonColors
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.speech.*
import com.ziaee.zabankhan.srs.*
import com.ziaee.zabankhan.statistics.activityStreak
import com.ziaee.zabankhan.statistics.localToday
import com.ziaee.zabankhan.statistics.reviewMinutesByDate
import com.ziaee.zabankhan.ui.reader.boxColor
import com.ziaee.zabankhan.ui.reader.readOnlyTouchSelection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import com.ziaee.zabankhan.translate.MeaningOption
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Instant
import com.ziaee.zabankhan.ui.IconToggleButton
import com.ziaee.zabankhan.ui.IconButton
import com.ziaee.zabankhan.ui.Icon

enum class ReviewStage { OVERVIEW, REVIEW, SUMMARY }

/** Identity holder per card presentation (FrenchReader CardSlot), so AnimatedContent never merges equal entries. */
class CardSlot(entry: VocabEntry) { var entry by mutableStateOf(entry) }

class ReviewViewModel(
    private val container: AppContainer,
    val settings: AppSettings,
    listScope: Long = VOCAB_SCOPE_ALL,
    private val reviewEntryIds: Set<Long>? = null
) : ViewModel() {
    private val lang = requireNotNull(settings.learningLang)
    var selectedDeckId by mutableLongStateOf(listScope); private set
    var decks by mutableStateOf<List<VocabList>>(emptyList()); private set
    var suspendedDecks by mutableStateOf<Set<Long>>(emptySet()); private set
    internal var deckCounts by mutableStateOf<Map<Long, DeckCardCounts>>(emptyMap()); private set
    val canChooseDeck = listScope == VOCAB_SCOPE_ALL && reviewEntryIds == null
    val deckName get() = decks.firstOrNull { it.id == selectedDeckId }?.let { vocabDeckPath(it, decks) }

    fun selectDeck(id: Long) {
        if (busy || !canChooseDeck || selectedDeckId == id) return
        refresh {
            val key = when (id) {
                VOCAB_SCOPE_ALL, VOCAB_SCOPE_UNFILED -> id.toString()
                else -> decks.first { it.id == id }.syncId
            }
            container.settings.setReviewDeck(lang, key)
        }
    }
    var meaningTarget by mutableStateOf(meaningTarget(lang, settings)); private set
    var meaningOptions by mutableStateOf<List<MeaningOption>>(emptyList()); private set
    private var meaningOptionsJob: Job? = null
    private val meaningOptionsCache = mutableMapOf<Pair<Long, String>, List<MeaningOption>>()
    fun selectMeaningTarget(target: String) {
        if (meaningTarget == target) return
        meaningTarget = target
        sentenceTranslation = null
        loadMeaningOptions()
        translateSentence()
    }
    /** French Reader's slot-guarded alternatives lookup; language is supplied by each card. */
    fun loadMeaningOptions() {
        val card = slot ?: return
        val entry = card.entry
        val target = meaningTarget
        val key = entry.id to target
        meaningOptionsJob?.cancel()
        meaningOptionsCache[key]?.let { meaningOptions = it; return }
        meaningOptions = emptyList()
        meaningOptionsJob = viewModelScope.launch {
            val options = try {
                container.translations(settings).lookupWord(entry.word, entry.sentence, entry.lang, target).getOrNull()
                    ?.senses.orEmpty().flatMap { sense -> sense.meanings.map { MeaningOption(it, null, sense.pos) } }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { emptyList() }
            if (slot !== card || meaningTarget != target || card.entry.word != entry.word || card.entry.sentence != entry.sentence) return@launch
            meaningOptionsCache[key] = options
            meaningOptions = options
        }
    }
    val intervals get() = settings.reviewIntervalDays
    var loading by mutableStateOf(true); private set
    var failed by mutableStateOf(false); private set
    var stage by mutableStateOf(ReviewStage.OVERVIEW); private set
    var overview by mutableStateOf<ReviewOverview?>(null); private set
    var hasCards by mutableStateOf(false); private set
    var streak by mutableIntStateOf(0); private set
    var session by mutableStateOf<ReviewSession?>(null); private set
    var slot by mutableStateOf<CardSlot?>(null); private set
    var isLearnedReview by mutableStateOf(false); private set
    var busy by mutableStateOf(false); private set
    var dayTotals by mutableStateOf(ReviewDayTotals(0, 0, 0)); private set
    var studyTimeMs by mutableLongStateOf(0L); private set
    var nextScheduledAtMs by mutableStateOf<Long?>(null); private set
    var listNames by mutableStateOf<Map<Long, String>>(emptyMap()); private set
    var sentenceTranslation by mutableStateOf<ExampleTranslation?>(null); private set
    var sentenceTranslationLoading by mutableStateOf(false); private set
    var sentenceTranslationError by mutableStateOf(false); private set
    var pronunciationEnabled by mutableStateOf(settings.cardPronunciationPractice); private set
    private var pronunciationStats by mutableStateOf(CardPronunciationStats())
    val pronunciationAccuracy get() = pronunciationStats.accuracy
    val live = com.ziaee.zabankhan.speech.LiveSpeech()
    private val shadowingController = ShadowingController(viewModelScope, createSpeechRecognizer(), saveAttempt = {
        container.database.shadowAttempts().insert(it)
        pronunciationStats = pronunciationStats.after(it.matched, it.total)
    }, live = live)
    val shadowing = shadowingController.phase
    val hasRecording get() = shadowingController.hasRecording
    fun setPronunciation(enabled: Boolean) {
        pronunciationEnabled = enabled
        shadowingController.cancel()
        viewModelScope.launch { container.settings.setCardPronunciationPractice(enabled) }
        current?.let(::setShadowTarget)
    }
    private fun setShadowTarget(entry: VocabEntry) {
        shadowingController.target(learningSpeechLanguage(entry.lang), entry.textId, flashcardShadowText(entry).orEmpty())
    }
    fun startCardRecording(): Boolean {
        if (current?.let(::flashcardShadowText) == null) return false
        createTts().stop()
        return shadowingController.listen()
    }
    fun endCardRecording() = shadowingController.finishRecording()
    fun cancelCardRecording() = shadowingController.cancel()
    fun replayCardRecording() { createTts().stop(); shadowingController.replayMine() }
    val current get() = session?.current
    val canUndo get() = stage == ReviewStage.REVIEW && session?.undoableAnswer != null && !busy

    private suspend fun activeScopedEntries(): List<VocabEntry> {
        val entries = container.vocab.getAll(lang)
        val decks = container.vocab.observeLists(lang).first()
        val language = requireNotNull(Languages.byCode(lang))
        val suspended = container.settings.suspendedReviewLessons()
        val active = excludeSuspendedLessons(excludeArchivedCards(entries, decks), decks, language, suspended)
        return scopeReviewEntries(active, selectedDeckId, reviewEntryIds, decks)
    }
    init { load() }

    private fun run(block: suspend () -> Unit) {
        if (busy) return
        busy = true; failed = false
        viewModelScope.launch {
            try { block() } catch (e: CancellationException) { throw e } catch (_: Exception) { failed = true } finally { busy = false; loading = false }
        }
    }

    fun load() = refresh()

    private fun refresh(saveSelection: suspend () -> Unit = {}) = run {
        saveSelection()
        val now = nowMs()
        val deckLists = container.vocab.observeLists(lang).first()
        if (canChooseDeck) {
            val key = container.settings.reviewDeck(lang)
            selectedDeckId = when (key) {
                VOCAB_SCOPE_UNFILED.toString() -> VOCAB_SCOPE_UNFILED
                else -> deckLists.firstOrNull { !it.archived && it.syncId == key }?.id ?: VOCAB_SCOPE_ALL
            }
        }
        val all = excludeArchivedCards(container.vocab.getAll(lang), deckLists)
        val suspended = container.settings.suspendedReviewLessons()
        val language = requireNotNull(Languages.byCode(lang))
        val active = excludeSuspendedLessons(all, deckLists, language, suspended)
        hasCards = scopeReviewEntries(all, selectedDeckId, reviewEntryIds, deckLists).isNotEmpty()
        val entries = scopeReviewEntries(active, selectedDeckId, reviewEntryIds, deckLists)
        val logs = container.vocab.reviewLogSince(lang, 0)
        overview = reviewOverview(entries, logs, settings.dailyNewCards, now, intervals = intervals)
        decks = deckLists
        suspendedDecks = suspendedDeckIds(deckLists, suspended)
        if (canChooseDeck) deckCounts = countVocabDeckCards(all, active, now) + countVocabScopes(all, active, now)
        listNames = decks.associate { it.id to vocabDeckPath(it, decks) }
        streak = activityStreak(container.database.activity().observe(lang).first(), localToday(), logs,
            container.database.shadowAttempts().observe(lang).first())
    }

    private fun begin(cards: List<VocabEntry>, learned: Boolean) {
        pronunciationStats = CardPronunciationStats()
        isLearnedReview = learned
        session = ReviewSession(cards)
        show()
        if (current == null) finish() else { stage = ReviewStage.REVIEW }
    }

    fun startReview(box: Int? = null) = run {
        val now = nowMs()
        val dayStart = VocabSrs.startOfDayMs(now)
        val entries = activeScopedEntries()
        val remaining = remainingNewCards(container.vocab.reviewLogSince(lang, 0), settings.dailyNewCards, dayStart)
        val ids = buildReviewQueue(entries.map { it.reviewCard() }, now, dayStart, remaining, box).map { it.id }
        begin(ids.mapNotNull { id -> entries.firstOrNull { it.id == id } }, learned = false)
    }

    fun startLearnedReview() = run {
        begin(
            activeScopedEntries().filter { it.learned }.sortedBy { it.lastReviewedAtMs },
            learned = true,
        )
    }

    private fun show() {
        meaningOptionsJob?.cancel()
        meaningOptions = emptyList()
        sentenceTranslation = null; sentenceTranslationError = false; sentenceTranslationLoading = false
        shadowingController.cancel()
        slot = current?.let(::CardSlot)
        current?.let(::setShadowTarget)
    }

    fun answer(answer: VocabAnswer) = run {
        val state = session ?: return@run
        val shown = state.current ?: return@run
        // Sync may have changed or removed the card since the session started.
        val before = container.vocab.getById(shown.id)
        val answered = before?.let {
            val now = nowMs()
            val after = before.afterReview(answer, now, intervals)
            container.vocab.recordReview(after, ReviewLogEntry(entryId = before.id, lang = before.lang, timestampMs = now,
                knew = answer != VocabAnswer.FORGOT, boxBefore = before.reviewBox, boxAfter = after.reviewBox))
                ?.let { log -> SessionAnswer(before, answer, after, log, requeued = !isLearnedReview && answer == VocabAnswer.FORGOT) }
        }
        session = if (answered == null) state.remove(shown.id) else state.answered(answered)
        show()
        if (current == null) finish()
    }

    fun delete() = run {
        val state = session ?: return@run
        val entry = state.current ?: return@run
        container.vocab.delete(entry)
        session = state.remove(entry.id)
        show()
        if (current == null) finish()
    }

    fun undo() = run {
        val state = session ?: return@run
        val last = state.undoableAnswer ?: return@run
        container.vocab.undoReview(last.before, last.logId)
        session = state.undo()
        show()
    }

    /** Updates the visible card and the snapshots used by undo. */
    fun edit(updated: VocabEntry) = run {
        val active = current?.takeIf { it.id == updated.id } ?: return@run
        fun VocabEntry.patched() = if (id == updated.id) copy(
            word = updated.word, meaning = updated.meaning, sentence = updated.sentence, imageBase64 = updated.imageBase64,
        ) else this
        val now = active.patched()
        container.vocab.editCard(now)
        session = session?.let { s -> s.copy(cards = s.cards.map { it.patched() },
            answers = s.answers.map { it.copy(before = it.before.patched(), after = it.after.patched()) }) }
        val changedText = slot?.entry?.let { it.word != now.word || it.sentence != now.sentence } == true
        if (changedText) {
            meaningOptionsCache.keys.removeAll { it.first == now.id }
            show()
        } else slot?.entry = now
    }

    private fun finish() {
        val now = nowMs()
        // The same rule as the statistics screen: long pauses and time in the background do not count.
        studyTimeMs = (reviewMinutesByDate(session?.answers.orEmpty().map {
            ReviewLogEntry(entryId = it.before.id, lang = lang, timestampMs = it.after.lastReviewedAtMs ?: now, knew = true, boxBefore = 1, boxAfter = 1)
        }).values.sum() * 60_000).toLong()
        viewModelScope.launch {
            try {
                val entries = activeScopedEntries()
                nextScheduledAtMs = entries.filter { !it.learned && it.nextReviewAtMs > now }.minOfOrNull { it.nextReviewAtMs }
                dayTotals = reviewDayTotals(container.vocab.reviewLogSince(lang, VocabSrs.startOfDayMs(now)), VocabSrs.startOfDayMs(now))
            } catch (e: CancellationException) { throw e } catch (_: Exception) { failed = true }
        }
        stage = ReviewStage.SUMMARY
    }

    fun backToOverview() { shadowingController.cancel(); stage = ReviewStage.OVERVIEW; session = null; slot = null; load() }

    fun translateSentence() {
        val entry = current ?: return
        if (entry.sentence.isBlank()) return
        val requested = slot
        val target = meaningTarget
        sentenceTranslationLoading = true; sentenceTranslationError = false
        viewModelScope.launch {
            val result = try {
                container.translations(settings).translateTextWithSource(entry.sentence, entry.lang, target)
            } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }
            if (slot !== requested || meaningTarget != target) return@launch
            result.fold({ sentenceTranslation = it }, { sentenceTranslationError = true })
            sentenceTranslationLoading = false
        }
    }

    override fun onCleared() { meaningOptionsJob?.cancel(); shadowingController.cancel() }
}

/** Same rule as the dictionary sheet: meanings in the chosen language unless it is the card's own language. */
internal fun meaningTarget(cardLang: String, settings: AppSettings): String =
    settings.meaningLang.takeIf { it != cardLang } ?: if (cardLang == Languages.PERSIAN.code) Languages.ENGLISH.code else Languages.PERSIAN.code

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewScreen(container: AppContainer, settings: AppSettings, onBack: () -> Unit = {}, onOpenSettings: () -> Unit = {}, listScope: Long = VOCAB_SCOPE_ALL, reviewEntryIds: Set<Long>? = null, onOpenDatasets: () -> Unit = {}, onReviewingCardsChanged: (Boolean) -> Unit = {}, onBrowseCards: (() -> Unit)? = null, onManageDecks: (() -> Unit)? = null) {
    val vm = viewModel(key = "review:${container.hashCode()}:${settings.learningLang}:${settings.dailyNewCards}:${settings.reviewIntervalDays}:$listScope:${reviewEntryIds?.hashCode()}") { ReviewViewModel(container, settings, listScope, reviewEntryIds) }
    val snackbar = remember { SnackbarHostState() }
    val tts = remember { createTts() }
    val cardAudio = rememberCardAudio(tts)
    var revealedSlot by remember { mutableStateOf<CardSlot?>(null) }
    var dictationExample by remember(vm.slot) { mutableStateOf<DictationSentence?>(null) }
    var dictionaryWord by remember(if (LocalDesktopLayout.current) vm.slot else null) { mutableStateOf<String?>(null) }
    var clipsWord by remember { mutableStateOf<String?>(null) }
    val appVm = viewModel(key = "review-dictionary:${container.hashCode()}") { com.ziaee.zabankhan.app.AppViewModel(container) }
    // Entries whose word has clips; looked up once per card, only while the setting is on.
    val clipEntries = remember { mutableStateListOf<Long>() }
    LaunchedEffect(settings.videoSuggestionsEnabled, vm.current?.id) {
        val entry = vm.current ?: return@LaunchedEffect
        if (!settings.videoSuggestionsEnabled || entry.id in clipEntries) return@LaunchedEffect
        val language = Languages.byCode(entry.lang) ?: return@LaunchedEffect
        if (runCatching { container.videoPronunciation.search(language, entry.word) }.getOrNull().orEmpty().isNotEmpty()) clipEntries.add(entry.id)
    }
    val permission = rememberMicPermission()
    var pendingPractice by remember { mutableStateOf(false) }
    var showModel by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val language = learningSpeechLanguage(requireNotNull(settings.learningLang))
    val support = remember(language) { recognitionSupport(language) }
    val manager = remember(language) { VoskModelManager(language) }
    var downloadProgress by remember(language) { mutableStateOf<Float?>(null) }
    val modelFailed = stringResource(Res.string.shadowing_model_failed)
    val onDeviceUnavailable = stringResource(Res.string.g_on_device_unavailable)
    fun enablePractice() {
        if (!permission.granted) { pendingPractice = true; permission.request(); return }
        if (settings.speechRecognitionEngine == "offline" && support.downloadableModels && language.offlineSpeechModel != null && !manager.isInstalled()) {
            showModel = true; vm.setPronunciation(false)
        } else if (settings.speechRecognitionEngine != "offline" || support.onDeviceAvailable || (support.downloadableModels && language.offlineSpeechModel == null)) vm.setPronunciation(true)
        else scope.launch { snackbar.showSnackbar(onDeviceUnavailable) }
    }
    LaunchedEffect(permission.granted) { if (pendingPractice && permission.granted) { pendingPractice = false; enablePractice() } }
    LaunchedEffect(vm.stage) { if (vm.stage == ReviewStage.REVIEW && vm.pronunciationEnabled) enablePractice() }
    DisposableEffect(vm) { onDispose { vm.cancelCardRecording() } }
    if (showModel) ShadowingModelDialog(downloadProgress, support.systemAvailable, { showModel = false }, onDownload = {
        downloadProgress = 0f
        scope.launch {
            try { manager.download(container.http) { downloadProgress = it }; showModel = false; vm.setPronunciation(true) }
            catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { snackbar.showSnackbar(modelFailed) }
            finally { downloadProgress = null }
        }
    }, onUseAndroid = {
        scope.launch { container.settings.setSpeechRecognitionEngine("system"); RecognitionSettings.engine = "system"; showModel = false; vm.setPronunciation(true) }
    }, modelLanguage = languageName(language), modelSizeMb = language.offlineSpeechModel?.downloadMb ?: 0, systemLabel = stringResource(Res.string.shadowing_use_android_engine))
    var editing by remember { mutableStateOf<VocabEntry?>(null) }
    var confirmDelete by remember(vm.stage, vm.slot, vm.busy) { mutableStateOf(false) }
    val currentRevealed = vm.slot != null && vm.slot === revealedSlot
    DesktopShortcuts { event ->
        if (dictationExample != null) return@DesktopShortcuts false
        if (event.commandPressed || event.isAltPressed) return@DesktopShortcuts false
        if (event.key == Key.Escape) {
            if (vm.stage == ReviewStage.OVERVIEW) onBack() else vm.backToOverview()
            return@DesktopShortcuts true
        }
        val slot = vm.slot?.takeIf { vm.stage == ReviewStage.REVIEW && !vm.busy } ?: return@DesktopShortcuts false
        val answer = when (event.key) {
            Key.Spacebar, Key.Enter, Key.NumPadEnter -> {
                if (currentRevealed) return@DesktopShortcuts false
                revealedSlot = slot
                return@DesktopShortcuts true
            }
            Key.One, Key.NumPad1 -> VocabAnswer.FORGOT
            Key.Two, Key.NumPad2 -> {
                if (!vm.hasHardAnswer(slot.entry, nowMs())) return@DesktopShortcuts false
                VocabAnswer.HARD
            }
            Key.Three, Key.Four, Key.NumPad3, Key.NumPad4 -> VocabAnswer.KNEW
            else -> return@DesktopShortcuts false
        }
        if (!currentRevealed) return@DesktopShortcuts false
        dictionaryWord = null
        vm.answer(answer)
        true
    }
    SectionTour(TourSection.CARDS, ready = vm.stage == ReviewStage.REVIEW && vm.slot != null && !vm.busy && dictionaryWord == null && dictationExample == null && !showModel,
        // The answers and the word's meaning are on the other side of the card.
        onStep = { if (it == TourTarget.ANSWERS) revealedSlot = vm.slot })
    LaunchedEffect(settings.meaningLang) { vm.selectMeaningTarget(meaningTarget(requireNotNull(settings.learningLang), settings)) }
    LaunchedEffect(currentRevealed, vm.slot, vm.current?.word, vm.current?.sentence, vm.meaningTarget) {
        if (currentRevealed) vm.loadMeaningOptions()
    }
    LaunchedEffect(vm.stage) { if (vm.stage == ReviewStage.OVERVIEW) vm.load() }
    LaunchedEffect(vm.stage) { onReviewingCardsChanged(vm.stage == ReviewStage.REVIEW) }
    val reviewSaveError = stringResource(Res.string.review_save_error)
    LaunchedEffect(vm.failed, vm.stage) {
        if (vm.failed && vm.stage == ReviewStage.REVIEW) snackbar.showSnackbar(reviewSaveError)
    }
    LaunchedEffect(vm.slot, currentRevealed) {
        cardAudio.stop()
        val card = vm.current ?: return@LaunchedEffect
        if (currentRevealed) vm.translateSentence()
        val autoplay = settings.reviewAudioAutoplay
        when {
            currentRevealed && autoplay.back -> flashcardSentenceAudioText(card)?.let { cardAudio.play(it, card.lang, settings) }
            !currentRevealed && autoplay.front -> flashcardWordAudioText(card)?.let { cardAudio.play(it, card.lang, settings) }
        }
    }
    // Held so the card container does not collapse while the slot is briefly null between answers.
    var lastSlot by remember { mutableStateOf<CardSlot?>(null) }
    LaunchedEffect(vm.slot) { vm.slot?.let { lastSlot = it } }
    LaunchedEffect(vm.stage) { if (vm.stage != ReviewStage.REVIEW) lastSlot = null }
    editing?.let { e ->
        VocabEditDialog(e, onDismiss = { editing = null }) {
            vm.edit(it)
            editing = null
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(Res.string.review_delete_card_title)) },
            text = { Text(stringResource(Res.string.review_delete_card_message)) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; vm.delete() }) {
                    Text(stringResource(Res.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text(stringResource(Res.string.action_cancel))
                }
            },
        )
    }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            EditorialTopAppBar(
                title = stringResource(Res.string.vocab_review_title),
                back = { if (vm.stage == ReviewStage.OVERVIEW) onBack() else vm.backToOverview() },
                backLabel = stringResource(Res.string.accessibility_back),
                windowInsets = TopAppBarDefaults.windowInsets,
                actions = {
                    if (vm.stage == ReviewStage.REVIEW) IconToggleButton(checked = vm.pronunciationEnabled, onCheckedChange = { if (it) enablePractice() else vm.setPronunciation(false) }, modifier = Modifier.tourTarget(TourTarget.PRONOUNCE), colors = IconButtonDefaults.iconToggleButtonColors(
                        contentColor = MaterialTheme.colorScheme.tertiary,
                        checkedContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        checkedContentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    )) {
                        Icon(Icons.Default.Mic, stringResource(Res.string.review_pronunciation_practice))
                    }
                    // Off until the card is turned: the dictation shows the word and its meaning.
                    if (vm.stage == ReviewStage.REVIEW) IconButton(
                        onClick = {
                            vm.slot?.entry?.let { entry ->
                                vm.cancelCardRecording()
                                cardAudio.stop()
                                dictationExample = flashcardDictation(entry, vm.sentenceTranslation?.text, vm.meaningTarget)
                            }
                        },
                        enabled = currentRevealed && !vm.busy && vm.slot?.entry?.sentence?.isNotBlank() == true,
                        colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.primary),
                    ) { Icon(Icons.Default.Keyboard, stringResource(Res.string.review_example_dictation)) }
                    if (vm.stage == ReviewStage.REVIEW) IconButton(onClick = vm::undo, enabled = vm.canUndo) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = stringResource(Res.string.review_undo))
                    }
                    IconButton(onClick = onOpenSettings) { Icon(Icons.Default.Settings, stringResource(Res.string.review_open_settings)) }
                }
            )
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).padding(horizontal = if (vm.stage == ReviewStage.REVIEW) 12.dp else 20.dp)) {
            when {
                vm.loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                vm.stage == ReviewStage.OVERVIEW -> vm.overview?.let { ReviewOverviewPane(vm, it, onOpenDatasets, onBrowseCards, onManageDecks) }
                    ?: if (vm.failed) TextButton(onClick = vm::load, modifier = Modifier.align(Alignment.Center)) { Text(stringResource(Res.string.retry)) } else Unit
                vm.stage == ReviewStage.SUMMARY -> ReviewSummary(vm) { vm.backToOverview() }
                else -> {
                    val dir = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
                    AnimatedContent(
                        targetState = vm.slot ?: lastSlot,
                        transitionSpec = { (slideInHorizontally { dir * it / 4 } + fadeIn(tween(220))) togetherWith (slideOutHorizontally { -dir * it / 4 } + fadeOut(tween(160))) using SizeTransform(clip = false) },
                        modifier = Modifier.fillMaxSize(),
                        label = "card"
                    ) { slot ->
                        slot?.let { sl ->
                            ReviewCard(vm, sl.entry, sl === revealedSlot, sl === vm.slot && !vm.busy,
                                hasClips = settings.videoSuggestionsEnabled && sl.entry.id in clipEntries,
                                onVideo = { clipsWord = sl.entry.word },
                                onReveal = { revealedSlot = sl },
                                onPlay = { text ->
                                    vm.cancelCardRecording()
                                    cardAudio.play(text, sl.entry.lang, settings, toggle = true)
                                },
                                onStopAudio = cardAudio::stop,
                                onLookup = { dictionaryWord = it },
                                onEdit = { editing = sl.entry },
                                onDelete = { confirmDelete = true })
                        }
                    }
                }
            }
        }
    }
    dictationExample?.let { example ->
        val close = { dictationExample = null }
        Dialog(close, keyboardDialogProperties) {
            Surface(Modifier.fillMaxSize(), color = interactiveLessonColors().page) {
                Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                    DictationScreen(
                        settings.copy(learningLang = vm.current?.lang, meaningLang = vm.meaningTarget),
                        example = example,
                        back = close,
                    )
                }
            }
        }
    }
    clipsWord?.let { word ->
        com.ziaee.zabankhan.watch.PronunciationClipsDialog(appVm, settings, requireNotNull(Languages.byCode(requireNotNull(settings.learningLang))), word,
            openVideo = { id, start -> clipsWord = null; container.watchRequests.tryEmit(id to start) }) { clipsWord = null }
    }
    dictionaryWord?.let { word ->
        val lang = requireNotNull(settings.learningLang)
        com.ziaee.zabankhan.ui.reader.DictionarySheet(
            vm = appVm,
            settings = settings,
            text = TextDocument(id = 0L, lang = lang, title = word, body = word),
            selection = com.ziaee.zabankhan.ui.reader.ReaderSelection(word, word, 0 until word.length, false),
            words = emptyList(), highlights = emptyList(), dismiss = { dictionaryWord = null }
        )
    }
}

@Composable
private fun ReviewOverviewPane(vm: ReviewViewModel, o: ReviewOverview, onOpenDatasets: () -> Unit, onBrowseCards: (() -> Unit)?, onManageDecks: (() -> Unit)?) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val scopeName = vm.deckName ?: stringResource(
            if (vm.selectedDeckId == VOCAB_SCOPE_UNFILED) Res.string.b_words_vocab_list_uncategorized
            else Res.string.b_words_vocab_list_all,
        )
        var chooseDeck by rememberSaveable { mutableStateOf(false) }
        var expandedIds by rememberSaveable { mutableStateOf(longArrayOf()) }
        if (vm.canChooseDeck && vm.decks.isNotEmpty()) {
            OutlinedButton(onClick = { chooseDeck = !chooseDeck }, enabled = !vm.busy, modifier = Modifier.fillMaxWidth()) {
                Text(scopeName, modifier = Modifier.weight(1f), style = contentStyle(scopeName))
                Icon(
                    if (chooseDeck) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    stringResource(if (chooseDeck) Res.string.vocab_deck_selector_collapse else Res.string.vocab_deck_selector_expand),
                )
            }
            if (chooseDeck) {
                fun selectDeck(id: Long) {
                    if (vm.busy) return
                    chooseDeck = false
                    vm.selectDeck(id)
                }
                DeckTree(
                    decks = remember(vm.decks, vm.deckCounts) { decksWithCards(vm.decks.filterNot { it.archived }, vm.deckCounts) },
                    expandedIds = remember(expandedIds) { expandedIds.toSet() },
                    onToggle = { expandedIds = expandedIds.toggleExpandedDeck(it) },
                    onSelect = ::selectDeck,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                    selectedId = vm.selectedDeckId,
                    suspendedIds = vm.suspendedDecks,
                    counts = vm.deckCounts,
                )
            }
        } else {
            Text(scopeName, style = MaterialTheme.typography.titleMedium.merge(contentStyle(scopeName)))
        }
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val total = o.reviewedToday + o.dueCount + o.newCount
            GoalRing(o.reviewedToday, total, Modifier.size(72.dp))
            Spacer(Modifier.width(16.dp))
            Column {
                Text(stringResource(Res.string.review_goal_progress, o.reviewedToday, total))
                Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.secondaryContainer) {
                    Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.LocalFireDepartment, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                        Text(stringResource(Res.string.review_streak, vm.streak), style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            Metric(o.dueCount.toString(), stringResource(Res.string.review_due_count))
            Metric(o.newCount.toString(), stringResource(Res.string.review_new_count))
            Metric(stringResource(Res.string.review_minutes_short, o.estimatedMinutes), stringResource(Res.string.review_estimated_time))
        }
        if (o.dueCount + o.newCount == 0) {
            Text(
                stringResource(if (o.newCapReached) Res.string.review_new_cap_reached else Res.string.review_no_cards_due),
                style = MaterialTheme.typography.bodyMedium
            )
        }
        Button(onClick = { vm.startReview() }, enabled = o.dueCount + o.newCount > 0 && !vm.busy, modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp).heightIn(min = 52.dp)) {
            Icon(Icons.Default.PlayArrow, null); Spacer(Modifier.width(8.dp)); Text(stringResource(Res.string.review_start))
        }
        if (onBrowseCards != null) {
            OutlinedButton(onClick = onBrowseCards, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(Res.string.vocab_browse_cards))
            }
        }
        if (onManageDecks != null) {
            OutlinedButton(onClick = onManageDecks, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(Res.string.vocab_manage_decks))
            }
        }
        OutlinedButton(onClick = onOpenDatasets, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(Res.string.dataset_home_title))
        }
        Text(stringResource(Res.string.review_box_tap_hint), style = MaterialTheme.typography.labelSmall)
        Spacer(Modifier.height(4.dp))
        BoxLadder(o.boxes, onBoxClick = { vm.startReview(it) })
        LearnedWordsCard(vm, o.learnedCount, o.learnedReviewedToday)
    }
}

@Composable
private fun LearnedWordsCard(vm: ReviewViewModel, learnedCount: Int, reviewedToday: Int) {
    EditorialCard(Modifier.padding(vertical = 4.dp)) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.EmojiEvents, null, tint = MaterialTheme.colorScheme.tertiary)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(Res.string.review_learned_box, LEARNED_REVIEW_BOX), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(Res.string.review_learned_count, learnedCount), style = MaterialTheme.typography.bodySmall)
                    if (reviewedToday > 0) {
                        Text(stringResource(Res.string.review_learned_reviewed_today, reviewedToday), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Button(onClick = { vm.startLearnedReview() }, enabled = learnedCount > 0 && !vm.busy) {
                    Text(stringResource(Res.string.review_learned_start))
                }
            }
        }
    }
}

@Composable
private fun GoalRing(done: Int, goal: Int, modifier: Modifier = Modifier) {
    val track = MaterialTheme.colorScheme.outlineVariant
    val fill = MaterialTheme.colorScheme.primary
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(4.dp)) {
            val stroke = Stroke(width = 8.dp.toPx(), cap = StrokeCap.Round)
            drawArc(track, 0f, 360f, false, style = stroke)
            drawArc(fill, -90f, (done.toFloat() / goal.coerceAtLeast(1)).coerceIn(0f, 1f) * 360f, false, style = stroke)
        }
        Text("$done/$goal", style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

@Composable private fun Metric(value: String, label: String) = Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Text(value, style = MaterialTheme.typography.titleLarge); Text(label, style = MaterialTheme.typography.labelSmall)
}

@Composable
private fun BoxLadder(boxes: List<ReviewBoxSummary>, onBoxClick: (Int) -> Unit) {
    val icons = listOf(Icons.Default.School, Icons.Default.AutoStories, Icons.Default.Psychology, Icons.AutoMirrored.Filled.TrendingUp, Icons.Default.Style)
    val fractions = boxBarFractions(boxes.map { it.count })
    boxes.forEachIndexed { i, box ->
        val enabled = box.dueCount > 0
        val color = boxColor(box.box)
        EditorialCard(Modifier.padding(vertical = 4.dp), onClick = { onBoxClick(box.box) }, enabled = enabled) {
            Column(Modifier.padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(icons[(box.box - 1).coerceIn(0, icons.lastIndex)], null, tint = color); Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(Res.string.review_box_label, box.box), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(Res.string.review_box_details, box.count, box.intervalDays.toInt(), box.dueCount), style = MaterialTheme.typography.bodySmall)
                    }
                    Text(box.nextReviewAtMs?.let { dateLabel(it) } ?: "—", style = MaterialTheme.typography.labelSmall)
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                        Box(Modifier.fillMaxWidth(fractions[i]).fillMaxHeight().background(color))
                    }
                    if (enabled) {
                        Spacer(Modifier.width(8.dp))
                        Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.primary) {
                            Text(box.dueCount.toString(), Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BoxDots(box: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (i in 1..maxOf(box, VocabSrs.DEFAULT_INTERVAL_DAYS.size)) {
            val target = if (i <= box) boxColor(i) else MaterialTheme.colorScheme.outlineVariant
            val color by animateColorAsState(target, label = "dot")
            Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        }
    }
}

@Composable
private fun AccuracyRing(percent: Int) {
    val track = MaterialTheme.colorScheme.outlineVariant
    val fill = MaterialTheme.colorScheme.primary
    Box(Modifier.size(96.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(6.dp)) {
            val stroke = Stroke(width = 10.dp.toPx(), cap = StrokeCap.Round)
            drawArc(track, 0f, 360f, false, style = stroke)
            drawArc(fill, -90f, percent.coerceIn(0, 100) / 100f * 360f, false, style = stroke)
        }
        Text("$percent%", style = MaterialTheme.typography.titleMedium, maxLines = 1)
    }
}

/** Centered, direction-from-content text: Persian meanings RTL, learning-language text LTR, without flipping the screen. */
private fun centeredContent(base: TextStyle) = base.copy(textDirection = TextDirection.Content, textAlign = TextAlign.Center)

@Composable
private fun ReviewCard(
    vm: ReviewViewModel,
    entry: VocabEntry,
    revealed: Boolean,
    interactive: Boolean,
    onReveal: () -> Unit,
    onPlay: (String) -> Unit,
    onStopAudio: () -> Unit,
    onLookup: (String) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    hasClips: Boolean = false,
    onVideo: () -> Unit = {},
) {
    val session = vm.session
    val screenDirection = LocalLayoutDirection.current
    ReviewCardLayout(
        header = {
            entry.listId?.let { vm.listNames[it] }?.let { cornerLabel ->
                Text(cornerLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
            }
            val position = session?.progressPosition ?: 0
            val total = session?.totalCards ?: 0
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.tourTarget(TourTarget.BOXES, enabled = interactive)) { BoxDots(entry.reviewBox) }
                if (hasClips) IconButton(onClick = onVideo, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Videocam, stringResource(Res.string.pronunciation_suggestions), tint = MaterialTheme.colorScheme.primary)
                }
                Text(stringResource(Res.string.review_progress, position, total), style = MaterialTheme.typography.labelLarge)
            }
            LinearProgressIndicator(progress = { if (total == 0) 0f else position.toFloat() / total }, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
        },
        card = { cardModifier ->
            val phase by vm.shadowing.collectAsState()
            EntryFlashcard(
                entry = entry,
                revealed = revealed,
                interactive = interactive,
                onFlip = onReveal,
                onPlayWord = { onPlay(entry.word) },
                onPlaySentence = { onPlay(entry.sentence) },
                sentenceTranslation = if (entry.id == vm.current?.id) vm.sentenceTranslation else null,
                sentenceTranslationLoading = vm.sentenceTranslationLoading,
                sentenceTranslationError = vm.sentenceTranslationError,
                meaningOptions = if (entry.id == vm.current?.id) vm.meaningOptions else emptyList(),
                meaningTarget = vm.meaningTarget,
                onMeaningSelected = { vm.edit(entry.copy(meaning = it)) },
                onLookup = onLookup,
                menu = { CardMenu(interactive, screenDirection, onEdit, onDelete) },
                speaking = interactive && (phase == ShadowPhase.Recording || phase == ShadowPhase.Saving),
                modifier = cardModifier.tourTarget(TourTarget.CARD, enabled = interactive)
            )
        },
        practice = {
        val expected = flashcardShadowText(entry)
        if (revealed && interactive && vm.pronunciationEnabled && expected != null) {
            val phase by vm.shadowing.collectAsState()
            CardShadowingRow(ShadowingState(phase, vm.hasRecording), vm.live, learningSpeechLanguage(entry.lang), expected,
                // Also drops audio that is still loading; it would start in the middle of the take.
                onPressStart = { onStopAudio(); vm.startCardRecording() }, onPressEnd = vm::endCardRecording,
                onPressCancel = vm::cancelCardRecording, onReplayMine = { onStopAudio(); vm.replayCardRecording() })
        }
        }
    ) {
        Box(Modifier.tourTarget(TourTarget.ANSWERS, enabled = interactive)) {
        if (!revealed) Button(onClick = onReveal, enabled = interactive, modifier = Modifier.fillMaxWidth()) { Text(stringResource(Res.string.vocab_reveal_meaning)) }
        // Not mirrored in Persian: "good", the most used answer, stays under the right thumb.
        else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Absolute.spacedBy(8.dp)) {
            val thisSession = stringResource(Res.string.interval_this_session)
            val state = entry.srsState()
            val now = nowMs()
            val hasHardAnswer = vm.hasHardAnswer(entry, now)
            val againHint = if (vm.isLearnedReview) stringResource(Res.string.review_box_label, 1) else thisSession
            ReviewAnswerButton(stringResource(Res.string.vocab_answer_again), againHint, Modifier.weight(1f), MaterialTheme.colorScheme.error, interactive) { vm.answer(VocabAnswer.FORGOT) }
            // A card still being learned has no "hard": plain Leitner, right or wrong.
            if (hasHardAnswer) ReviewAnswerButton(stringResource(Res.string.vocab_answer_hard), if (vm.isLearnedReview) null else intervalLabel(VocabSrs.previewIntervalDays(state, VocabAnswer.HARD, vm.intervals, now)), Modifier.weight(1f), enabled = interactive) { vm.answer(VocabAnswer.HARD) }
            val goodHint = when {
                vm.isLearnedReview -> null
                entry.afterReview(VocabAnswer.KNEW, now, vm.intervals).learned ->
                    stringResource(Res.string.review_box_label, LEARNED_REVIEW_BOX)
                else -> intervalLabel(VocabSrs.previewIntervalDays(state, VocabAnswer.KNEW, vm.intervals, now))
            }
            ReviewAnswerButton(stringResource(Res.string.vocab_answer_good), goodHint, Modifier.weight(1f), MaterialTheme.colorScheme.primary, interactive) { vm.answer(VocabAnswer.KNEW) }
        }
        }
    }
}

private fun ReviewViewModel.hasHardAnswer(entry: VocabEntry, now: Long) =
    isLearnedReview || !VocabSrs.isLearningStep(entry.srsState(), now)

/** Required fix over FrenchReader: the card takes the remaining height and scrolls inside; [answers] stay pinned on screen. */
@Composable
internal fun ReviewCardLayout(header: @Composable ColumnScope.() -> Unit, card: @Composable (Modifier) -> Unit, practice: @Composable () -> Unit = {}, answers: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(8.dp))
        header()
        card(Modifier.weight(1f).fillMaxWidth())
        practice()
        Spacer(Modifier.height(14.dp))
        answers()
        Spacer(Modifier.height(12.dp))
    }
}

/** FrenchReader FlipCard, filling the height it is given; each face scrolls on its own. */
@Composable
private fun FlipCard(revealed: Boolean, onFlip: () -> Unit, interactive: Boolean, modifier: Modifier, backScroll: ScrollState,
    front: @Composable ColumnScope.() -> Unit, back: @Composable ColumnScope.() -> Unit) {
    val rotation by animateFloatAsState(if (revealed) 180f else 0f, tween(350), label = "flip")
    val density = LocalDensity.current.density
    Card(
        modifier.graphicsLayer { rotationY = rotation; cameraDistance = 12f * density }
            .clip(CardDefaults.shape) // keeps the mouse-over tint inside the rounded corners
            .clickable(enabled = interactive && !revealed, role = Role.Button, onClick = onFlip)
    ) {
        if (rotation <= 90f) CardFace(Modifier, front)
        else CardFace(Modifier.graphicsLayer { rotationY = 180f }, back, Arrangement.Top, backScroll)
    }
}

@Composable
private fun CardFace(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) = CardFace(modifier, content, Arrangement.Center)

@Composable
private fun CardFace(modifier: Modifier, content: @Composable ColumnScope.() -> Unit, arrangement: Arrangement.Vertical, scroll: ScrollState = rememberScrollState()) = BoxWithConstraints(modifier.fillMaxSize()) {
    // heightIn(min = viewport) keeps short cards centred; long ones scroll inside the card.
    Column(Modifier.fillMaxWidth().verticalScroll(scroll).heightIn(min = maxHeight).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = arrangement, horizontalAlignment = Alignment.CenterHorizontally, content = content)
}

@Composable
internal fun EntryFlashcard(
    entry: VocabEntry,
    revealed: Boolean,
    interactive: Boolean,
    onFlip: () -> Unit,
    onPlayWord: () -> Unit,
    onPlaySentence: () -> Unit,
    sentenceTranslation: ExampleTranslation?,
    sentenceTranslationLoading: Boolean,
    sentenceTranslationError: Boolean,
    @Suppress("UNUSED_PARAMETER") onEdit: () -> Unit = {}, // Named argument used by the iOS UI tests.
    modifier: Modifier,
    meaningOptions: List<MeaningOption> = emptyList(),
    meaningTarget: String = Languages.PERSIAN.code,
    onMeaningSelected: (String) -> Unit = {},
    onLookup: (String) -> Unit = {},
    menu: @Composable () -> Unit = {},
    speaking: Boolean = false,
) {
    var appliedMeaning by remember(entry.id, entry.word, entry.sentence, meaningTarget) { mutableStateOf<String?>(null) }
    var previousMeaning by remember(entry.id, entry.word, entry.sentence, meaningTarget) { mutableStateOf<String?>(null) }
    val cardLanguage = requireNotNull(Languages.byCode(entry.lang))
    val meaningLanguage = Languages.byCode(meaningTarget) ?: cardLanguage
    val lookup: (String) -> Unit = { if (interactive) onLookup(it) }
    val wordStyle = centeredContent(MaterialTheme.typography.headlineMedium)
    val backScroll = rememberScrollState()
    var sentenceTop by remember { mutableIntStateOf(0) }
    // The voice panel takes room from the card, more with every line of words, so the sentence to read moves to the top.
    LaunchedEffect(speaking, backScroll.maxValue) { if (speaking) backScroll.animateScrollTo(sentenceTop) }
    val hasWordAudio = flashcardWordAudioText(entry) != null // a Persian front has no French voice
    FlipCard(
        backScroll = backScroll,
        revealed = revealed,
        onFlip = onFlip,
        interactive = interactive,
        modifier = modifier,
        front = {
            CardAudioRow(cardLanguage) {
                Box(Modifier.size(48.dp)) { menu() } // balances the speaker so the word stays centred on the card
                Text(entry.word, style = wordStyle, modifier = Modifier.weight(1f))
                if (hasWordAudio) WordAudioButton(interactive, onPlayWord) else Spacer(Modifier.size(48.dp))
            }
            Spacer(Modifier.height(12.dp))
            Text(stringResource(Res.string.review_tap_to_reveal), style = MaterialTheme.typography.labelSmall)
        },
        back = {
            CardAudioRow(cardLanguage) {
                Box(Modifier.size(48.dp)) { menu() }
                SelectableCardText(entry.word, wordStyle, cardLanguage, lookup, modifier = Modifier.weight(1f))
                if (hasWordAudio) WordAudioButton(interactive, onPlayWord) else Spacer(Modifier.size(48.dp))
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            FlashcardImage(entry.imageBase64, Modifier.padding(bottom = 12.dp), entry.lang, entry.word, large = true)
            val (meaning, alternatives) = splitMeaning(entry.meaning)
            meaning?.let {
                SelectableCardText(it, centeredContent(MaterialTheme.typography.titleMedium), meaningLanguage, lookup)
                Spacer(Modifier.height(8.dp))
            }
            alternatives.forEach {
                SelectableCardText(it, centeredContent(MaterialTheme.typography.bodyMedium), meaningLanguage, lookup, MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (alternatives.isNotEmpty()) Spacer(Modifier.height(8.dp))
            if (revealed && meaningOptions.isNotEmpty()) {
                val options = reviewMeaningOptions(meaningOptions, entry.meaning, appliedMeaning, previousMeaning)
                com.ziaee.zabankhan.ui.reader.MeaningOptionPills(options, appliedMeaning, meaningTarget, enabled = interactive,
                    quietMeaning = previousMeaning) { option ->
                    val replacement = replaceMeaningLine(entry.meaning, option.text, Languages.byCode(entry.lang)?.vocabularyLessonTag)
                    if (replacement.meaning != entry.meaning) {
                        previousMeaning = replacement.previousLine
                        appliedMeaning = option.text
                        onMeaningSelected(replacement.meaning)
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            if (entry.sentence.isNotBlank()) {
                Box(Modifier.onPlaced { sentenceTop = it.positionInParent().y.toInt() }) { CardAudioRow(cardLanguage) {
                    SelectableCardText(entry.sentence, centeredContent(LocalTextStyle.current).copy(fontStyle = FontStyle.Italic), cardLanguage, lookup, modifier = Modifier.weight(1f))
                    IconButton(onClick = onPlaySentence, enabled = interactive) {
                        Icon(Icons.AutoMirrored.Filled.VolumeUp, stringResource(Res.string.accessibility_play_sentence))
                    }
                } }
                when {
                    sentenceTranslationLoading && sentenceTranslation == null -> Text(stringResource(Res.string.translation_loading), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                    sentenceTranslationError -> Text(stringResource(Res.string.error_translation_unavailable), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                    sentenceTranslation != null -> {
                        Text(sentenceTranslation.text, color = MaterialTheme.colorScheme.onSurfaceVariant, fontStyle = FontStyle.Italic, style = centeredContent(MaterialTheme.typography.bodySmall))
                        TranslationSourceIcon(sentenceTranslation)
                    }
                }
            }
        }
    )
}

@Composable
private fun SelectableCardText(text: String, style: TextStyle, language: LanguageSpec, onLookup: (String) -> Unit, color: Color = MaterialTheme.colorScheme.onSurface, modifier: Modifier = Modifier) {
    var value by remember(text) { mutableStateOf(TextFieldValue(text)) }
    var layout by remember(text) { mutableStateOf<TextLayoutResult?>(null) }
    val lookup by rememberUpdatedState(onLookup)
    val clipboard = LocalClipboardManager.current
    var selectingByTouch by remember(text) { mutableStateOf(false) }
    fun updateValue(changed: TextFieldValue, copySelection: Boolean = true, released: Boolean = false) {
        if (copySelection && (released || changed.selection != value.selection) && !changed.selection.collapsed) {
            changed.text.substring(changed.selection.min, changed.selection.max).trim()
                .takeIf(String::isNotEmpty)?.let { clipboard.setText(AnnotatedString(it)) }
        }
        value = changed
    }
    BasicTextField(
        value = value,
        onValueChange = { if (!selectingByTouch) updateValue(it) },
        readOnly = true,
        textStyle = style.copy(color = color),
        modifier = modifier.fillMaxWidth()
            .readOnlyTouchSelection(text, language, layout = { layout }) { range, released ->
                selectingByTouch = !released
                updateValue(value.copy(selection = range), copySelection = released, released = released)
            }.pointerInput(text, language) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                var isTap = !down.isConsumed
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop ||
                        change.uptimeMillis - down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis ||
                        event.changes.size > 1
                    ) isTap = false
                    if (!change.pressed) {
                        if (isTap) {
                            val offset = layout?.getOffsetForPosition(change.position)
                            val word = offset?.let { wordAt(text, it, language)?.text }
                            if (!word.isNullOrBlank()) {
                                value = value.copy(selection = TextRange.Zero)
                                lookup(word)
                            }
                        }
                        break
                    }
                } while (true)
            }
        },
        onTextLayout = { layout = it },
        decorationBox = { inner ->
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center, propagateMinConstraints = true) { inner() }
        },
    )
}

/** The card's row follows the card's language, the words of the menu the [direction] of the screen. */
@Composable
private fun CardMenu(enabled: Boolean, direction: LayoutDirection, onEdit: () -> Unit, onDelete: () -> Unit) {
    var expanded by remember(enabled) { mutableStateOf(false) }
    IconButton(onClick = { expanded = true }, enabled = enabled) {
        Icon(Icons.Default.MoreVert, stringResource(Res.string.review_more_options))
    }
    CompositionLocalProvider(LocalLayoutDirection provides direction) {
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem({ Text(stringResource(Res.string.action_edit)) }, onClick = { expanded = false; onEdit() })
            DropdownMenuItem({ Text(stringResource(Res.string.action_delete)) }, onClick = { expanded = false; onDelete() })
        }
    }
}

/** Text plus speaker laid out in the card language's direction, so every speaker on both faces
 * sits on the same side (end of the line) whatever the app language. */
@Composable
private fun CardAudioRow(language: LanguageSpec, content: @Composable RowScope.() -> Unit) {
    val direction = if (learningSpeechLanguage(language.code).direction == TextDir.RTL) LayoutDirection.Rtl else LayoutDirection.Ltr
    CompositionLocalProvider(LocalLayoutDirection provides direction) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, content = content)
    }
}

@Composable
private fun WordAudioButton(interactive: Boolean, onPlay: () -> Unit) {
    IconButton(onClick = onPlay, enabled = interactive) {
        Icon(Icons.AutoMirrored.Filled.VolumeUp, stringResource(Res.string.accessibility_play_word))
    }
}

@Composable private fun intervalLabel(days: Long): String =
    stringResource(if (days == 1L) Res.string.interval_day else Res.string.interval_days, days.toInt())

@Composable internal fun ReviewAnswerButton(label: String, hint: String?, modifier: Modifier, color: Color = MaterialTheme.colorScheme.onSurface, enabled: Boolean = true, onClick: () -> Unit) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        OutlinedButton(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth(), border = BorderStroke(1.dp, color), colors = ButtonDefaults.outlinedButtonColors(contentColor = color)) { Text(label, maxLines = 1) }
        if (hint != null) Text(hint, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

@Composable private fun ReviewSummary(vm: ReviewViewModel, onClose: () -> Unit) {
    val session = vm.session
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Default.CheckCircle, null, Modifier.size(58.dp), tint = MaterialTheme.colorScheme.primary)
        Text(stringResource(Res.string.review_summary_title), style = MaterialTheme.typography.headlineSmall); Spacer(Modifier.height(12.dp))
        AccuracyRing(session?.accuracy ?: 0); Spacer(Modifier.height(12.dp))
        SummaryLine(stringResource(Res.string.review_summary_cards), vm.dayTotals.cards.toString())
        SummaryLine(stringResource(Res.string.review_summary_forward), vm.dayTotals.movedForward.toString())
        SummaryLine(stringResource(Res.string.review_summary_returned), vm.dayTotals.returnedToBoxOne.toString())
        vm.pronunciationAccuracy?.let { SummaryLine(stringResource(Res.string.review_summary_pronunciation), "$it%") }
        SummaryLine(stringResource(Res.string.review_summary_time), stringResource(Res.string.stats_duration_min, ((vm.studyTimeMs + 59_999) / 60_000).toInt()))
        SummaryLine(stringResource(Res.string.review_summary_next), vm.nextScheduledAtMs?.let { dateLabel(it) } ?: "—")
        Button(onClick = onClose, modifier = Modifier.fillMaxWidth().padding(top = 20.dp)) { Text(stringResource(Res.string.action_close)) }
    }
}
@Composable private fun SummaryLine(label: String, value: String) = Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) { Text(label, Modifier.weight(1f)); Text(value, style = MaterialTheme.typography.titleSmall) }

/** shortcut: FrenchReader prints "d MMM"; KMP has no localized month names, so show days from today instead. */
@Composable private fun dateLabel(ms: Long): String {
    val zone = TimeZone.currentSystemDefault()
    val days = localToday(zone).daysUntil(Instant.fromEpochMilliseconds(ms).toLocalDateTime(zone).date).coerceAtLeast(0)
    return intervalLabel(days.toLong())
}
