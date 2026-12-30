package com.ziaee.zabankhan

import androidx.compose.foundation.layout.*
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.savedstate.read
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.navigation.compose.*
import com.ziaee.zabankhan.app.*
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.ui.*
import com.ziaee.zabankhan.ui.Icon
import com.ziaee.zabankhan.ui.reader.ReaderScreen
import com.ziaee.zabankhan.ui.reader.readerRoute
import com.ziaee.zabankhan.watch.*
import com.ziaee.zabankhan.ui.theme.*
import org.jetbrains.compose.resources.stringResource
import com.ziaee.zabankhan.content.ImportRepository
import com.ziaee.zabankhan.data.AppSettings
import com.ziaee.zabankhan.data.TextDocument
import com.ziaee.zabankhan.feedback.FeedbackScreen
import androidx.room.immediateTransaction
import androidx.room.useWriterConnection
import com.ziaee.zabankhan.files.PickedFile
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.datapack.LanguageDataPacks
import com.ziaee.zabankhan.learning.LESSON_MEANING_LOCALE
import com.ziaee.zabankhan.learning.LearnScreen
import com.ziaee.zabankhan.learning.LessonDownloadsScreen
import com.ziaee.zabankhan.learning.rememberLessonDownloads
import com.ziaee.zabankhan.learning.saveLessonVocabulary
import com.ziaee.zabankhan.learning.addPdfToDefaultFolder
import com.ziaee.zabankhan.learning.downloadLibraryPdf
import com.ziaee.zabankhan.learning.dialogueReadingPercent
import com.ziaee.zabankhan.learning.DialoguePreviewScreen
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import com.ziaee.zabankhan.learning.DialoguePreviewLesson
import com.ziaee.zabankhan.learning.DialogueQuestionsRoute
import com.ziaee.zabankhan.learning.isInteractive
import com.ziaee.zabankhan.learning.DialogueAssessmentRoute
import com.ziaee.zabankhan.learning.DialogueSkillsRoute
import com.ziaee.zabankhan.learning.LessonEndPanel
import com.ziaee.zabankhan.learning.loadDialogueBundle
import com.ziaee.zabankhan.learning.canFillLessonExample
import com.ziaee.zabankhan.lang.normalizeVocabWord
import com.ziaee.zabankhan.learning.AllResourcesScreen
import com.ziaee.zabankhan.learning.LocalOpenTopic
import com.ziaee.zabankhan.learning.ResourceLinks
import com.ziaee.zabankhan.learning.ResourcesScreen
import com.ziaee.zabankhan.learning.TopicScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path.Companion.toPath

@Composable fun App(
    container: AppContainer,
    request: AppOpenRequest? = null,
    onAppLocaleSelected: (String) -> Unit = {},
    onRequestHandled: () -> Unit = {},
) {
    key(container) {
        val vm = viewModel(key = "app-${container.hashCode()}") { AppViewModel(container) }
        val settings by vm.settings.collectAsState()
        ProvideAppLocale(settings?.uiLang ?: "system") {
            AppContent(vm, settings, request, onAppLocaleSelected, onRequestHandled)
        }
    }
}

data class AppOpenRequest(
    val text: String? = null,
    val review: Boolean = false,
    val id: Long = 0,
    val youtubeVideoId: String? = null,
    val file: PickedFile? = null,
    val importFailed: Boolean = false
)

private fun NavHostController.navigateToTab(route: String) {
    when (route) {
        "home" -> if (currentDestination?.route != "home" && !popBackStack("home", inclusive = false)) {
            navigate("home") { launchSingleTop = true }
        }
        "review" -> navigate("review") {
            // A review tab tap always starts at the overview, even if a card session was saved.
            popUpTo("home") { saveState = false }
            launchSingleTop = true
        }
        else -> {
            navigate(route) {
                popUpTo("home") { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
    }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable private fun AppContent(
    vm: AppViewModel,
    settings: AppSettings?,
    request: AppOpenRequest?,
    onAppLocaleSelected: (String) -> Unit,
    onRequestHandled: () -> Unit,
) {
    val container = vm.container
    CompositionLocalProvider(LocalAppContainer provides container) {
        ZabankhanTheme(ThemeMode.entries.firstOrNull { it.name == settings?.themeMode } ?: ThemeMode.SYSTEM) {
            val prefs = settings
            if (prefs == null) { CircularProgressIndicator(); return@ZabankhanTheme }
            if (prefs.learningLang == null) { Onboarding(vm, prefs.uiLang, onAppLocaleSelected); return@ZabankhanTheme }
            SideEffect { com.ziaee.zabankhan.speech.SpeechEngine.configure(prefs) }
            val tts = remember { com.ziaee.zabankhan.speech.createTts() }
            val speaking by tts.isSpeaking.collectAsState()
            val spokenLang by com.ziaee.zabankhan.speech.SpeechActivity.language.collectAsState()
            val nav = rememberNavController()
            val reminderOpen by com.ziaee.zabankhan.reminder.ReviewReminderNavigation.pending.collectAsState()
            LaunchedEffect(reminderOpen) {
                if (reminderOpen) {
                    nav.navigate("review") { launchSingleTop = true }
                    com.ziaee.zabankhan.reminder.ReviewReminderNavigation.consume()
                }
            }
            var sharedText by remember { mutableStateOf("") }
            LaunchedEffect(Unit) { container.watchRequests.collect { (id, start) -> nav.navigate(watchRoute(videoId = id, startMs = start)) } }
            LaunchedEffect(request) {
                if (request != null) {
                    when {
                        request.review -> nav.navigate("review") { launchSingleTop = true }
                        request.youtubeVideoId != null -> nav.navigate(watchRoute(videoId = request.youtubeVideoId)) { launchSingleTop = true }
                        request.importFailed -> vm.action { throw IllegalArgumentException("Could not import file") }
                        request.file != null -> vm.action {
                            val language = requireNotNull(Languages.byCode(requireNotNull(prefs.learningLang)))
                            val copied = request.file
                            val isPdf = copied.path.endsWith(".pdf", ignoreCase = true)
                            val id = if (isPdf) addPdfToDefaultFolder(container, language.code, copied)
                            else withContext(Dispatchers.IO) {
                                val repository = ImportRepository(container.database, language, prefs.meaningLang)
                                if (copied.path.endsWith(".epub", ignoreCase = true)) repository.epub(FileSystem.SYSTEM.read(copied.path.toPath()) { readByteArray() })
                                else repository.text(FileSystem.SYSTEM.read(copied.path.toPath()) { readUtf8() }, copied.displayName)
                            }
                            nav.navigate(if (isPdf) "pdf/$id" else readerRoute(id)) { launchSingleTop = true }
                        }
                        request.text != null -> { sharedText = request.text; nav.navigate("add") { launchSingleTop = true } }
                    }
                    onRequestHandled()
                }
            }
            com.ziaee.zabankhan.reminder.ReviewReminderLifecycle(container, prefs)
            LaunchedEffect(prefs.learningLang, prefs.meaningLang) {
                val language = com.ziaee.zabankhan.lang.Languages.byCode(requireNotNull(prefs.learningLang)) ?: return@LaunchedEffect
                try {
                    com.ziaee.zabankhan.content.DatasetSeeder.seedIfNeeded(
                        com.ziaee.zabankhan.content.DatasetRepository(container.database, language, prefs.meaningLang, container.http),
                        container.database, container.cache, beforeFreshCheck = { container.driveSync?.syncSilently() })
                } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                catch (_: Exception) { /* The catalog remains available for a retry from Words. */ }
            }
            if (LocalDesktopLayout.current) LaunchedEffect(prefs.learningLang) {
                val language = com.ziaee.zabankhan.lang.Languages.byCode(prefs.learningLang.orEmpty()) ?: return@LaunchedEffect
                // Runs again whenever a sync brings another deck, without interrupting a running download.
                container.database.vocab().observeLists(language.code)
                    .map { decks -> decks.filterNot { it.archived }.mapNotNullTo(mutableSetOf()) { it.datasetPackKey } }
                    .distinctUntilChanged().collect { packs ->
                        if (packs.isNotEmpty()) try {
                            com.ziaee.zabankhan.content.DatasetRepository(container.database, language, prefs.meaningLang, container.http)
                                .downloadMissingDeckMedia(container.cache)
                        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                        catch (_: Exception) { /* Cards still speak with the chosen voice; retried on the next start. */ }
                    }
            }
            val entry by nav.currentBackStackEntryAsState()
            val route = entry?.destination?.route
            val lessonDownloads = rememberLessonDownloads(
                prefs.learningLang.orEmpty(),
                route == "learn" || route?.startsWith("learn/dialogues") == true || route == "learn/downloads",
            )
            var reviewingCards by remember { mutableStateOf(false) }
            var scopedReviewIds by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<LongArray?>(null) }
            // Card audio belongs to the review time, which is counted from the answers.
            val reviewRoute = route == "review" || route?.startsWith("review-scope") == true
            spokenLang?.let { lang -> com.ziaee.zabankhan.statistics.TrackActivity(container, "tts", lang, com.ziaee.zabankhan.statistics.ActivityKind.LISTENING, speaking && !reviewRoute) }
            val labels = listOf(Res.string.nav_home, Res.string.nav_library, Res.string.learn_title, Res.string.nav_dictionary, Res.string.nav_review)
            val routes = listOf("home", "library", "learn", "dictionary", "review")
            val icons = listOf(Icons.Default.Home, Icons.AutoMirrored.Filled.LibraryBooks, Icons.Default.School, Icons.Default.Translate, Icons.Default.Style)
            val snackbar = remember { SnackbarHostState() }
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            com.ziaee.zabankhan.update.UpdateReminder(container.http, snackbar, show = route == "home")
            val openFeedback: (() -> Unit)? = if (container.feedback != null) {
                {
                    scope.launch { container.settings.feedbackPrompt.dismiss() }
                    nav.navigate("feedback") { launchSingleTop = true }
                }
            } else null
            val errorMessage = stringResource(Res.string.error_save)
            LaunchedEffect(vm.failed) { if (vm.failed) { snackbar.showSnackbar(errorMessage); vm.clearError() } }
            val unavailable by com.ziaee.zabankhan.speech.SpeechEngine.onlineUnavailable.collectAsState()
            val fallbackMessage = stringResource(Res.string.edge_fallback)
            LaunchedEffect(unavailable) { if (unavailable) snackbar.showSnackbar(fallbackMessage) }
            val localFallbackMessage = stringResource(Res.string.local_tts_fallback)
            LaunchedEffect(Unit) { com.ziaee.zabankhan.speech.SpeechEngine.localUnavailableNotice.collect { snackbar.showSnackbar(localFallbackMessage) } }
            val celebrationTemplate = stringResource(Res.string.progress_celebration)
            LaunchedEffect(vm, celebrationTemplate) {
                vm.progress.collect { summary ->
                    if (summary != null) {
                        try {
                            val change = container.settings.claimProgress(summary)
                            if (change.hasNews) {
                                snackbar.showSnackbar(celebrationTemplate.replace("%1\$s", summary.level.toString())
                                    .replace("%2\$s", change.newBadgeCount.toString()), duration = SnackbarDuration.Short)
                            }
                        } catch (error: kotlinx.coroutines.CancellationException) { throw error }
                        catch (_: Exception) { vm.action { throw IllegalStateException("Could not save progress celebration") } }
                    }
                }
            }
            // Study flow screens (questions, recap) replace each other and the reader below them, so the stack stays short.
            val popStudyScreens = {
                nav.popBackStack()
                if (nav.currentDestination?.route?.startsWith("reader/") == true) nav.popBackStack()
            }
            val lessonPathRoute = "learn/dialogues?level={level}"
            val lessonPathReturnKey = "lessonPathReturn"
            val openLessonDocument: (DialoguePreviewLesson, Boolean) -> Unit = { lesson, replace ->
                vm.action {
                    val externalKey = lesson.externalKey
                    val markdown = lesson.asMarkdown(prefs.meaningLang)
                    val id = container.database.useWriterConnection { connection -> connection.immediateTransaction {
                        val dao = container.texts
                        val existing = dao.getByExternalKey(externalKey)
                        // Highlights are stored as body offsets, so a document that has any keeps its old body.
                        if (existing != null && existing.body != markdown && container.highlights.observeForText(existing.id).first().isEmpty()) {
                            val fraction = com.ziaee.zabankhan.ui.readingFraction(existing)
                            dao.update(existing.copy(body = markdown, lastOffset = (fraction * markdown.length).toInt()))
                        }
                        existing?.id ?: dao.insert(TextDocument(
                            lang = prefs.learningLang.orEmpty(), title = lesson.titleFr, body = markdown,
                            level = lesson.level, externalKey = externalKey, pinned = true,
                            sourceName = "Leçons dialoguées ${lesson.level}",
                        ))
                    } }
                    if (replace) popStudyScreens()
                    nav.currentBackStackEntry?.takeIf { it.destination.route == lessonPathRoute }
                        ?.savedStateHandle?.set(lessonPathReturnKey, lesson.id)
                    nav.navigate(readerRoute(id)) { launchSingleTop = true }
                }
            }
            val openDialogueLesson: (DialoguePreviewLesson) -> Unit = { lesson ->
                if (lesson.isInteractive()) {
                    nav.currentBackStackEntry?.takeIf { it.destination.route == lessonPathRoute }
                        ?.savedStateHandle?.set(lessonPathReturnKey, lesson.id)
                    nav.navigate("learn/questions/${lesson.level}/${lesson.id}") { launchSingleTop = true }
                } else {
                    openLessonDocument(lesson, false)
                }
            }
            // "Next lesson" from a lesson or recap: interactive lessons stay interactive, others open as text.
            val openNextLesson: (DialoguePreviewLesson) -> Unit = { lesson ->
                if (lesson.isInteractive()) { popStudyScreens(); openDialogueLesson(lesson) } else openLessonDocument(lesson, true)
            }
            val openTopic: (String, String?) -> Unit = { level, id ->
                nav.navigate(if (id == null) "learn/resources?level=$level" else "resources/topic/$level/$id") { launchSingleTop = true }
            }
            val openAllResources: (String) -> Unit = { nav.navigate("resources/all/$it") }
            val resourceLinks = ResourceLinks(
                openLesson = openDialogueLesson, openPath = { nav.navigate("learn/dialogues?level=$it") },
                openNote = { nav.navigate("grammar/note/$it") }, openVideo = { nav.navigate(watchRoute(videoId = it)) },
                openChannel = { nav.navigate("resources/channel/$it") }, openSource = { nav.navigate("resources/source/$it") },
            )
            val saveLessonWords: (DialoguePreviewLesson) -> Unit = { lesson ->
                vm.action {
                    val deckName = org.jetbrains.compose.resources.getString(Res.string.learn_vocabulary_deck_name, lesson.level)
                    val result = saveLessonVocabulary(container.database, lesson, deckName)
                    val message = if (result.examplesFilled > 0) {
                        org.jetbrains.compose.resources.getString(Res.string.learn_card_examples_filled, result.added, result.examplesFilled)
                    } else {
                        org.jetbrains.compose.resources.getString(Res.string.learn_words_added, result.added, lesson.vocabulary.size - result.added)
                    }
                    scope.launch { snackbar.showSnackbar(message) }
                }
            }
            /** The learner knows the alphabet, so it stops being the suggested start. */
            val minimizeAlphabet = { vm.action { container.settings.start.skipAlphabet(prefs.learningLang.orEmpty()) } }
            val openFirstLesson = {
                minimizeAlphabet()
                nav.navigate("learn/dialogues?level=${com.ziaee.zabankhan.learning.learningLevels.first()}") {
                    popUpTo("learn/alphabet") { inclusive = true }
                }
            }
            val openTours = { nav.navigate("tours") { launchSingleTop = true } }
            /** Opens the section where its tour will show; a video or a text only when the learner has one. */
            val openTour: (TourSection) -> Unit = { section ->
                vm.action {
                    container.settings.start.replayTour(section)
                    val language = Languages.byCode(prefs.learningLang.orEmpty())
                    when (section) {
                        TourSection.HOME -> nav.navigateToTab("home")
                        TourSection.CARDS -> nav.navigateToTab("review")
                        // The tour of a lesson opens with the lesson that the learner chooses there.
                        TourSection.LESSONS, TourSection.LESSON -> nav.navigate("learn/dialogues")
                        TourSection.BACKUP -> nav.navigate("backup-settings")
                        TourSection.READER -> container.texts.observeRecent(prefs.learningLang.orEmpty()).first().firstOrNull { it.pdfPath == null }
                            ?.let { nav.navigate(readerRoute(it.id)) } ?: nav.navigateToTab("library")
                        TourSection.VIDEO, TourSection.SHADOW -> {
                            val shadow = section == TourSection.SHADOW
                            language?.let { WatchHistory(container.cache).read(it).firstOrNull() }
                                ?.let { nav.navigate(watchRoute(it.videoId, it.path.orEmpty(), it.subs.orEmpty(), shadow)) }
                                ?: nav.navigate(if (shadow) "shadow" else "videos")
                        }
                    }
                }
            }
            val desktop = LocalDesktopLayout.current
            val wide = isWideDesktop()
            var lastTab by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("home") }
            val railRoute = if (desktop) railRouteOf(route, routes + (prefs.railEntries ?: standardRail)) else route?.takeIf { it in routes }
            if (desktop && railRoute != null) SideEffect { lastTab = railRoute }
            val selectedTab = railRoute ?: lastTab
            var fullscreenWatch by remember { mutableStateOf<NavBackStackEntry?>(null) }
            var activeReview by remember { mutableStateOf<NavBackStackEntry?>(null) }
            val hideRail = entry != null && (entry === fullscreenWatch || entry === activeReview)
            val limitContentWidth = route?.let {
                !it.startsWith("reader/") && !it.startsWith("pdf/") &&
                    !it.startsWith("watch?") && it != "achievements"
            } ?: false
            val lessonSurface = route == "learn/alphabet" || route == "learn/questions/{level}/{id}" || route == "learn/recap/{level}/{id}"
            TourHost(container.settings.start) { Scaffold(
                containerColor = when {
                    lessonSurface -> com.ziaee.zabankhan.learning.interactiveLessonColors().page
                    route == "home" || route == "resources" || route?.startsWith("resources/topic") == true ||
                        route?.startsWith("resources/all") == true || route?.startsWith("learn/resources") == true ->
                        homeLibraryColors(MaterialTheme.colorScheme).background
                    else -> MaterialTheme.colorScheme.background
                },
                snackbarHost = { SnackbarHost(snackbar) }, bottomBar = {
                if (!wide && route in routes && route != "dictionary" && !(route == "review" && (if (desktop) hideRail else reviewingCards))) {
                    val baseColors = MaterialTheme.colorScheme
                    val colors = if (route == "home") homeLibraryColors(baseColors) else baseColors
                    Column {
                        HorizontalDivider(color = colors.outlineVariant)
                        NavigationBar(Modifier.tourTarget(TourTarget.TABS), containerColor = colors.surface) {
                            routes.forEachIndexed { index, target ->
                                NavigationBarItem(
                                    selected = route == target,
                                    onClick = { nav.navigateToTab(target) },
                                    icon = { Icon(icons[index], null) },
                                    label = { EditorialNavigationLabel(stringResource(labels[index])) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = colors.onPrimaryContainer,
                                        selectedTextColor = colors.primary,
                                        unselectedIconColor = colors.onSurfaceVariant,
                                        unselectedTextColor = colors.onSurfaceVariant,
                                        indicatorColor = colors.primaryContainer,
                                    ),
                                )
                            }
                        }
                    }
                }
            }) { padding ->
                DesktopWorkspace(
                    destination = entry,
                    wide = wide,
                    limitContentWidth = limitContentWidth,
                    modifier = Modifier.padding(padding).consumeWindowInsets(padding),
                    rail = {
                        if (!hideRail) {
                            val baseColors = MaterialTheme.colorScheme
                            val colors = if (selectedTab == "home") homeLibraryColors(baseColors) else baseColors
                            DesktopRail(
                                tabs = routes.mapIndexed { index, target -> RailEntry(target, labels[index], icons[index]) },
                                language = prefs.learningLang.orEmpty(), chosen = prefs.railEntries, selected = selectedTab, colors = colors,
                                edit = { change -> vm.action { container.settings.updateRailEntries(change) } },
                            ) { target ->
                                when {
                                    target == RAIL_ADD_STUDY_TIME -> nav.navigate(target) { launchSingleTop = true }
                                    target == "review" -> nav.navigateToTab(target)
                                    target == RAIL_DICTATION -> nav.navigateToTab(com.ziaee.zabankhan.watch.dictationRoute())
                                    // A section already below the current screen is returned to, not opened a second time.
                                    target != route && !nav.popBackStack(target, inclusive = false) -> nav.navigateToTab(target)
                                }
                            }
                        }
                    },
                ) { navModifier ->
                CompositionLocalProvider(LocalOpenTopic provides openTopic) { NavHost(nav, "home", navModifier) {
                    composable("home") { HomeScreen(vm, prefs, { id -> vm.action { val doc = container.texts.getById(id); nav.navigate(if (doc?.pdfPath != null) "pdf/$id" else "reader/$id") } }, { nav.navigate("add") }, { nav.navigate("review") }, { nav.navigate("videos") }, { nav.navigate("statistics") }, { nav.navigate("discover") }, { nav.navigate("grammar") }, { nav.navigate("exams") }, { nav.navigate("settings") }, { nav.navigate("words") { popUpTo("home") { saveState = true }; launchSingleTop = true; restoreState = true } }, { nav.navigate("news") }, datasets = { nav.navigate("datasets") }, resources = { nav.navigate("resources") }, achievements = { nav.navigate("achievements") }, watchVideo = { video, path, subs -> nav.navigate(watchRoute(video, path, subs)) }, shadow = { nav.navigate("shadow") }, feedback = openFeedback, openDictionary = { nav.navigate("dictionary") }, releaseAnnouncements = { nav.navigate("release-announcements") }, openLesson = openDialogueLesson, library = { nav.navigateToTab("library") }, lessonDownloads = lessonDownloads, planLevel = { nav.navigate("plan-level") { launchSingleTop = true } }, openAlphabet = { nav.navigate("learn/alphabet") { launchSingleTop = true } }, openFirstLesson = openFirstLesson, openTours = openTours, openLeague = { nav.navigate("league") { launchSingleTop = true } }) }
                    composable("plan-level") { com.ziaee.zabankhan.plan.PlanLevelScreen(vm, prefs) { nav.popBackStack() } }
                    composable("library") { LibraryScreen(vm, prefs, { id -> vm.action { val doc = container.texts.getById(id); nav.navigate(if (doc?.pdfPath != null) "pdf/$id" else "reader/$id") } }, { nav.navigate("add") }, { nav.navigate("videos") }, { nav.navigate("discover") }, openAt = { id, query ->
                        nav.navigate(readerRoute(id, query))
                    }, openDatasets = { nav.navigate("datasets") }) }
                    composable("videos") { VideoPickerScreen(vm, prefs, { nav.popBackStack() }) { video, path, subs -> nav.navigate(watchRoute(video, path, subs)) } }
                    composable("shadow") { ShadowEntryScreen(vm, prefs, { nav.popBackStack() }, { nav.navigate("shadow-videos") }) { video -> nav.navigate(watchRoute(video.videoId, video.path.orEmpty(), video.subs.orEmpty(), true)) } }
                    composable("shadow-videos") { VideoPickerScreen(vm, prefs, { nav.popBackStack() }, shadow = true) { video, path, subs -> nav.navigate(watchRoute(video, path, subs, true)) } }
                    composable("watch?videoId={videoId}&path={path}&subs={subs}&shadow={shadow}&startMs={startMs}", arguments = listOf("videoId", "path", "subs").map { name -> navArgument(name) { type = NavType.StringType; defaultValue = "" } } + navArgument("shadow") { type = NavType.BoolType; defaultValue = false } + navArgument("startMs") { type = NavType.LongType; defaultValue = 0L }) { entry ->
                        WatchScreen(vm, prefs, entry.arguments?.read { getString("videoId") }.orEmpty(), entry.arguments?.read { getString("path") }.orEmpty(), entry.arguments?.read { getString("subs") }.orEmpty(), entry.arguments?.read { getBoolean("shadow") } ?: false, startMs = entry.arguments?.read { getLong("startMs") } ?: 0L,
                            onFullscreenChanged = { fullscreen ->
                                if (fullscreen) fullscreenWatch = entry
                                else if (fullscreenWatch === entry) fullscreenWatch = null
                            },
                            openDictation = { subs -> nav.navigate(com.ziaee.zabankhan.watch.dictationRoute(entry.arguments?.read { getString("videoId") }.orEmpty(), entry.arguments?.read { getString("path") }.orEmpty(), subs)) },
                        ) { nav.popBackStack() }
                    }
                    composable("dictation?videoId={videoId}&path={path}&subs={subs}", arguments = listOf("videoId", "path", "subs").map { name -> navArgument(name) { type = NavType.StringType; defaultValue = "" } }) { entry ->
                        com.ziaee.zabankhan.learning.DictationScreen(
                            prefs,
                            videoId = entry.arguments?.read { getString("videoId") }.orEmpty(),
                            path = entry.arguments?.read { getString("path") }.orEmpty(),
                            subs = entry.arguments?.read { getString("subs") }.orEmpty(),
                            openVideos = { nav.navigate("dictation-videos") },
                            openDownloads = { nav.navigate("learn/downloads") },
                            back = { nav.popBackStack() },
                        )
                    }
                    composable("dictation-videos") { VideoPickerScreen(vm, prefs, { nav.popBackStack() }) { video, path, subs -> nav.navigate(com.ziaee.zabankhan.watch.dictationRoute(video, path, subs)) } }
                    composable("news") { NewsScreen(vm, prefs, { nav.popBackStack() }) { id -> nav.navigate("reader/$id") } }
                    composable("achievements") { com.ziaee.zabankhan.progress.AchievementsScreen(vm, prefs, { nav.navigate("league") { launchSingleTop = true } }) { nav.popBackStack() } }
                    composable("league") { com.ziaee.zabankhan.league.LeagueScreen(vm, { nav.navigate("review") }, { nav.navigate("league-result") { launchSingleTop = true } }) { nav.popBackStack() } }
                    composable("league-result") { com.ziaee.zabankhan.league.LeagueResultScreen(vm) { nav.popBackStack() } }
                    composable("statistics") { com.ziaee.zabankhan.statistics.StatisticsScreen(vm, prefs, { nav.popBackStack() }, { nav.navigate("study-log") }, { nav.navigate("achievements") }) }
                    composable("study-log") { com.ziaee.zabankhan.statistics.StudyLogScreen(prefs.learningLang.orEmpty(), { nav.popBackStack() }, { nav.navigate("study-log/entry") }, { id -> nav.navigate("study-log/entry/$id") }, { nav.navigate("study-log/sources") }) }
                    composable("study-log/entry") { com.ziaee.zabankhan.statistics.StudyLogEntryScreen(prefs.learningLang.orEmpty(), null) { nav.popBackStack() } }
                    composable("study-log/entry/{id}") { entry -> com.ziaee.zabankhan.statistics.StudyLogEntryScreen(prefs.learningLang.orEmpty(), entry.arguments?.read { getString("id")?.toLongOrNull() }) { nav.popBackStack() } }
                    composable("study-log/sources") { com.ziaee.zabankhan.statistics.StudySourcesScreen(prefs.learningLang.orEmpty()) { nav.popBackStack() } }
                    composable("learn") {
                        val language = prefs.learningLang.orEmpty()
                        val documents by remember(language) { container.texts.observeAll(language) }.collectAsState(emptyList())
                        val bestCorrect by container.settings.lessonAnswers.best.collectAsState(emptyMap())
                        val bestRecap by container.settings.recapAnswers.best.collectAsState(emptyMap())
                        val plan by container.settings.dailyPlan.state.collectAsState(null)
                        val start by container.settings.start.state.collectAsState(null)
                        LearnScreen(
                            language = language,
                            documents = documents,
                            bestCorrect = bestCorrect,
                            feedbackPrefs = container.settings.lessonFeedback,
                            back = { nav.popBackStack() },
                            openLesson = openDialogueLesson,
                            openGeneral = { nav.navigate("learn/dialogues") },
                            openDailyWriting = if (language == com.ziaee.zabankhan.lang.Languages.FRENCH.code) {
                                { nav.navigate("learn/daily-writing") }
                            } else null,
                            openDictation = { nav.navigate(com.ziaee.zabankhan.watch.dictationRoute()) },
                            openExams = if (LanguageDataPacks.hasExams(language)) ({ nav.navigate("exams") }) else null,
                            openResources = { nav.navigate("resources") },
                            openDownloads = { nav.navigate("learn/downloads") },
                            openLevel = { nav.navigate("learn/dialogues?level=$it") },
                            downloads = lessonDownloads,
                            openReview = { nav.navigate("review") },
                            downloadsRevision = lessonDownloads.revision,
                            finishedStudies = bestRecap,
                            openAlphabet = { nav.navigate("learn/alphabet") },
                            minimizeAlphabet = minimizeAlphabet,
                            plan = plan,
                            alphabetSkipped = start?.alphabetSkipped?.contains(language) != false,
                        )
                    }
                    composable("learn/alphabet") {
                        val bestRecap by container.settings.recapAnswers.best.collectAsState(emptyMap())
                        com.ziaee.zabankhan.learning.AlphabetScreen(
                            language = prefs.learningLang.orEmpty(),
                            meaningLocale = prefs.meaningLang,
                            finished = bestRecap,
                            record = { key, correct -> container.settings.recapAnswers.record(key, correct) },
                            feedbackPrefs = container.settings.lessonFeedback,
                            back = { nav.popBackStack() },
                            openFirstLesson = openFirstLesson,
                        )
                    }
                    composable("learn/daily-writing") {
                        com.ziaee.zabankhan.learning.DailyWritingScreen(vm, prefs.learningLang.orEmpty()) { nav.popBackStack() }
                    }
                    composable(lessonPathRoute, arguments = listOf(navArgument("level") { type = NavType.StringType; defaultValue = "" })) { navEntry ->
                        val language = prefs.learningLang.orEmpty()
                        val documents by remember(language) { container.texts.observeAll(language) }.collectAsState(emptyList())
                        val bestCorrect by container.settings.lessonAnswers.best.collectAsState(emptyMap())
                        val bestRecap by container.settings.recapAnswers.best.collectAsState(emptyMap())
                        val plan by container.settings.dailyPlan.state.collectAsState(null)
                        val start by container.settings.start.state.collectAsState(null)
                        val returnLessonId by navEntry.savedStateHandle
                            .getStateFlow<String?>(lessonPathReturnKey, null).collectAsState()
                        val pathLifecycle by navEntry.lifecycle.currentStateFlow.collectAsState()
                        DialoguePreviewScreen(
                            language,
                            prefs.meaningLang,
                            documents,
                            downloads = lessonDownloads,
                            back = { nav.popBackStack() },
                            openGrammar = if (LanguageDataPacks.available(language)) ({ nav.navigate("grammar") }) else null,
                            openLevelResources = { level -> nav.navigate("learn/resources?level=$level") },
                            bestCorrect = bestCorrect,
                            bestRecap = bestRecap,
                            openRecap = { unit -> nav.navigate("learn/recap/${unit.level}/${unit.id}") },
                            openAlphabet = { nav.navigate("learn/alphabet") },
                            alphabetSmall = !com.ziaee.zabankhan.plan.startsWithAlphabet(plan?.levels?.get(language),
                                alphabetOpen = start?.alphabetSkipped?.contains(language) == false,
                                lessonFinished = plan?.let { com.ziaee.zabankhan.plan.anyLessonFinished(language, it.lessons, documents) } != false),
                            minimizeAlphabet = minimizeAlphabet,
                            openLesson = openDialogueLesson,
                            initialLevel = navEntry.arguments?.read { getString("level") },
                            openAssessment = { level -> nav.navigate("learn/assessment/$level") },
                            openMidcourse = { level -> nav.navigate("learn/assessment/$level?midcourse=true") },
                            returnLessonId = returnLessonId.takeIf { pathLifecycle == Lifecycle.State.RESUMED },
                            onReturnLessonShown = { navEntry.savedStateHandle.set<String?>(lessonPathReturnKey, null) },
                            feedbackPrefs = container.settings.lessonFeedback,
                        )
                    }
                    composable(
                        "learn/skills/{level}/{id}?writing={writing}",
                        arguments = listOf(navArgument("writing") { type = NavType.BoolType; defaultValue = false }),
                    ) { entry ->
                        DialogueSkillsRoute(
                            prefs.learningLang.orEmpty(),
                            requireNotNull(entry.arguments?.read { getString("level") }),
                            requireNotNull(entry.arguments?.read { getString("id") }),
                            vm,
                            prefs.speechRate,
                            back = { nav.popBackStack() },
                            writingOnly = entry.arguments?.read { getBoolean("writing") } ?: false,
                        )
                    }
                    composable(
                        "learn/assessment/{level}?midcourse={midcourse}",
                        arguments = listOf(navArgument("midcourse") { type = NavType.BoolType; defaultValue = false }),
                    ) { entry ->
                        DialogueAssessmentRoute(
                            prefs.learningLang.orEmpty(), requireNotNull(entry.arguments?.read { getString("level") }),
                            LESSON_MEANING_LOCALE, vm, prefs,
                            record = { key, correct -> container.settings.recapAnswers.record(key, correct) },
                            back = { nav.popBackStack() },
                            midcourse = entry.arguments?.read { getBoolean("midcourse") } ?: false,
                        )
                    }
                    composable("learn/questions/{level}/{id}") { entry ->
                        val id = requireNotNull(entry.arguments?.read { getString("id") })
                        DialogueQuestionsRoute(
                            prefs.learningLang.orEmpty(), requireNotNull(entry.arguments?.read { getString("level") }), id, recap = false,
                            meaningLocale = LESSON_MEANING_LOCALE,
                            vm = vm, settings = prefs,
                            back = { nav.popBackStack() },
                            openGrammarNote = { noteId -> nav.navigate("grammar/note/$noteId") },
                            openLesson = openNextLesson,
                            // Push the reader on top so Back returns to the interactive lesson.
                            openLessonText = { openLessonDocument(it, false) },
                            openRecap = { unit -> popStudyScreens(); nav.navigate("learn/recap/${unit.level}/${unit.id}") },
                        )
                    }
                    composable("learn/questions-preview/{level}/{id}") { entry ->
                        val id = requireNotNull(entry.arguments?.read { getString("id") })
                        DialogueQuestionsRoute(
                            prefs.learningLang.orEmpty(), requireNotNull(entry.arguments?.read { getString("level") }), id, recap = false,
                            meaningLocale = LESSON_MEANING_LOCALE,
                            vm = vm, settings = prefs,
                            back = { nav.popBackStack() },
                            openLesson = { openLessonDocument(it, true) },
                            openRecap = { unit -> popStudyScreens(); nav.navigate("learn/recap/${unit.level}/${unit.id}") },
                            promptsOnly = true,
                        )
                    }
                    composable("learn/recap/{level}/{id}") { entry ->
                        val id = requireNotNull(entry.arguments?.read { getString("id") })
                        DialogueQuestionsRoute(
                            prefs.learningLang.orEmpty(), requireNotNull(entry.arguments?.read { getString("level") }), id, recap = true,
                            meaningLocale = LESSON_MEANING_LOCALE,
                            vm = vm, settings = prefs,
                            back = { nav.popBackStack() },
                            openLesson = openNextLesson,
                            openRecap = {},
                        )
                    }
                    composable("learn/downloads") {
                        LessonDownloadsScreen(prefs.learningLang.orEmpty(), lessonDownloads, back = { nav.popBackStack() }, openLevel = { nav.navigate("learn/dialogues?level=$it") })
                    }
                    composable("resources") {
                        ResourcesScreen(prefs, null, resourceLinks, { nav.popBackStack() }, openTopic, openAllResources) { nav.navigate("datasets") }
                    }
                    composable("learn/resources?level={level}", arguments = listOf(navArgument("level") { type = NavType.StringType; defaultValue = "" })) { entry ->
                        ResourcesScreen(prefs, entry.arguments?.read { getString("level") }, resourceLinks, { nav.popBackStack() }, openTopic, openAllResources) { nav.navigate("datasets") }
                    }
                    composable("resources/topic/{level}/{id}") { entry ->
                        TopicScreen(prefs, requireNotNull(entry.arguments?.read { getString("level") }), requireNotNull(entry.arguments?.read { getString("id") }),
                            resourceLinks, { nav.popBackStack() }, openAllResources)
                    }
                    composable("resources/all/{level}") { entry ->
                        val language = requireNotNull(prefs.learningLang)
                        AllResourcesScreen(
                            prefs, entry.arguments?.read { getString("level") }, resourceLinks, { nav.popBackStack() },
                            importPdf = rememberPdfLibraryImport(vm, language, { nav.navigate("pdf/$it") }),
                            importPdfLink = { downloadLibraryPdf(container, language, it) },
                            openPdf = { nav.navigate("pdf/$it") },
                        )
                    }
                    composable("resources/channel/{id}") { entry ->
                        VideoPickerScreen(vm, prefs, { nav.popBackStack() }, initialChannel = entry.arguments?.read { getString("id") }) { video, path, subs -> nav.navigate(watchRoute(video, path, subs)) }
                    }
                    composable("resources/source/{id}") { entry ->
                        com.ziaee.zabankhan.discover.DiscoverScreen(vm, prefs, { nav.popBackStack() }, { nav.navigate("reader/$it") }, initialSource = entry.arguments?.read { getString("id") })
                    }
                    composable("dictionary") { DictionarySearchScreen(vm, prefs, { nav.popBackStack() }) }
                    composable("discover") { com.ziaee.zabankhan.discover.DiscoverScreen(vm, prefs, { nav.popBackStack() }, { nav.navigate("reader/$it") }) }
                    composable("grammar") { com.ziaee.zabankhan.grammar.GrammarScreen(prefs) { nav.popBackStack() } }
                    composable("grammar/note/{noteId}") { entry ->
                        com.ziaee.zabankhan.grammar.GrammarScreen(prefs, entry.arguments?.read { getString("noteId") }) { nav.popBackStack() }
                    }
                    composable("exams") { com.ziaee.zabankhan.datapack.TcfPracticeScreen(prefs.learningLang.orEmpty(), container.database.examAttempts()) { nav.popBackStack() } }
                    composable("words") {
                        WordsScreen(vm, prefs,
                            onBack = { nav.popBackStack() },
                            onOpenDataset = { nav.navigate("datasets") },
                            onOpenReview = { nav.navigate("review-scope/$it") })
                    }
                    composable("browse-cards") {
                        key(prefs.learningLang) {
                            BrowseCardsScreen(vm, prefs, onBack = { nav.popBackStack() })
                        }
                    }
                    composable("review-scope/{listId}?filtered={filtered}", arguments = listOf(
                        navArgument("listId") { type = NavType.LongType },
                        navArgument("filtered") { type = NavType.BoolType; defaultValue = false },
                    )) { reviewEntry ->
                        if (!desktop) SideEffect { reviewingCards = false }
                        val filtered = reviewEntry.arguments?.read { getBoolean("filtered") } ?: false
                        ReviewScreen(container, prefs,
                            onBack = { if (filtered) scopedReviewIds = null; nav.popBackStack() },
                            onOpenSettings = { nav.navigate("review-settings") },
                            listScope = requireNotNull(reviewEntry.arguments?.read { getLong("listId") }),
                            reviewEntryIds = if (filtered) remember(scopedReviewIds) { scopedReviewIds?.toSet().orEmpty() } else null,
                            onOpenDatasets = { nav.navigate("datasets") },
                            onReviewingCardsChanged = {
                                if (!desktop) reviewingCards = it
                                else if (it) activeReview = reviewEntry
                                else if (activeReview === reviewEntry) activeReview = null
                            })
                    }
                    composable("datasets") { DatasetScreen(vm, prefs) { nav.popBackStack() } }
                    composable("review") { reviewEntry ->
                        ReviewScreen(container, prefs,
                            onBack = { nav.popBackStack() },
                            onOpenSettings = { nav.navigate("review-settings") },
                            onOpenDatasets = { nav.navigate("datasets") },
                            onReviewingCardsChanged = {
                                if (!desktop) reviewingCards = it
                                else if (it) activeReview = reviewEntry
                                else if (activeReview === reviewEntry) activeReview = null
                            },
                            onBrowseCards = { nav.navigate("browse-cards") },
                            onManageDecks = { nav.navigate("words") })
                    }
                    composable("review-settings") {
                        SettingsScreen(vm, prefs, onBack = { nav.popBackStack() }, openSection = 4)
                    }
                    composable("backup-settings") {
                        SettingsScreen(vm, prefs, onBack = { nav.popBackStack() }, openSection = 5)
                    }
                    composable("tours") { TourBookScreen(openTour) { nav.popBackStack() } }
                    composable("settings") {
                        SettingsScreen(vm, prefs, { nav.navigate("statistics") }, { nav.navigate("grammar") },
                            { nav.navigate("exams") }, { nav.navigate("licenses") }, feedback = openFeedback,
                            onAppLocaleSelected = onAppLocaleSelected, onBack = { nav.popBackStack() }, releaseAnnouncements = { nav.navigate("release-announcements") }, openTours = openTours)
                    }
                    composable("release-announcements") { com.ziaee.zabankhan.announcements.ReleaseAnnouncementsScreen(vm) { nav.popBackStack() } }
                    container.feedback?.let { client ->
                        composable("feedback") { FeedbackScreen(client) { nav.popBackStack() } }
                    }
                    composable("licenses") { com.ziaee.zabankhan.ui.OpenSourceLicensesScreen { nav.popBackStack() } }
                    composable("add") { androidx.compose.ui.backhandler.BackHandler { sharedText = ""; nav.popBackStack() }; AddTextScreen(vm, prefs, { sharedText = ""; nav.popBackStack() }, { id -> sharedText = ""; nav.navigate("reader/$id") { popUpTo("add") { inclusive = true } } }, initialText = sharedText) }
                    composable("pdf/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) {
                        ReaderScreen(vm, prefs, requireNotNull(it.arguments?.read { getLong("id") }), onOpenVocab = { nav.navigate("words") }, back = { nav.popBackStack() })
                    }
                    composable("reader/{id}?find={find}", arguments = listOf(navArgument("id") { type = NavType.LongType }, navArgument("find") { type = NavType.StringType; defaultValue = "" })) { entry ->
                        val id = requireNotNull(entry.arguments?.read { getLong("id") })
                        val document by remember(id) { container.texts.observeById(id) }.collectAsState(null)
                        val lesson by produceState<DialoguePreviewLesson?>(null, document?.externalKey, document?.lang, document?.level) {
                            val key = document?.externalKey?.takeIf { it.startsWith("learning:dialogue:") }
                            val level = document?.level
                            val language = document?.lang
                            value = if (key == null || level == null || language == null) null else runCatching {
                                loadDialogueBundle(language, level).lessons.firstOrNull { it.externalKey == key }
                            }.getOrNull()
                        }
                        LaunchedEffect(id, lesson) {
                            val current = lesson ?: return@LaunchedEffect
                            vm.action {
                                container.database.useWriterConnection { connection -> connection.immediateTransaction {
                                    val dao = container.texts
                                    val existing = dao.getById(id) ?: return@immediateTransaction
                                    if (existing.externalKey != current.externalKey) return@immediateTransaction
                                    val extendedBody = current.appendMissingVocabulary(existing.body)
                                    if (extendedBody != existing.body) dao.update(existing.copy(body = extendedBody))
                                } }
                            }
                        }
                        val savedWords by remember(prefs.learningLang) { container.vocab.observeAll(prefs.learningLang.orEmpty()) }
                            .collectAsState(emptyList())
                        ReaderScreen(
                            vm, prefs, id,
                            onOpenVocab = { nav.navigate("words") },
                            initialQuery = entry.arguments?.read { getString("find") }.orEmpty(),
                            back = { nav.popBackStack() },
                            lesson = lesson,
                            openQuestionPreview = lesson?.let { current ->
                                { nav.navigate("learn/questions-preview/${current.level}/${current.id}") }
                            },
                            openPractice = lesson?.let { current ->
                                { nav.navigate("learn/questions/${current.level}/${current.id}") }
                            },
                            footer = lesson?.let { current ->
                                {
                                    val resumePractice by remember(current.targetLanguage, current.level, current.id, container.settings) {
                                        container.settings.lessonAnswers.hasDraft(current.targetLanguage, current.level, current.id)
                                    }.collectAsState(false)
                                    val language = requireNotNull(Languages.byCode(current.targetLanguage))
                                    val savedByWord = remember(savedWords, language) {
                                        savedWords.groupBy { normalizeVocabWord(it.word, language) }
                                    }
                                    LessonEndPanel(
                                        current,
                                        savedWords = current.vocabulary.count { normalizeVocabWord(it.french, language) in savedByWord },
                                        canFillExamples = current.vocabulary.any { pair ->
                                            savedByWord[normalizeVocabWord(pair.french, language)]?.singleOrNull()
                                                ?.canFillLessonExample(pair) == true
                                        },
                                        practice = { nav.navigate("learn/questions/${current.level}/${current.id}") },
                                        resumePractice = resumePractice,
                                        listening = if (current.study != null) ({ nav.navigate("learn/skills/${current.level}/${current.id}") }) else null,
                                        writing = if (current.study != null) ({
                                            nav.navigate("learn/skills/${current.level}/${current.id}?writing=true")
                                        }) else null,
                                        meaningLocale = prefs.meaningLang,
                                        saveWords = { saveLessonWords(current) },
                                        openGrammarNote = if (LanguageDataPacks.available(current.targetLanguage)) ({ noteId -> nav.navigate("grammar/note/$noteId") }) else null,
                                        openVideo = { id -> nav.navigate(watchRoute(videoId = id)) },
                                    )
                                }
                            },
                        )
                    }
                } }
                }
            } }
        }
    }
}
