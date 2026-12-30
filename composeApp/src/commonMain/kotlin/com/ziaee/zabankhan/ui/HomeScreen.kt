package com.ziaee.zabankhan.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.app.AppViewModel
import com.ziaee.zabankhan.assistant.AssistantFab
import com.ziaee.zabankhan.assistant.generalAssistantContext
import com.ziaee.zabankhan.backup.*
import com.ziaee.zabankhan.data.*
import com.ziaee.zabankhan.discover.*
import com.ziaee.zabankhan.lang.*
import com.ziaee.zabankhan.feedback.HomeFeedbackEntry
import com.ziaee.zabankhan.learning.AlphabetLesson
import com.ziaee.zabankhan.learning.DialoguePreviewLesson
import com.ziaee.zabankhan.learning.LessonDownloadsState
import com.ziaee.zabankhan.learning.hasAlphabetLesson
import com.ziaee.zabankhan.learning.isFinished
import com.ziaee.zabankhan.learning.loadAlphabetLesson
import com.ziaee.zabankhan.learning.loadDialogueBundle
import com.ziaee.zabankhan.plan.*
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.srs.*
import com.ziaee.zabankhan.statistics.*
import com.ziaee.zabankhan.ui.theme.*
import kotlinx.datetime.toLocalDateTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.unit.sp
import com.ziaee.zabankhan.watch.RecentVideo
import com.ziaee.zabankhan.watch.WatchHistory
import com.ziaee.zabankhan.ui.FilledIconButton
import com.ziaee.zabankhan.ui.IconButton
import com.ziaee.zabankhan.ui.Icon

/** Home dashboard ported from French Reader's ui/home/HomeScreen.kt: progress, resume cards, review, then resource cards. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun HomeScreen(
    vm: AppViewModel, settings: AppSettings, open: (Long) -> Unit, add: () -> Unit,
    review: () -> Unit, watch: () -> Unit, progress: () -> Unit = {}, discover: () -> Unit = {},
    grammar: () -> Unit = {}, exams: () -> Unit = {}, openSettings: () -> Unit = {},
    words: () -> Unit = {}, news: () -> Unit = {}, achievements: () -> Unit = {}, watchVideo: (String, String, String) -> Unit = { _, _, _ -> },
    datasets: () -> Unit = {},
    resources: () -> Unit = {},
    shadow: () -> Unit = {},
    feedback: (() -> Unit)? = null,
    openDictionary: () -> Unit = {},
    releaseAnnouncements: () -> Unit = {},
    openLesson: (DialoguePreviewLesson) -> Unit = {},
    library: () -> Unit = {},
    openTab: (String) -> Unit = {},
    planLevel: () -> Unit = {},
    lessonDownloads: LessonDownloadsState? = null,
    openAlphabet: () -> Unit = {},
    openFirstLesson: () -> Unit = {},
    openTours: () -> Unit = {},
    openLeague: () -> Unit = {},
) {
    val motivation by vm.progress.collectAsState()
    motivation?.let { LaunchedEffect(it.weekStart, it.weeklyPoints) { vm.container.league.syncQuietly(it) } }
    val leagueState by vm.container.league.state.collectAsState()
    val leagueScope = rememberCoroutineScope()
    LaunchedEffect(Unit) { vm.container.league.loadInvitation() }
    val lang = requireNotNull(settings.learningLang)
    val spec = requireNotNull(Languages.byCode(lang))
    val recentState by remember(lang) { vm.container.texts.observeRecent(lang) }.collectAsState(initial = null)
    val wordsState by remember(lang) { vm.container.vocab.observeAll(lang) }.collectAsState(initial = null)
    val activityState by remember(lang) { vm.container.database.activity().observe(lang) }.collectAsState(initial = null)
    val attemptsState by remember(lang) { vm.container.database.shadowAttempts().observe(lang) }.collectAsState(initial = null)
    var now by remember { mutableStateOf(nowMs()) }
    var reviewState by remember(lang) { mutableStateOf<List<ReviewLogEntry>?>(null) }
    LaunchedEffect(lang) { while (true) {
        now = nowMs(); reviewState = vm.container.vocab.reviewLogSince(lang, 0); delay(30_000)
    } }
    val continueWatching by produceState<RecentVideo?>(null, lang) { value = WatchHistory(vm.container.cache).read(spec).firstOrNull() }
    val headlineCount by produceState(0, lang) {
        val sources = ContentSources.forLanguage(spec).filterIsInstance<NewsSource>()
        value = loadNews(sources) { NewsFetcher(vm.container.http).fetchItems(it.feedUrl, 25) }.headlines.size
    }
    val offBar = if (isWideDesktop()) emptyList() else tabsOffBar(settings)
    val planState by vm.container.settings.dailyPlan.state.collectAsState(null)
    val level = planState?.levels?.get(lang)
    val reviews = reviewState.orEmpty()
    val reviewMinutes = remember(reviewState) { com.ziaee.zabankhan.statistics.reviewMinutesByDate(reviewState.orEmpty()) }
    val allWords = wordsState.orEmpty()
    val activity = activityState.orEmpty()
    val today = localToday()
    val statsReady = wordsState != null && activityState != null && attemptsState != null && reviewState != null
    val remaining = remainingNewCards(reviews, settings.dailyNewCards, VocabSrs.startOfDayMs(now))
    val decks by remember(vm, lang) { vm.container.vocab.observeLists(lang) }.collectAsState(emptyList())
    val activeCards = remember(allWords, decks, spec, settings.suspendedReviewLessons) {
        excludeSuspendedLessons(excludeArchivedCards(allWords, decks), decks, spec, settings.suspendedReviewLessons)
            .map { it.reviewCard() }
    }
    val due = reviewableCount(activeCards, now, remaining)
    val planShown = planState?.hidden == false
    fun minimizePlan(minimized: Boolean) = vm.action { vm.container.settings.dailyPlan.setMinimized(minimized) }
    fun hidePlan() = vm.action { vm.container.settings.dailyPlan.setHidden(true) }
    LaunchedEffect(lang, level, planShown, today, statsReady, lessonDownloads?.revision) {
        if (level != null && planShown && statsReady) prepareDailyPlan(vm.container, spec, level, settings.dailyGoalMinutes, today)
    }
    val todayKey = planKey(today.toString(), lang)
    val planTargets = planState?.days?.get(todayKey)?.takeIf { level != null && planShown }
    val planPicks = planState?.picks?.get(lang)?.takeIf { it.date == today.toString() }
    val planStatus = planTargets?.let { targets ->
        val facts = remember(activity, planState) {
            planFacts(activity, planState?.lessons.orEmpty())[todayKey] ?: PlanFacts()
        }
        planStatus(targets, facts)
    }
    val start by vm.container.settings.start.state.collectAsState(null)
    val guide = start?.homeView == HomeView.GUIDE
    val finishedStudies by vm.container.settings.recapAnswers.best.collectAsState(null)
    val alphabet by produceState<AlphabetLesson?>(null, lang) { value = loadAlphabetLesson(lang) }
    val recent = recentState?.firstOrNull()
    val alphabetOpen = lang !in start?.alphabetSkipped.orEmpty() && alphabet?.isFinished(lang, finishedStudies.orEmpty()) == false
    val mayBeBeginner = guide && startsWithAlphabet(level, alphabetOpen, lessonFinished = false)
    val practised = planState?.lessons.orEmpty()
    val lessonFinished by remember(lang, mayBeBeginner, practised) {
        if (mayBeBeginner) vm.container.texts.observeAll(lang).map { anyLessonFinished(lang, practised, it) } else flowOf(false)
    }.collectAsState(null)
    // A minimized plan without a level keeps its small card, so it does not ask for the level here again.
    val setupMinimized = level == null && planState?.minimized == true
    val loaded = lessonFinished != null && statsReady && planState != null && finishedStudies != null && recentState != null && (alphabet != null || !hasAlphabetLesson(lang))
    val next = if (!guide || !loaded) null else nextStep(
        level, planShown && !setupMinimized, alphabetOpen, lessonFinished == true,
        planTargets, planStatus, planPicks, due, recent != null, continueWatching != null,
    )
    // A list follows its first card when the order changes, so each view has its own.
    val compactList = rememberLazyListState()
    val guideList = rememberLazyListState()
    val list = if (guide) guideList else compactList
    val listScope = rememberCoroutineScope()
    val tour = LocalTour.current
    SectionTour(TourSection.HOME, ready = if (guide) next != null else statsReady, reachable = setOf(TourTarget.EXPLORE),
        onStep = { target ->
            if (target == TourTarget.EXPLORE) while (tour?.wholeInView(target) == false && list.canScrollForward) list.animateScrollBy(400f)
        },
        onEnd = { listScope.launch { list.animateScrollToItem(0) } })
    val plan = vm.container.settings.dailyPlan
    val planActions = PlanActions(
        lesson = { pick -> vm.action { loadDialogueBundle(lang, requireNotNull(level)).lessons.firstOrNull { it.id == pick.id }?.let(openLesson) } },
        read = { recentState?.firstOrNull()?.let { open(it.id) } ?: library() },
        video = { pick -> if (pick == null) watch() else watchVideo(pick.id, "", "") },
        swapLesson = { vm.action { plan.updatePicks(lang) { old -> requireNotNull(old).let { it.copy(lessonIndex = (it.lessonIndex + 1) % it.lessons.size) } } } },
        swapVideo = { vm.action { plan.updatePicks(lang) { old -> requireNotNull(old).let { it.copy(videoIndex = (it.videoIndex + 1) % it.videos.size) } } } },
        changeLevel = planLevel, minimize = { minimizePlan(true) }, hide = ::hidePlan,
    )
    val spacing = ZabankhanDesign.spacing
    val container = vm.container
    val drive = rememberDriveAuth()
    var signInConnected by remember(drive) { mutableStateOf(drive.connected) }
    var signInBusy by remember(drive) { mutableStateOf(false) }
    var signInFailed by remember(drive) { mutableStateOf(false) }
    val signInScope = rememberCoroutineScope()
    val backupPrefs = container.settings.backupPrefs
    val showSignIn = if (drive.configured && !signInConnected && !drive.connected) {
        val hasLocalData by remember(container) {
            val vocab = container.database.vocab()
            combine(
                vocab.observeProgressWords(),
                container.texts.observeProgressTexts(),
                container.database.invalidationTracker.createFlow("vocab_lists"),
            ) { words, texts, _ -> hasSomethingToLose(words, vocab.allLists(), texts) }
        }.collectAsState(initial = null)
        val prompt by remember(backupPrefs) { backupPrefs.signInPrompt }.collectAsState(initial = null)
        prompt?.let { (dismissals, lastDismissedAt) ->
            shouldShowSignInCard(drive.configured, signInConnected || drive.connected,
                hasLocalData == true, dismissals, lastDismissedAt, now)
        } == true
    } else false
    MaterialTheme(colorScheme = homeLibraryColors(MaterialTheme.colorScheme)) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            Surface(color = MaterialTheme.colorScheme.surface) {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        val title = stringResource(Res.string.app_name)
                        Text(title, style = editorialStyle(title, EditorialRole.SectionTitle).copy(fontSize = 21.sp, lineHeight = 26.sp),
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        var removeTarget by remember { mutableStateOf<LanguageSpec?>(null) }
                        removeTarget?.let { RemoveLanguageDialog(vm.container, it) { removeTarget = null } }
                        LanguageMenu(
                            current = spec,
                            learning = settings.learningLangs.mapNotNull { Languages.byCode(it) },
                            available = Languages.enabledLearning.filter { it.code !in settings.learningLangs },
                            select = { option ->
                                vm.action {
                                    vm.container.settings.setLearningLang(option.code)
                                    if (settings.meaningLang == option.code) vm.container.settings.setMeaningLang(if (option.code == Languages.PERSIAN.code) Languages.ENGLISH.code else Languages.PERSIAN.code)
                                }
                            },
                            add = { option ->
                                vm.action {
                                    vm.container.settings.addLearningLang(option.code)
                                    val active = vm.container.settings.current().learningLang
                                    if (active == settings.meaningLang) vm.container.settings.setMeaningLang(if (active == Languages.PERSIAN.code) Languages.ENGLISH.code else Languages.PERSIAN.code)
                                }
                            },
                            remove = { removeTarget = it },
                            level = level,
                            changeLevel = planLevel,
                        )
                    }
                    IconButton(onClick = openDictionary) { Icon(Icons.Default.Search, stringResource(Res.string.own_search)) }
                    ImportAddMenu(vm, settings, add, open, watch, discover, openDatasets = datasets, trigger = { onImport, busy ->
                        FilledIconButton(onClick = onImport, enabled = !busy, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Default.Add, stringResource(Res.string.add_text))
                        }
                    })
                    IconButton(onClick = openTours, modifier = Modifier.tourTarget(TourTarget.HELP)) { Icon(Icons.Default.HelpOutline, stringResource(Res.string.tour_settings_title)) }
                    IconButton(onClick = openSettings) { Icon(Icons.Default.Settings, stringResource(Res.string.nav_settings)) }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            // A wide window has the assistant in its side rail.
            val assistantButton = !isWideDesktop()
            Box(Modifier.fillMaxSize()) {
            if (start != null) LazyColumn(
                state = list,
                modifier = Modifier.fillMaxSize(),
                // Tight spacing so the shortcut tiles fit above the bottom bar without scrolling on a ~6.5" phone.
                contentPadding = PaddingValues(start = spacing.small, end = spacing.small, top = spacing.small, bottom = if (assistantButton) 72.dp else 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                fun release() {
                    item(key = "release-announcement") { com.ziaee.zabankhan.announcements.HomeReleaseAnnouncement(vm, releaseAnnouncements) }
                }
                fun feedbackEntry() {
                    if (feedback != null) item(key = "feedback") {
                        HomeFeedbackEntry(vm.container.settings.feedbackPrompt, today, onOpen = feedback)
                    }
                }
                fun progressCard() {
                    if (statsReady) item {
                        ProgressCard(
                            HomeProgress(activityStreak(activity, today, reviews, attemptsState.orEmpty()), allWords.count { it.createdAtMs >= com.ziaee.zabankhan.data.nowMs() - 7 * 86_400_000L },
                                allWords.count { it.srsState().status() == VocabStatus.LEARNED }, (activityMinutes(activity, today, 1).total + (reviewMinutes[today.toString()] ?: 0.0)).roundToInt()),
                            onOpen = progress, onSavedWords = words, motivation = motivation, openLeague = openLeague.takeIf { leagueState.joined },
                        )
                    }
                }
                fun leagueInvitation() {
                    val points = motivation
                    if (!leagueState.joined && leagueState.declined == false && points != null) item(key = "league-invitation") {
                        com.ziaee.zabankhan.league.LeagueInvitation(leagueState.busy, leagueState.error?.let { com.ziaee.zabankhan.league.errorText(it) },
                            decline = { container.appScope.launch { container.league.decline() } }) {
                            // The app's scope joins, so leaving Home cannot cut it in half; only who is still here sees the league open.
                            val joining = container.appScope.async { container.league.join(null, com.ziaee.zabankhan.league.randomName(), points) }
                            leagueScope.launch { if (joining.await()) openLeague() }
                        }
                    }
                }
                fun planCard() {
                    if (statsReady && planShown && level == null && (!guide || setupMinimized)) item(key = "plan-setup") {
                        if (planState?.minimized == true) PlanMiniCard(null, null) { minimizePlan(false) } else PlanSetupCard(planLevel, { minimizePlan(true) }, ::hidePlan)
                    }
                    if (statsReady && level != null && planTargets != null && planStatus != null && planStatus.total > 0) item(key = "daily-plan") {
                        if (planState?.minimized == true) PlanMiniCard(planTargets, planStatus) { minimizePlan(false) } else DailyPlanCard(planTargets, planStatus, planPicks, level, planActions, lessonDownload = { lessonDownloads?.let { PlanLessonDownload(lang, level, it) } })
                    }
                }
                fun signIn() {
                    if (showSignIn) item(key = "sign-in-reminder") {
                        SignInCard(
                            busy = signInBusy,
                            failed = signInFailed,
                            onSignIn = {
                                if (!signInBusy) {
                                    signInBusy = true
                                    signInFailed = false
                                    signInScope.launch {
                                        try {
                                            if (signInToDrive(container, drive)) signInConnected = true
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (_: Exception) {
                                            signInFailed = true
                                        } finally {
                                            signInBusy = false
                                        }
                                    }
                                }
                            },
                            onLater = {
                                if (!signInBusy) {
                                    signInBusy = true
                                    vm.action {
                                        try {
                                            backupPrefs.recordSignInDismissal(nowMs())
                                            signInFailed = false
                                        } finally {
                                            signInBusy = false
                                        }
                                    }
                                }
                            },
                        )
                    }
                }
                fun resume() {
                    val video = continueWatching
                    if (recent != null || video != null) item(key = "resume") {
                        HomeResumeCard(recent, video, vm.container.videoThumbnails,
                            openText = { doc -> open(doc.id) },
                            openVideo = { next -> watchVideo(next.videoId, next.path.orEmpty(), next.subs.orEmpty()) },
                            pdfPageCount = { doc ->
                                vm.container.cache.get("pdf:page-count:${doc.id}")?.toIntOrNull() ?: 0
                            },
                        )
                    }
                }
                fun dailyReview() {
                    if (statsReady) item(key = "daily-review") { DailyReviewCard(due, review) }
                }
                fun tabsOffBar() {
                    if (offBar.isNotEmpty()) item(key = "tabs-off-bar") { TabsOffBar(offBar, openTab) }
                }
                fun shortcuts() {
                    item(key = "shortcuts") {
                        HomeShortcuts(spec, headlineCount, watch, shadow, news, grammar, resources, exams)
                    }
                }
                if (!guide) {
                    release(); feedbackEntry(); progressCard(); leagueInvitation(); planCard(); signIn(); resume(); dailyReview(); tabsOffBar(); shortcuts()
                    return@LazyColumn
                }
                // Always the first item, even while empty: a card that came in above the others would open the list scrolled down.
                item(key = "next-step") {
                    if (next != null) NextStepCard(next, lang, level, alphabet, recent, continueWatching,
                        secondary = when (next) {
                            NextStep.ChooseLevel -> stringResource(Res.string.plan_hide) to ::hidePlan
                            NextStep.Alphabet -> stringResource(Res.string.next_alphabet_skip) to openFirstLesson
                            else -> null
                        },
                        minimize = if (next == NextStep.ChooseLevel) ({ minimizePlan(true) }) else null) {
                        when (next) {
                            NextStep.ChooseLevel -> planLevel()
                            NextStep.Alphabet -> openAlphabet()
                            is NextStep.Lesson -> planActions.lesson(next.lesson)
                            is NextStep.Reading -> planActions.read()
                            is NextStep.Video -> planActions.video(next.video)
                            is NextStep.Review -> review()
                            NextStep.ContinueText -> recent?.let { open(it.id) }
                            NextStep.ContinueVideo -> continueWatching?.let { watchVideo(it.videoId, it.path.orEmpty(), it.subs.orEmpty()) }
                            NextStep.Library -> library()
                        }
                    }
                }
                planCard(); leagueInvitation(); dailyReview(); resume(); signIn(); tabsOffBar()
                item(key = "shortcut-groups") { HomeShortcutGroups(spec, headlineCount, watch, shadow, news, grammar, resources, exams) }
                progressCard(); feedbackEntry(); release()
            }
            if (assistantButton) AssistantFab(Modifier.align(Alignment.BottomEnd).padding(16.dp)) { generalAssistantContext(lang) }
            }
        }
    }
}

@Composable fun ReviewSummaryCard(due: Int, noWords: Boolean, review: () -> Unit, reviewedToday: Boolean = false) {
    EditorialCard(containerColor = if (due > 0) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val title = when {
                due > 0 -> stringResource(Res.string.due_today, due)
                noWords -> stringResource(Res.string.ed_review_first_words)
                reviewedToday -> stringResource(Res.string.ed_review_done)
                else -> stringResource(Res.string.ed_review_unscheduled)
            }
            Text(title, style = editorialStyle(title, EditorialRole.SectionTitle))
            Text(stringResource(if (due > 0) Res.string.ed_review_hint else if (noWords) Res.string.ed_words_empty_body else Res.string.ed_review_done_hint), style = MaterialTheme.typography.bodyMedium)
            if (due > 0) EditorialPrimaryButton(stringResource(Res.string.start_review), review)
        }
    }
}

// Imported EPUBs are stored as extracted text. Use source metadata only when retained.
internal fun documentIcon(text: TextDocument): ImageVector = when {
    text.pdfPath != null -> Icons.Default.PictureAsPdf
    text.sourceUrl?.substringBefore('?')?.endsWith(".epub", ignoreCase = true) == true -> Icons.Default.MenuBook
    text.externalKey?.startsWith("video:") == true -> Icons.Default.PlayCircleOutline
    else -> Icons.AutoMirrored.Filled.Article
}
@Composable internal fun documentTypeLabel(text: TextDocument): String = stringResource(when {
    text.pdfPath != null -> Res.string.ed_type_pdf
    text.sourceUrl?.substringBefore('?')?.endsWith(".epub", ignoreCase = true) == true -> Res.string.ed_type_epub
    text.externalKey?.startsWith("video:") == true -> Res.string.ed_type_video
    else -> Res.string.ed_type_text
})
internal fun editorialDate(ms: Long): String = kotlin.time.Instant.fromEpochMilliseconds(ms)
    .toLocalDateTime(kotlinx.datetime.TimeZone.currentSystemDefault()).date.toString()
