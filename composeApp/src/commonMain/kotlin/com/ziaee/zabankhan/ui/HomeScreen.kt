package com.ziaee.zabankhan.ui

import androidx.compose.foundation.background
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
import com.ziaee.zabankhan.backup.*
import com.ziaee.zabankhan.data.*
import com.ziaee.zabankhan.discover.*
import com.ziaee.zabankhan.lang.*
import com.ziaee.zabankhan.feedback.HomeFeedbackEntry
import com.ziaee.zabankhan.learning.DialoguePreviewLesson
import com.ziaee.zabankhan.learning.LessonDownloadsState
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
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.unit.sp
import com.ziaee.zabankhan.watch.RecentVideo
import com.ziaee.zabankhan.watch.WatchHistory

/** Home dashboard ported from French Reader's ui/home/HomeScreen.kt: progress, resume cards, review, then resource cards. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun HomeScreen(
    vm: AppViewModel, settings: AppSettings, open: (Long) -> Unit, add: () -> Unit,
    review: () -> Unit, watch: () -> Unit, progress: () -> Unit = {}, discover: () -> Unit = {},
    grammar: () -> Unit = {}, exams: () -> Unit = {}, openSettings: () -> Unit = {},
    words: () -> Unit = {}, news: () -> Unit = {}, achievements: () -> Unit = {}, watchVideo: (String, String, String) -> Unit = { _, _, _ -> },
    datasets: () -> Unit = {},
    shadow: () -> Unit = {},
    feedback: (() -> Unit)? = null,
    openDictionary: () -> Unit = {},
    releaseAnnouncements: () -> Unit = {},
    openLesson: (DialoguePreviewLesson) -> Unit = {},
    library: () -> Unit = {},
    planLevel: () -> Unit = {},
    lessonDownloads: LessonDownloadsState? = null,
) {
    val motivation by vm.progress.collectAsState()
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
    val planState by vm.container.settings.dailyPlan.state.collectAsState(null)
    val level = planState?.levels?.get(lang)
    // The daily plan already suggests a video, so the popup is only for learners without a plan.
    if (planState != null && level == null) com.ziaee.zabankhan.watch.VideoSuggestionDialog(vm, settings, spec) { id -> watchVideo(id, "", "") }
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
    LaunchedEffect(lang, level, today, statsReady, lessonDownloads?.revision) {
        if (level != null && statsReady) prepareDailyPlan(vm.container, spec, level, settings.dailyGoalMinutes, due, today)
    }
    val todayKey = planKey(today.toString(), lang)
    val planTargets = planState?.days?.get(todayKey)?.takeIf { level != null }
    val planPicks = planState?.picks?.get(lang)?.takeIf { it.date == today.toString() }
    val planStatus = planTargets?.let { targets ->
        val facts = remember(activity, reviewState, planState) {
            planFacts(activity, reviews, planState?.lessons.orEmpty(), kotlinx.datetime.TimeZone.currentSystemDefault())[todayKey] ?: PlanFacts()
        }
        // Cards can disappear from the queue (deleted, suspended, synced); a task must stay reachable.
        LaunchedEffect(statsReady, due, facts.reviews, targets) {
            if (statsReady && due == 0 && facts.reviews < targets.reviews) vm.container.settings.dailyPlan.setTargets(today.toString(), lang, targets.copy(reviews = facts.reviews))
        }
        planStatus(targets, facts)
    }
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
                        removeTarget?.let { target ->
                            AlertDialog(
                                onDismissRequest = { removeTarget = null },
                                title = { Text(stringResource(Res.string.remove_language_title, languageName(target))) },
                                text = { Text(stringResource(Res.string.remove_language_message)) },
                                confirmButton = { TextButton({
                                    removeTarget = null
                                    vm.action {
                                        vm.container.settings.removeLearningLang(target.code)
                                        val active = vm.container.settings.current().learningLang
                                        if (active == settings.meaningLang) vm.container.settings.setMeaningLang(if (active == Languages.PERSIAN.code) Languages.ENGLISH.code else Languages.PERSIAN.code)
                                    }
                                }) { Text(stringResource(Res.string.remove)) } },
                                dismissButton = { TextButton({ removeTarget = null }) { Text(stringResource(Res.string.cancel)) } },
                            )
                        }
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
                    IconButton(onClick = openSettings) { Icon(Icons.Default.Settings, stringResource(Res.string.nav_settings)) }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                // Tight spacing so the shortcut tiles fit above the bottom bar without scrolling on a ~6.5" phone.
                contentPadding = PaddingValues(start = spacing.small, end = spacing.small, top = spacing.small, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "release-announcement") { com.ziaee.zabankhan.announcements.HomeReleaseAnnouncement(vm, releaseAnnouncements) }
                if (feedback != null) item(key = "feedback") {
                    HomeFeedbackEntry(vm.container.settings.feedbackPrompt, today, onOpen = feedback)
                }
                if (statsReady) item {
                    ProgressCard(
                        HomeProgress(activityStreak(activity, today, reviews, attemptsState.orEmpty()), allWords.count { it.createdAtMs >= com.ziaee.zabankhan.data.nowMs() - 7 * 86_400_000L },
                            allWords.count { it.srsState().status() == VocabStatus.LEARNED }, (activityMinutes(activity, today, 1).total + (reviewMinutes[today.toString()] ?: 0.0)).roundToInt()),
                        onOpen = progress, onSavedWords = words, motivation = motivation,
                    )
                }
                if (statsReady && planState != null && level == null) item(key = "plan-setup") { PlanSetupCard(planLevel) }
                if (statsReady && level != null && planTargets != null && planStatus != null && planStatus.total > 0) item(key = "daily-plan") {
                    val plan = vm.container.settings.dailyPlan
                    DailyPlanCard(planTargets, planStatus, planPicks, level, PlanActions(
                        review = review,
                        lesson = { pick -> vm.action { loadDialogueBundle(lang, level).lessons.firstOrNull { it.id == pick.id }?.let(openLesson) } },
                        read = { recentState?.firstOrNull()?.let { open(it.id) } ?: library() },
                        video = { pick -> if (pick == null) watch() else watchVideo(pick.id, "", "") },
                        swapLesson = { vm.action { plan.updatePicks(lang) { old -> requireNotNull(old).let { it.copy(lessonIndex = (it.lessonIndex + 1) % it.lessons.size) } } } },
                        swapVideo = { vm.action { plan.updatePicks(lang) { old -> requireNotNull(old).let { it.copy(videoIndex = (it.videoIndex + 1) % it.videos.size) } } } },
                    ), lessonDownload = { lessonDownloads?.let { PlanLessonDownload(lang, level, it) } })
                }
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
                val recent = recentState?.firstOrNull()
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
                // Within the plan the review is its first row; the rest of the queue is offered once the day is complete.
                if (statsReady && (planStatus == null || planStatus.total == 0 || (planStatus.complete && due > 0))) item(key = "daily-review") { DailyReviewCard(due, review) }
                item(key = "shortcuts") {
                    HomeShortcuts(spec, headlineCount, watch, shadow, news, grammar, datasets, exams)
                }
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
