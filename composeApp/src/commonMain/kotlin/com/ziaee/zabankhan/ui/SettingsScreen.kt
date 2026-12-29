package com.ziaee.zabankhan.ui

import com.ziaee.zabankhan.ui.reader.NO_SAVED_WORD_COLOR
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.style.TextAlign
import org.jetbrains.compose.resources.StringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.sp
import com.ziaee.zabankhan.ui.theme.*
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.app.AppViewModel
import com.ziaee.zabankhan.assistant.AssistantState
import com.ziaee.zabankhan.assistant.AssistantIcon
import com.ziaee.zabankhan.data.AppSettings
import com.ziaee.zabankhan.data.appLanguages
import com.ziaee.zabankhan.lang.*
import com.ziaee.zabankhan.speech.*
import com.ziaee.zabankhan.speech.offline.OfflineTtsSettings
import com.ziaee.zabankhan.speech.offline.OfflineVoicePolicy
import com.ziaee.zabankhan.plan.PlanLevelChoices
import com.ziaee.zabankhan.plan.planMinuteChoices
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.statistics.localToday
import com.ziaee.zabankhan.ui.reader.formatReaderNumber
import org.jetbrains.compose.resources.stringResource
import com.ziaee.zabankhan.backup.rememberDriveAuth
import com.ziaee.zabankhan.backup.signInToDrive
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import com.ziaee.zabankhan.ui.IconButton
import com.ziaee.zabankhan.ui.Icon

/** First launch: pick the app language (top), one learning language, then the level; everything else lives in Settings. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable fun Onboarding(vm: AppViewModel, uiLang: String, onAppLocaleSelected: (String) -> Unit) {
    var busy by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val drive = rememberDriveAuth()
    val scope = rememberCoroutineScope()
    var driveConnected by remember(drive) { mutableStateOf(drive.connected) }
    var signingIn by remember { mutableStateOf(false) }
    var signInFailed by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    // Nothing is saved before the last step, because the app leaves this screen as soon as a learning language is stored.
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    var level by rememberSaveable { mutableStateOf<String?>(null) }
    var minutes by rememberSaveable { mutableIntStateOf(planMinuteChoices.first()) }
    BackHandler(enabled = chosen != null && !busy) { chosen = null }
    val scroll = rememberScrollState()
    LaunchedEffect(chosen) { scroll.scrollTo(0) }
    Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(colors.primaryContainer, colors.tertiaryContainer.copy(alpha = .72f), colors.surface)))) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll).safeDrawingPadding().padding(horizontal = 20.dp, vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.widthIn(max = 560.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Zabankhan · زبان‌خوان", Modifier.weight(1f).padding(end = 12.dp), style = MaterialTheme.typography.headlineSmall, color = colors.onPrimaryContainer)
                    Box {
                        val current = appLanguages.firstOrNull { it.code == uiLang }?.nativeName ?: stringResource(Res.string.system)
                        OutlinedButton(onClick = { menu = true }, enabled = !busy) {
                            Icon(Icons.Default.Language, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(current)
                        }
                        DropdownMenu(menu, { menu = false }) {
                            appLanguages.forEach { lang -> DropdownMenuItem(text = { Text(lang.nativeName) }, onClick = {
                                menu = false
                                vm.action { onAppLocaleSelected(lang.code); vm.container.settings.setUiLang(lang.code) }
                            }) }
                        }
                    }
                }
                val language = chosen?.let(Languages::byCode)
                OnboardingSteps(if (language == null) 1 else 2)
                if (language != null) {
                    Text(stringResource(Res.string.plan_level_title, languageName(language)), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) { PlanLevelChoices(level, minutes, { level = it }, { minutes = it }) }
                    if (vm.failed) Text(stringResource(Res.string.error_save), color = colors.error, style = MaterialTheme.typography.bodyMedium)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Button({ startOnboarding(vm, language.code, level, minutes) { busy = it } }, Modifier.fillMaxWidth().heightIn(min = 52.dp),
                            enabled = level != null && !busy) { Text(stringResource(Res.string.onboarding_start)) }
                        TextButton({ startOnboarding(vm, language.code, null, minutes) { busy = it } }, Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            enabled = !busy) { Text(stringResource(Res.string.onboarding_later)) }
                        TextButton({ chosen = null }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !busy) { Text(stringResource(Res.string.onboarding_other_language)) }
                    }
                    return@Column
                }
                Text(stringResource(Res.string.onboarding_language_question), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                Languages.enabledLearning.forEach { lang ->
                    Surface(enabled = !busy, onClick = {
                        chosen = lang.code
                    }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = colors.surface.copy(alpha = .9f),
                        border = androidx.compose.foundation.BorderStroke(1.dp, colors.outlineVariant)) {
                        Row(Modifier.padding(horizontal = 16.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(lang.nativeName, style = MaterialTheme.typography.titleLarge)
                                Text(learningLanguageLabel(lang), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                            }
                            Icon(Icons.Default.ChevronRight, null, tint = colors.onSurfaceVariant)
                        }
                    }
                }
                if (vm.failed) Text(stringResource(Res.string.error_save), color = colors.error, style = MaterialTheme.typography.bodyMedium)
                if (drive.configured) {
                    if (driveConnected) {
                        Text(stringResource(Res.string.onboarding_drive_connected), style = MaterialTheme.typography.bodyMedium)
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(stringResource(Res.string.signin_why), style = MaterialTheme.typography.bodyMedium)
                            OutlinedButton(
                                onClick = {
                                    signingIn = true
                                    signInFailed = false
                                    scope.launch {
                                        try {
                                            if (signInToDrive(vm.container, drive)) driveConnected = true
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (_: Exception) {
                                            signInFailed = true
                                        } finally {
                                            signingIn = false
                                        }
                                    }
                                },
                                modifier = Modifier.heightIn(min = 48.dp),
                                enabled = !signingIn,
                            ) {
                                Text(stringResource(Res.string.signin_button))
                            }
                            Text(
                                stringResource(Res.string.signin_optional),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                            if (signInFailed) {
                                Text(
                                    stringResource(Res.string.onboarding_drive_error),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.error,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OnboardingSteps(step: Int) {
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(ONBOARDING_STEPS) { index ->
            Box(Modifier.size(width = 28.dp, height = 6.dp).background(if (index < step) colors.primary else colors.outlineVariant, CircleShape))
        }
        Text(stringResource(Res.string.onboarding_step, formatReaderNumber(step), formatReaderNumber(ONBOARDING_STEPS)), Modifier.padding(start = 4.dp),
            style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
    }
}

private const val ONBOARDING_STEPS = 2

/** The language comes last: storing it opens Home, which needs the rest. */
private fun startOnboarding(vm: AppViewModel, language: String, level: String?, minutes: Int, setBusy: (Boolean) -> Unit) {
    setBusy(true)
    vm.clearError()
    vm.action {
        try {
            val settings = vm.container.settings
            // Persian is the default meaning language; English learners get Persian too, Persian never conflicts.
            settings.setMeaningLang(Languages.PERSIAN.code)
            if (level != null) {
                settings.setDailyGoalMinutes(minutes)
                settings.dailyPlan.setLevel(language, level, localToday().toString())
            }
            settings.start.setHomeView(HomeView.GUIDE)
            settings.addLearningLang(language)
        } finally { setBusy(false) }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun SettingsScreen(
    vm: AppViewModel,
    settings: AppSettings,
    progress: () -> Unit = {},
    grammar: () -> Unit = {},
    exams: () -> Unit = {},
    licenses: () -> Unit = {},
    feedback: (() -> Unit)? = null,
    onAppLocaleSelected: (String) -> Unit = {},
    onBack: (() -> Unit)? = null,
    releaseAnnouncements: (() -> Unit)? = null,
    openReviewSection: Boolean = false,
    openTour: ((TourSection) -> Unit)? = null,
) {
    val repository = vm.container.settings
    val offlineAssistant = vm.container.offlineAssistant
    val speechSettingsScope = rememberCoroutineScope()
    val speechSettingsSnackbar = remember { SnackbarHostState() }
    val tts = remember { createTts() }
    val speaking by tts.isSpeaking.collectAsState()
    val voiceEngines = settings.voiceEngines to settings.voiceEngine
    var voices by remember(voiceEngines) { mutableStateOf(emptyMap<String, List<TtsVoice>>()) }
    LaunchedEffect(tts, speaking, voiceEngines) {
        repeat(10) {
            voices = Languages.enabledLearning.associate { it.code to tts.voices(it.code) }
            if (voices.values.any { it.isNotEmpty() }) return@LaunchedEffect
            kotlinx.coroutines.delay(300)
        }
    }
    var guideScreen by remember { mutableStateOf<String?>(null) }
    val learningLanguage = Languages.byCode(settings.learningLang.orEmpty()) ?: Languages.learnable.first()
    val tabTitles = listOf(
        Res.string.ed_settings_general,
        Res.string.ed_settings_reading,
        Res.string.ed_settings_speech,
        Res.string.ed_settings_dictionary,
        Res.string.ed_settings_review,
        Res.string.ed_settings_backup,
        Res.string.about,
        Res.string.help_guides_title,
    ) + listOfNotNull(Res.string.feedback_title.takeIf { feedback != null }, Res.string.release_announcements_title.takeIf { releaseAnnouncements != null },
        Res.string.assistant_settings_title.takeIf { offlineAssistant.isSupported })
    var selectedTab by rememberSaveable { mutableIntStateOf(if (openReviewSection) 4 else -1) }
    BackHandler(enabled = (!openReviewSection && selectedTab >= 0) || guideScreen != null) {
        when (guideScreen) {
            "gestures" -> guideScreen = "help"
            "help" -> guideScreen = null
            else -> selectedTab = -1
        }
    }
    when (guideScreen) {
        "help" -> { HelpGuidesScreen(onOpenGestures = { guideScreen = "gestures" }, onBack = { guideScreen = null }); return }
        "gestures" -> { com.ziaee.zabankhan.ui.reader.GestureGuideScreen(learningLanguage) { guideScreen = "help" }; return }
    }
    if (selectedTab == 6) {
        AboutScreen(learningLanguage, onBack = { selectedTab = -1 }, onHelp = { guideScreen = "help" }, onFeedback = feedback)
        return
    }
    Scaffold(
        snackbarHost = { SnackbarHost(speechSettingsSnackbar) },
        topBar = {
            EditorialTopAppBar(
                title = stringResource(tabTitles.getOrNull(selectedTab) ?: Res.string.nav_settings),
                back = if (selectedTab >= 0 && !openReviewSection) ({ selectedTab = -1 }) else onBack,
                backLabel = stringResource(Res.string.accessibility_back),
                windowInsets = TopAppBarDefaults.windowInsets,
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxWidth().padding(padding)) {
            if (selectedTab < 0) {
                SettingsMenu(tabTitles) { index ->
                    when (tabTitles[index]) {
                        Res.string.help_guides_title -> guideScreen = "help"
                        Res.string.feedback_title -> feedback?.invoke()
                        Res.string.release_announcements_title -> releaseAnnouncements?.invoke()
                        else -> selectedTab = index
                    }
                }
                com.ziaee.zabankhan.update.signingExpiry()?.let { expiry ->
                    val left = expiry - kotlin.time.Clock.System.now()
                    val text = if (left.isNegative()) stringResource(Res.string.signing_expired)
                        else stringResource(Res.string.signing_expires_in, left.inWholeDays.toInt(), (left.inWholeHours % 24).toInt())
                    Text(text, Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (left.inWholeDays < 1) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = licenses).padding(horizontal = 32.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Gavel, null, Modifier.padding(end = 14.dp)); Text(stringResource(Res.string.open_source_licenses), style = MaterialTheme.typography.titleSmall)
                }
            } else {
                key(selectedTab) {
                    Column(
                        Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        when (selectedTab) {
                            0 -> {

                                SettingsGroup {
                                    Text(stringResource(Res.string.learning_languages), style = MaterialTheme.typography.titleMedium)
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Languages.enabledLearning.forEach { lang ->
                                            val selected = lang.code in settings.learningLangs
                                            FilterChip(selected, onClick = { if (!selected || settings.learningLangs.size > 1) vm.action {
                                                if (selected && settings.learningLangs.size > 1) repository.removeLearningLang(lang.code)
                                                else if (!selected) repository.addLearningLang(lang.code)
                                                val active = repository.current().learningLang
                                                if (active == settings.meaningLang) repository.setMeaningLang(if (active == Languages.PERSIAN.code) Languages.ENGLISH.code else Languages.PERSIAN.code)
                                            } }, label = { Text(learningLanguageLabel(lang)) },
                                                leadingIcon = if (selected) ({ Icon(Icons.Default.Check, stringResource(Res.string.learning_languages), Modifier.size(18.dp)) }) else null,
                                                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primaryContainer, selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer, selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer))
                                        }
                                    }
                                    SettingsChoice(stringResource(Res.string.meaning_language), settings.meaningLang,
                                        listOf(Languages.PERSIAN, Languages.ENGLISH).filter { it.code != settings.learningLang }.map { it.code to languageName(it) }) {
                                        vm.action { repository.setMeaningLang(it) }
                                    }
                                    SettingsChoice(
                                        stringResource(Res.string.app_language),
                                        settings.uiLang,
                                        listOf("system" to stringResource(Res.string.system)) +
                                            appLanguages.map { it.code to it.nativeName },
                                    ) { code ->
                                        vm.action {
                                            onAppLocaleSelected(code)
                                            repository.setUiLang(code)
                                        }
                                    }
                                }
                                SettingsGroup {
                                    SettingsChoice(stringResource(Res.string.theme), settings.themeMode,
                                        listOf("SYSTEM" to stringResource(Res.string.system), "LIGHT" to stringResource(Res.string.light), "DARK" to stringResource(Res.string.dark))) {
                                        vm.action { repository.setThemeMode(it) }
                                    }
                                }
                                SettingsGroup {
                                    StepperSetting(stringResource(Res.string.h2_daily_goal), settings.dailyGoalMinutes, 1, 120) {
                                        vm.action { repository.setDailyGoalMinutes(it) }
                                    }
                                    StepperSetting(stringResource(Res.string.progress_weekly_goal), settings.weeklyPointsGoal,
                                        com.ziaee.zabankhan.progress.MIN_WEEKLY_GOAL, com.ziaee.zabankhan.progress.MAX_WEEKLY_GOAL) {
                                        vm.action { repository.setWeeklyPointsGoal(it) }
                                    }
                                    val plan by repository.dailyPlan.state.collectAsState(null)
                                    plan?.let { state ->
                                        SettingsSwitchRow(stringResource(Res.string.plan_setting_title), stringResource(Res.string.plan_setting_text), !state.hidden) {
                                            vm.action { repository.dailyPlan.setHidden(!it) }
                                        }
                                    }
                                }
                                val start by repository.start.state.collectAsState(null)
                                start?.let { state ->
                                    SettingsGroup {
                                        SettingsChoice(stringResource(Res.string.home_view_title), state.homeView,
                                            listOf(HomeView.GUIDE to stringResource(Res.string.home_view_guide), HomeView.COMPACT to stringResource(Res.string.home_view_compact))) {
                                            vm.action { repository.start.setHomeView(it) }
                                        }
                                        Text(stringResource(if (state.homeView == HomeView.GUIDE) Res.string.home_view_guide_text else Res.string.home_view_compact_text),
                                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                openTour?.let { open ->
                                    SettingsGroup(stringResource(Res.string.tour_settings_title)) {
                                        Text(stringResource(Res.string.tour_settings_text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        TourSection.entries.forEach { section ->
                                            Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { open(section); if (section == TourSection.BACKUP) selectedTab = 5 }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                                                Text(stringResource(section.title), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                    }
                                }
                                com.ziaee.zabankhan.reminder.ReviewReminderSettings(vm, settings)
                                com.ziaee.zabankhan.update.UpdateSettings(vm.container.http)
                            }
                            1 -> {
                                OutlinedButton(onClick = grammar, modifier = Modifier.fillMaxWidth()) { Text(stringResource(Res.string.pack_grammar)) }
                                if (com.ziaee.zabankhan.datapack.LanguageDataPacks.hasExams(settings.learningLang.orEmpty())) {
                                    OutlinedButton(onClick = exams, modifier = Modifier.fillMaxWidth()) { Text(stringResource(Res.string.pack_tcf)) }
                                }

                                SettingsGroup {
                                    Text(stringResource(Res.string.reading_background_title), style = MaterialTheme.typography.labelMedium)
                                    ReadingColorGrid(ReadingBackground.entries, settings.readingBackground, ::backgroundSwatch,
                                        { stringResource(it.labelResource()) }) { vm.action { repository.setReadingBackground(it.name) } }
                                    Text(stringResource(Res.string.sync_highlight_color), style = MaterialTheme.typography.labelMedium)
                                    ReadingColorGrid(HighlightColor.entries, settings.readingHighlightColor,
                                        { highlightSwatch(it, settings.readingBackground in listOf("DARK", "BLACK")) },
                                        { stringResource(it.labelResource()) }) { vm.action { repository.setReadingHighlightColor(it.name) } }
                                    val oneColor = settings.savedWordColor.isNotEmpty() && settings.savedWordColor != NO_SAVED_WORD_COLOR
                                    SettingsChoice(stringResource(Res.string.saved_word_color), if (oneColor) HighlightColor.BLUE.name else settings.savedWordColor,
                                        listOf("" to stringResource(Res.string.saved_word_by_stage), HighlightColor.BLUE.name to stringResource(Res.string.saved_word_one_color),
                                            NO_SAVED_WORD_COLOR to stringResource(Res.string.saved_word_no_color))) { choice ->
                                        if (!oneColor || choice != HighlightColor.BLUE.name) vm.action { repository.setSavedWordColor(choice) }
                                    }
                                    if (oneColor) {
                                        ReadingColorGrid(HighlightColor.entries, settings.savedWordColor,
                                            { highlightSwatch(it, settings.readingBackground in listOf("DARK", "BLACK")) },
                                            { stringResource(it.labelResource()) }) { vm.action { repository.setSavedWordColor(it.name) } }
                                    }
                                    SettingsChoice(stringResource(Res.string.reading_font_scale_title), settings.readerFontScale,
                                        FontScale.entries.map { it.name to stringResource(it.labelResource()) }) { vm.action { repository.setReaderFontScale(it) } }
                                }
                                SettingsGroup {
                                    Text(stringResource(Res.string.page_navigation_title), style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.padding(top = 6.dp, bottom = 3.dp))
                                    CompactChoiceColumn(PageNavigation.entries,
                                        PageNavigation.entries.firstOrNull { it.name == settings.pageNavigation } ?: PageNavigation.SCROLL,
                                        { stringResource(it.labelResource()) }) { navigation ->
                                        vm.action { repository.setPageNavigation(navigation.name) }
                                    }
                                }

                            }
                            2 -> {
                                SpeechLanguageSettings(vm.container, settings, tts, voices, speechSettingsScope, speechSettingsSnackbar) { action -> vm.action(action) }
                                SettingsGroup(title = stringResource(Res.string.speech_section_playback)) {
                                    Text(stringResource(Res.string.speech_for_all_languages), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                    Text(
                                        stringResource(Res.string.speech_playback_description),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    SettingsChoice(stringResource(Res.string.speech_rate), settings.speechRate,
                                        listOf(.75f to "0.75×", 1f to "1×", 1.25f to "1.25×")) {
                                        vm.action { repository.setSpeechRate(it) }
                                    }
                                    SettingsChoice(stringResource(Res.string.speech_repeat), settings.speechRepeat, (1..3).map { it to it.toString() }) {
                                        vm.action { repository.setSpeechRepeat(it) }
                                    }
                                }
                                SettingsGroup(title = stringResource(Res.string.settings_section_tts_cache)) {
                                    TtsCacheSettings(vm.container, settings, speechSettingsScope, speechSettingsSnackbar)
                                }
                            }
                            !in 0..6 -> if (tabTitles.getOrNull(selectedTab) == Res.string.assistant_settings_title) {
                                SettingsGroup(title = stringResource(Res.string.assistant_settings_title)) {
                                    Text(stringResource(Res.string.assistant_settings_description), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(desktopStringResource(Res.string.assistant_wifi_advice, Res.string.assistant_wifi_advice_desktop), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    if (!LocalDesktopLayout.current) Text(
                                        stringResource(Res.string.assistant_voice_tip),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    OfflineModelList(offlineAssistant)
                                    Text(stringResource(Res.string.assistant_provider_section), style = MaterialTheme.typography.titleSmall)
                                    Text(stringResource(Res.string.assistant_provider_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            3 -> {
                                var searchDictionary by remember { mutableStateOf(false) }
                                com.ziaee.zabankhan.dictionary.OwnDictionarySettings(vm, settings) { searchDictionary = true }
                                SettingsChoice(stringResource(Res.string.dictionary_font_scale_title), settings.dictionaryFontScale,
                                    FontScale.entries.map { it.name to stringResource(it.labelResource()) }) { vm.action { repository.setDictionaryFontScale(it) } }
                                if (searchDictionary) DictionarySearchDialog(vm, settings) { searchDictionary = false }

                                TranslationEngineSettings(vm.container, settings)

                            }
                            4 -> {

                                TextButton(onClick = progress) { Text(stringResource(Res.string.h2_progress)) }
                                SettingsGroup {
                                    StepperSetting(stringResource(Res.string.daily_new), settings.dailyNewCards, 0, 100) {
                                        vm.action { repository.setDailyNewCards(it) }
                                    }
                                    Text(stringResource(Res.string.review_audio_autoplay), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp, bottom = 3.dp))
                                    CompactChoiceRow(com.ziaee.zabankhan.data.AudioAutoplay.entries, settings.reviewAudioAutoplay, {
                                        stringResource(when (it) {
                                            com.ziaee.zabankhan.data.AudioAutoplay.OFF -> Res.string.review_autoplay_off
                                            com.ziaee.zabankhan.data.AudioAutoplay.FRONT -> Res.string.review_autoplay_front
                                            com.ziaee.zabankhan.data.AudioAutoplay.BACK -> Res.string.review_autoplay_back
                                            com.ziaee.zabankhan.data.AudioAutoplay.BOTH -> Res.string.review_autoplay_both
                                        })
                                    }) { vm.action { repository.setReviewAudioAutoplay(it) } }
                                }
                                SettingsGroup {
                                    // Copied from French Reader SettingsScreen review settings.
                                    Text(stringResource(Res.string.review_intervals), style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.padding(top = 6.dp, bottom = 3.dp))
                                    settings.reviewIntervalDays.forEachIndexed { index, days ->
                                        StepperSetting(stringResource(Res.string.review_box_interval, index + 1), days.toInt(), 1, 365) { value ->
                                            val intervals = settings.reviewIntervalDays.toMutableList().also { it[index] = value.toLong() }
                                            vm.action { repository.setReviewIntervals(intervals) }
                                        }
                                    }
                                    TextButton(onClick = { vm.action { repository.resetReviewIntervals() } }) {
                                        Text(stringResource(Res.string.review_intervals_reset))
                                    }
                                }

                            }
                            5 -> {

                                com.ziaee.zabankhan.backup.BackupSettings(vm.container)
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                com.ziaee.zabankhan.backup.FrenchReaderImportSettings(vm.container)

                            }
                        }
                        Spacer(Modifier.height(20.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsMenu(tabTitles: List<StringResource>, onSelect: (Int) -> Unit) {
    val icons = listOf(
        Icons.Default.Settings, Icons.Default.MenuBook, Icons.Default.RecordVoiceOver, Icons.Default.Translate,
        Icons.Default.Style, Icons.Default.Backup, Icons.Default.Info, Icons.Default.HelpOutline, Icons.Default.Feedback,
    )
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
        EditorialCard {
            val order = tabTitles.indices.toMutableList().apply {
                val assistant = indexOfFirst { tabTitles[it] == Res.string.assistant_settings_title }
                if (assistant >= 0) add(3, removeAt(assistant))
            }
            order.forEachIndexed { position, index ->
                val title = tabTitles[index]
                if (position > 0) HomeEntryDivider()
                Row(
                    Modifier.fillMaxWidth()
                        .clickable(role = Role.Button) { onSelect(index) }
                        .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(40.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (title == Res.string.assistant_settings_title) Icon(AssistantIcon, null, tint = MaterialTheme.colorScheme.onSecondaryContainer) else Icon(when (title) { Res.string.release_announcements_title -> Icons.Default.Campaign; else -> icons.getOrElse(index) { Icons.Default.Settings } }, null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                    }
                    Text(stringResource(title), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
internal fun SettingsGroup(title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    EditorialCard {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (title != null) {
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            }
            content()
        }
    }
}

@Composable
internal fun StepperSetting(label: String, value: Int, minimum: Int, maximum: Int, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        IconButton(onClick = { onChange(settingsStep(value, -1, minimum, maximum)) }, enabled = value > minimum) {
            Text("−", style = MaterialTheme.typography.titleLarge)
        }
        // Typing the number avoids dozens of taps for big jumps (10 -> 100).
        var draft by remember(value) { mutableStateOf(value.toString()) }
        androidx.compose.foundation.text.BasicTextField(
            value = draft,
            onValueChange = { text ->
                draft = text.filter { it.isDigit() }.take(6)
                draft.toIntOrNull()?.takeIf { it in minimum..maximum && it != value }?.let(onChange)
            },
            singleLine = true,
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
            modifier = Modifier.width(56.dp).onFocusChanged { if (!it.isFocused) draft = value.toString() },
            decorationBox = { inner ->
                Box(Modifier.border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp)).padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center) { inner() }
            },
        )
        IconButton(onClick = { onChange(settingsStep(value, 1, minimum, maximum)) }, enabled = value < maximum) {
            Text("+", style = MaterialTheme.typography.titleLarge)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun <T> CompactChoiceRow(
    entries: List<T>, selected: T, label: @Composable (T) -> String, onSelect: (T) -> Unit
) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        entries.forEach { entry ->
            FilterChip(
                selected = entry == selected,
                onClick = { onSelect(entry) },
                label = { Text(label(entry), style = MaterialTheme.typography.labelSmall) }
            )
        }
    }
}

@Composable
private fun <T> SettingsChoice(label: String, value: T, options: List<Pair<T, String>>, onSelect: (T) -> Unit) {
    Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp, bottom = 3.dp))
    CompactChoiceRow(options.map { it.first }, value, { key -> options.first { it.first == key }.second }, onSelect)
}

private fun FontScale.labelResource(): org.jetbrains.compose.resources.StringResource = when (this) {
    FontScale.SMALL -> Res.string.font_scale_small
    FontScale.MEDIUM -> Res.string.font_scale_medium
    FontScale.LARGE -> Res.string.font_scale_large
    FontScale.XLARGE -> Res.string.font_scale_xlarge
}
private fun ReadingBackground.labelResource(): org.jetbrains.compose.resources.StringResource = when (this) {
    ReadingBackground.WHITE -> Res.string.reading_background_white
    ReadingBackground.SEPIA -> Res.string.reading_background_sepia
    ReadingBackground.PAPER -> Res.string.reading_background_paper
    ReadingBackground.SAND -> Res.string.reading_background_sand
    ReadingBackground.GRAY -> Res.string.reading_background_gray
    ReadingBackground.MINT -> Res.string.reading_background_mint
    ReadingBackground.SAGE -> Res.string.reading_background_sage
    ReadingBackground.BLUE_TINT -> Res.string.reading_background_blue
    ReadingBackground.ROSE -> Res.string.reading_background_rose
    ReadingBackground.DARK -> Res.string.reading_background_dark
    ReadingBackground.BLACK -> Res.string.reading_background_black
}
private fun HighlightColor.labelResource(): org.jetbrains.compose.resources.StringResource = when (this) {
    HighlightColor.YELLOW -> Res.string.highlight_yellow
    HighlightColor.GREEN -> Res.string.highlight_green
    HighlightColor.BLUE -> Res.string.highlight_blue
    HighlightColor.PINK -> Res.string.highlight_pink
    HighlightColor.ORANGE -> Res.string.highlight_orange
    HighlightColor.PURPLE -> Res.string.highlight_purple
    HighlightColor.TEAL -> Res.string.highlight_teal
    HighlightColor.RED -> Res.string.highlight_red
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T : Enum<T>> ReadingColorGrid(
    entries: List<T>, selected: String, color: (T) -> Color,
    label: @Composable (T) -> String, onSelect: (T) -> Unit
) {
    FlowRow(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        entries.forEach { entry ->
            val description = label(entry)
            val swatch = color(entry)
            val isSelected = entry.name == selected
            Box(
                Modifier.size(48.dp).clip(CircleShape)
                    .selectable(selected = isSelected, role = Role.RadioButton, onClick = { onSelect(entry) })
                    .semantics { contentDescription = description },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.size(34.dp).background(swatch, CircleShape)
                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isSelected) {
                        Icon(Icons.Default.Check, null, Modifier.size(18.dp),
                            tint = if (swatch.luminance() > 0.179f) Color.Black else Color.White)
                    }
                }
            }
        }
    }
}

@Composable
internal fun SettingsSwitchRow(
    label: String,
    description: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
internal fun <T> CompactChoiceColumn(
    entries: List<T>, selected: T, label: @Composable (T) -> String,
    trailing: @Composable (T) -> Unit = {}, onSelect: (T) -> Unit
) {
    Column(Modifier.fillMaxWidth()) {
        entries.forEach { entry ->
            Row(
                Modifier.fillMaxWidth().clickable { onSelect(entry) }.padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(selected = entry == selected, onClick = { onSelect(entry) })
                Text(label(entry), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                trailing(entry)
            }
        }
    }
}

private fun PageNavigation.labelResource(): StringResource = when (this) {
    PageNavigation.SCROLL -> Res.string.page_navigation_scroll
    PageNavigation.HORIZONTAL -> Res.string.page_navigation_horizontal
    PageNavigation.VERTICAL -> Res.string.page_navigation_vertical
}
