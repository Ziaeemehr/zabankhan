package com.ziaee.zabankhan.learning

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.app.AppContainer
import com.ziaee.zabankhan.app.LocalAppContainer
import com.ziaee.zabankhan.backup.formatBackupSize
import com.ziaee.zabankhan.data.AppSettings
import com.ziaee.zabankhan.lang.LanguageSpec
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.lang.TextDir
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.speech.SoundClips
import com.ziaee.zabankhan.speech.createAudioPlayer
import com.ziaee.zabankhan.speech.createTts
import com.ziaee.zabankhan.statistics.ActivityKind
import com.ziaee.zabankhan.statistics.TrackActivity
import com.ziaee.zabankhan.translate.TranslationOverrides
import com.ziaee.zabankhan.ui.EditorialBottomSheet
import com.ziaee.zabankhan.ui.Icon
import com.ziaee.zabankhan.ui.IconButton
import com.ziaee.zabankhan.ui.KeyboardResizeEffect
import com.ziaee.zabankhan.ui.LocalDesktopLayout
import com.ziaee.zabankhan.ui.contentStyle
import com.ziaee.zabankhan.ui.reader.formatReaderNumber
import com.ziaee.zabankhan.watch.CaptionCache
import com.ziaee.zabankhan.watch.CaptionCorrectionCache
import com.ziaee.zabankhan.watch.LocalVideoPlayer
import com.ziaee.zabankhan.watch.SubtitleCue
import com.ziaee.zabankhan.watch.VideoController
import com.ziaee.zabankhan.watch.VideoStatus
import com.ziaee.zabankhan.watch.VideoThumbnail
import com.ziaee.zabankhan.watch.WatchTranslations
import com.ziaee.zabankhan.watch.YoutubeCaptionFetcher
import com.ziaee.zabankhan.watch.YoutubePlayer
import com.ziaee.zabankhan.watch.parseSubtitleFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okio.FileSystem
import okio.Path.Companion.toPath
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

private enum class DictationSource { LESSONS, VIDEOS, MISTAKES }

private val sessionSaver = Saver<DictationSession?, String>(
    save = { session -> session?.let { Json.encodeToString(it) }.orEmpty() },
    restore = { saved -> saved.takeIf(String::isNotEmpty)?.let { Json.decodeFromString<DictationSession>(it) } },
)

/**
 * Dictation in three rounds. With an [example], a [lesson], or a video it uses only their sentences;
 * otherwise a first page lets the learner choose where the sentences come from.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun DictationScreen(
    settings: AppSettings,
    lesson: DialoguePreviewLesson? = null,
    videoId: String = "",
    path: String = "",
    subs: String = "",
    openVideos: () -> Unit = {},
    openDownloads: () -> Unit = {},
    example: DictationSentence? = null,
    back: () -> Unit,
) {
    val container = LocalAppContainer.current
    val language = Languages.learnable.firstOrNull { it.code == (lesson?.targetLanguage ?: settings.learningLang) } ?: return
    val prefs = container.settings.dictation
    val savedOptions by prefs.options.collectAsState(DictationOptions())
    val mistakes by remember(language) { prefs.mistakes(language.code) }.collectAsState(emptyList())
    val course by produceState(DictationCourse(), language.code, example) {
        if (example == null) value = loadDictationCourse(language.code)
    }
    val scope = rememberCoroutineScope()
    val voices = container.dictationVoices
    val voiceStates by voices.states.collectAsState()
    LaunchedEffect(language.code, course.voices) { course.voices?.let { voices.check(language.code, it) } }
    val voiceChoice: @Composable () -> Unit = {
        DictationVoiceChoice(
            savedOptions.offline, course.voices, voiceStates[language.code],
            change = { scope.launch { prefs.setOffline(it) } },
            download = { course.voices?.let { voices.download(language.code, it) } },
            delete = { voices.delete(language.code) },
        )
    }
    val results by remember(language) { prefs.lessonResults(language.code) }.collectAsState(emptyMap())
    val plan by container.settings.dailyPlan.state.collectAsState(null)
    var chosenLevel by rememberSaveable(language.code) { mutableStateOf<String?>(null) }
    val level = chosenLevel ?: course.levelFor(plan?.levels?.get(language.code))
    val colors = interactiveLessonColors()
    val fixed = example != null || lesson != null || videoId.isNotBlank() || path.isNotBlank()
    var session by rememberSaveable(language.code, settings.meaningLang, lesson?.id, videoId, path, example, stateSaver = sessionSaver) { mutableStateOf(null) }
    var setNumber by rememberSaveable { mutableIntStateOf(0) }
    var source by rememberSaveable { mutableStateOf(DictationSource.LESSONS) }
    var previous by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<StringResource?>(null) }
    var settingsOpen by remember { mutableStateOf(false) }

    suspend fun start() {
        loading = true
        message = null
        try {
            val pool = when {
                example != null -> listOf(example)
                lesson != null -> lessonDictation(lesson, language, settings.meaningLang)
                fixed -> videoSentences(container, language, videoId, path, subs)
                source == DictationSource.MISTAKES -> mistakes.map(course::withRecording)
                else -> readLessonSentences(container, language, settings.meaningLang)
            }
            val chosen = pickDictation(pool, previous.toSet())
            if (chosen.isEmpty()) {
                session = null
                message = if (!fixed && source == DictationSource.LESSONS) Res.string.dictation_no_lessons else Res.string.dictation_no_sentences
            } else {
                previous = chosen.map { it.id }
                val sentences = if (fixed || source != DictationSource.MISTAKES) chosen else
                    chosen.map { it.copy(meaning = it.meaningFor(settings.meaningLang)) }
                session = DictationSession(
                    sentences,
                    pendingMeanings = sentences.filter { it.meaning.isBlank() }.map { it.id }.toSet(),
                )
                setNumber++
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            session = null
            message = Res.string.dictation_no_sentences
        } finally {
            loading = false
        }
    }
    LaunchedEffect(language.code, settings.meaningLang, lesson?.id, videoId, path, subs, example) {
        if (fixed && session == null) start()
    }

    fun open(chosen: DictationLesson) {
        message = null
        session = chosen.session(settings.meaningLang)
        setNumber++
    }

    val close: () -> Unit = { if (fixed || session == null) back() else session = null }
    BackHandler { close() }
    KeyboardResizeEffect()

    fun updateSession(before: DictationSession, after: DictationSession) {
        session = after
        if (before.round != DictationRound.DONE && after.round == DictationRound.DONE) {
            val missed = after.missed
            container.appScope.launch {
                prefs.record(language.code, missed, after.sentences - missed.toSet())
                if (after.lessonId.isNotBlank()) prefs.saveLessonResult(language.code, after.lessonId, after.sentences.size - missed.size)
            }
        } else if (after.answers.size > before.answers.size && !after.answers.last().correct) {
            container.appScope.launch { prefs.record(language.code, listOf(before.sentence)) }
        }
    }

    val current = session
    val options = current?.let { savedOptions.forLesson(it.lessonId) } ?: savedOptions
    val repository = container.translations(settings)
    val target = settings.meaningLang
    val generation = setNumber
    LaunchedEffect(generation, current != null, repository, target) {
        val initial = current ?: return@LaunchedEffect
        if (initial.pendingMeanings.isEmpty()) return@LaunchedEffect
        val translations = WatchTranslations(TranslationOverrides(container.cache), language.code, target) {
            repository.translateText(it, language.code, target)
        }
        for (sentence in initial.sentences.filter { it.id in initial.pendingMeanings }) launch {
            val text = withTimeoutOrNull(10_000) {
                translations.load(sentence.text)
                translations.states[sentence.text]?.text
            }.orEmpty()
            if (generation == setNumber) {
                session?.let { live -> updateSession(live, live.resolveMeaning(sentence.id, text, target)) }
            }
        }
    }

    Column(
        Modifier.fillMaxSize().background(colors.page).imePadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            IconButton(close) { Icon(Icons.Default.Close, stringResource(Res.string.close), tint = colors.secondary) }
            if (current == null) {
                Text(stringResource(Res.string.dictation_title), Modifier.weight(1f), color = colors.ink, style = MaterialTheme.typography.titleLarge)
            } else {
                val progress by animateFloatAsState(current.progress)
                LinearProgressIndicator(
                    { progress }, Modifier.weight(1f).height(4.dp).clip(CircleShape),
                    color = lessonBlue, trackColor = colors.border, gapSize = 0.dp, drawStopIndicator = {},
                )
            }
            IconButton({ settingsOpen = true }) { Icon(Icons.Default.Tune, stringResource(Res.string.dictation_settings), tint = colors.secondary) }
        }
        val page = Modifier.weight(1f).widthIn(max = 520.dp).fillMaxWidth()
        when {
            loading || fixed && current == null && message == null -> Box(page, Alignment.Center) { CircularProgressIndicator() }
            current == null && fixed -> Box(page.padding(22.dp), Alignment.Center) { message?.let { DictationMessage(it, colors) } }
            current == null -> DictationStart(
                page, colors, course, results, level, settings.meaningLang, mistakes.size, message, voiceChoice,
                selectLevel = { chosenLevel = it },
                open = ::open,
                start = { source = it; message = null; if (it == DictationSource.VIDEOS) openVideos() else scope.launch { start() } },
                download = openDownloads.takeIf { message == Res.string.dictation_no_lessons },
            )
            current.round == DictationRound.DONE && current.lessonId.isNotBlank() -> {
                val next = course.after(current.lessonId)
                DictationResult(
                    page, current, language, options, colors,
                    button = if (next != null) Res.string.dictation_next_lesson else Res.string.dictation_all_lessons,
                    repeat = { course.lessons.firstOrNull { it.id == current.lessonId }?.let(::open) },
                ) { if (next != null) open(next) else session = null }
            }
            current.round == DictationRound.DONE -> DictationResult(page, current, language, options, colors) { scope.launch { start() } }
            else -> DictationExercise(page, container, settings, language, current, options, options.offline && !fixed, course.voices, colors, change = { edited ->
                val live = session
                if (live != null && live.round == current.round && live.index == current.index) {
                    session = live.copy(typed = edited.typed, hinted = edited.hinted)
                }
            }) { correct ->
                val live = session
                if (live != null && live.round == current.round && live.index == current.index) updateSession(live, live.next(correct))
            }
        }
    }
    if (settingsOpen) DictationSettingsSheet(savedOptions, prefs, voiceChoice.takeIf { !fixed && course.lessons.isNotEmpty() }) { settingsOpen = false }
}

/** Sentences of every lesson the learner has read; a beginner gets the first lesson of their level. */
private suspend fun readLessonSentences(container: AppContainer, language: LanguageSpec, meaningLocale: String): List<DictationSentence> {
    val bundle = loadDialogueBundle(language.code)
    val best = container.settings.lessonAnswers.best.first()
    val documents = container.texts.observeAll(language.code).first().associateBy { it.externalKey }
    val lessons = learningLevels.flatMap { bundle.orderedLessons(language.code, it) }
    val read = lessons.filter { it.id in best || dialogueReadingPercent(documents[it.externalKey]) > 0 }
    fun sentences(from: List<DialoguePreviewLesson>) = from.flatMap { lessonDictation(it, language, meaningLocale) }
    return sentences(read).ifEmpty {
        val level = container.settings.dailyPlan.state.first().levels[language.code]
        sentences(listOfNotNull(lessons.firstOrNull { it.level == level } ?: lessons.firstOrNull()))
    }
}

private suspend fun videoSentences(container: AppContainer, language: LanguageSpec, videoId: String, path: String, subs: String): List<DictationSentence> {
    val cues: List<SubtitleCue> = if (subs.isNotBlank()) withContext(Dispatchers.IO) {
        parseSubtitleFile(subs, FileSystem.SYSTEM.read(subs.toPath()) { readUtf8() }, language)
    } else if (videoId.isBlank()) emptyList() else {
        val captions = CaptionCache(container.cache).load(videoId, language, YoutubeCaptionFetcher(container.http))
        val correction = if (captions.autoGenerated == true) CaptionCorrectionCache(container.cache).read(videoId, language, captions) else null
        (correction?.takeIf { it.enabled }?.applyTo(captions) ?: captions).cues
    }
    return videoDictation(cues, language, videoId, path)
}

/** Keeps this size and weight; only the font and the direction follow the text. */
@Composable
private fun androidx.compose.ui.text.TextStyle.forContent(text: String) =
    contentStyle(text).let { copy(textDirection = it.textDirection, fontFamily = it.fontFamily) }

@Composable
private fun DictationText(text: String, color: Color, modifier: Modifier = Modifier, style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.bodyLarge) =
    Text(text, modifier.fillMaxWidth(), color = color, textAlign = TextAlign.Center, style = style.forContent(text))

@Composable
private fun DictationButton(label: String, color: Color = lessonBlue, enabled: Boolean = true, onClick: () -> Unit) {
    val background by animateColorAsState(color)
    Button(
        onClick, Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(top = 8.dp, bottom = 20.dp).heightIn(min = 52.dp),
        enabled = enabled, shape = CircleShape,
        colors = ButtonDefaults.buttonColors(containerColor = background, contentColor = Color.White),
    ) { Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
}

@Composable
private fun DictationStart(
    modifier: Modifier,
    colors: InteractiveLessonColors,
    course: DictationCourse,
    results: Map<String, Int>,
    level: String?,
    locale: String,
    mistakes: Int,
    message: StringResource?,
    voiceChoice: @Composable () -> Unit,
    selectLevel: (String) -> Unit,
    open: (DictationLesson) -> Unit,
    start: (DictationSource) -> Unit,
    download: (() -> Unit)?,
) {
    val shape = RoundedCornerShape(18.dp)
    Column(modifier) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            LessonCoverImage("meeting", Modifier.fillMaxWidth().aspectRatio(440 / 176f).clip(RoundedCornerShape(20.dp)))
            if (course.lessons.isNotEmpty()) {
                voiceChoice()
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    course.levels.forEach { value ->
                        val done = course.lessons.count { it.level == value && it.id in results }
                        val total = course.lessons.count { it.level == value }
                        FilterChip(level == value, { selectLevel(value) }, {
                            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(value, style = MaterialTheme.typography.titleSmall)
                                Text("${formatReaderNumber(done)}/${formatReaderNumber(total)}", maxLines = 1, style = MaterialTheme.typography.labelSmall)
                            }
                        }, Modifier.weight(1f))
                    }
                }
                val suggested = course.suggested(level, results.keys)
                course.lessons.filter { it.level == level }.forEachIndexed { index, lesson ->
                    val next = lesson == suggested
                    val right = results[lesson.id]
                    Row(
                        Modifier.fillMaxWidth().clip(shape).background(if (next) colors.blueTint else colors.card)
                            .border(1.dp, if (next) lessonBlue else colors.border, shape)
                            .clickable(role = Role.Button) { open(lesson) }.padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            Modifier.size(34.dp).background(if (right != null) lessonGreen else if (next) lessonBlue else colors.border, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (right != null) Icon(Icons.Default.Check, stringResource(Res.string.dictation_lesson_done), Modifier.size(18.dp), tint = Color.White)
                            else Text(formatReaderNumber(index + 1), color = if (next) Color.White else colors.secondary, style = MaterialTheme.typography.labelLarge)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(lesson.title, color = colors.ink, style = MaterialTheme.typography.titleMedium.forContent(lesson.title))
                            val subtitle = lesson.titles[locale].orEmpty()
                            if (subtitle.isNotBlank() && subtitle != lesson.title) {
                                Text(subtitle, color = colors.secondary, style = MaterialTheme.typography.bodySmall.forContent(subtitle))
                            }
                        }
                        if (right != null) Text(
                            stringResource(Res.string.dictation_count, formatReaderNumber(right), formatReaderNumber(lesson.sentences.size)),
                            color = colors.greenInk, style = MaterialTheme.typography.labelMedium,
                        ) else if (next) Text(stringResource(Res.string.dictation_suggested), color = lessonBlue, style = MaterialTheme.typography.labelMedium)
                    }
                }
                Text(
                    stringResource(Res.string.dictation_choose), Modifier.fillMaxWidth().padding(top = 10.dp),
                    color = colors.secondary, style = MaterialTheme.typography.titleSmall,
                )
            }
            @Composable fun choice(value: DictationSource, title: StringResource, text: String, enabled: Boolean = true) {
                Column(
                    Modifier.fillMaxWidth().clip(shape).background(colors.card).border(1.dp, colors.border, shape)
                        .clickable(enabled, role = Role.Button) { start(value) }.padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    Text(stringResource(title), color = if (enabled) colors.ink else colors.muted, style = MaterialTheme.typography.titleMedium)
                    Text(text, color = colors.secondary, style = MaterialTheme.typography.bodySmall)
                }
            }
            choice(
                DictationSource.MISTAKES, Res.string.dictation_source_mistakes,
                if (mistakes == 0) stringResource(Res.string.dictation_source_mistakes_none)
                else pluralStringResource(Res.plurals.dictation_source_mistakes_count, mistakes, formatReaderNumber(mistakes)),
                enabled = mistakes > 0,
            )
            choice(DictationSource.LESSONS, Res.string.dictation_source_lessons, stringResource(Res.string.dictation_source_lessons_text))
            choice(DictationSource.VIDEOS, Res.string.dictation_source_videos, stringResource(Res.string.dictation_source_videos_text))
            message?.let { DictationMessage(it, colors) }
        }
        if (download != null) DictationButton(stringResource(Res.string.learn_downloads_title), onClick = download)
    }
}

@Composable
private fun DictationMessage(message: StringResource, colors: InteractiveLessonColors) =
    DictationText(stringResource(message), colors.orangeInk, Modifier.semantics { liveRegion = LiveRegionMode.Polite })

@Composable
private fun DictationExercise(
    modifier: Modifier,
    container: AppContainer,
    settings: AppSettings,
    language: LanguageSpec,
    session: DictationSession,
    options: DictationOptions,
    offline: Boolean,
    voices: DictationVoicePack?,
    colors: InteractiveLessonColors,
    change: (DictationSession) -> Unit,
    next: (correct: Boolean) -> Unit,
) {
    val sentence = session.sentence
    val round = session.round
    val clips = rememberKeySounds(options.sound)
    val marks = remember(session.typed, sentence.text, language, options.strictCase) { typingMarks(session.typed, sentence.text, language, options.strictCase) }
    val correct = remember(round, session.typed, sentence.text, language, options) {
        round == DictationRound.LISTEN || dictationCorrect(session.typed, sentence.text, language, options.strictAccents, options.strictCase)
    }
    val solved = correct && round != DictationRound.LISTEN
    LaunchedEffect(solved, sentence.id, round) { if (solved) clips?.playBell() }

    // Without YouTube the rest of the set uses the recordings; a single removed video changes only its own sentence.
    var youtubeDown by remember { mutableStateOf(false) }
    var removed by remember { mutableStateOf(emptySet<String>()) }
    val replaced = sentence.clip.isNotBlank() && (youtubeDown || sentence.id in removed)
    val showsVideo = sentence.video && !replaced && !(offline && sentence.videoId.isNotBlank())
    // From its meaning a sentence is written in silence and heard once it is right: at once from the recording, otherwise from the video.
    val silent = round == DictationRound.MEANING && !solved
    val voiceStates by container.dictationVoices.states.collectAsState()
    val recorded = sentence.clip.isNotBlank() && voiceStates[language.code] == DictationVoiceState.Ready
    val videoHidden = round == DictationRound.MEANING && (silent || recorded)
    val playsVideo = showsVideo && !videoHidden
    var controller by remember(sentence.videoId, sentence.path, playsVideo) { mutableStateOf<VideoController?>(null) }
    var request by remember(sentence.id, round) { mutableStateOf(0 to 1f) }
    var heard by remember(sentence.id, round) { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf(false) }
    var deviceReads by remember { mutableStateOf(false) }
    val player = remember { createAudioPlayer() }
    val tts = remember { createTts() }
    val lessons = remember { mutableMapOf<String, Map<String, DialoguePreviewLesson>>() }
    DisposableEffect(player, tts) { onDispose { player.stop(); tts.stop() } }
    TrackActivity(container, "dictation", language.code, if (playsVideo) ActivityKind.WATCHING else ActivityKind.LISTENING, playing)
    LaunchedEffect(sentence.id, round, silent, request, controller, playsVideo) {
        val video = controller
        if (silent || playsVideo && video == null) return@LaunchedEffect
        playing = true
        try {
            // The bell of a right sentence rings first.
            delay(if (round == DictationRound.MEANING && request.first == 0) 700 else 250)
            if (video != null) {
                if (!video.playPart(sentence, request.second)) { youtubeDown = true; return@LaunchedEffect }
            } else if (sentence.clip.isNotBlank()) {
                val clip = container.dictationVoices.clip(language.code, voices, sentence.clip)
                deviceReads = clip == null
                if (clip != null) player.playFrom(clip, 0, request.second)
                else ttsSpeak(tts, sentence.text, language.code, settings.speechRate * request.second)
            } else {
                val lesson = sentence.lessonId.takeIf(String::isNotBlank)?.let { lessonId ->
                    lessons.getOrPut(sentence.level) {
                        loadDialogueBundle(language.code, sentence.level).lessons.associateBy { it.id }
                    }[lessonId]
                }
                val clip = lesson?.let { withContext(Dispatchers.IO) { lessonTurnAudioPath(it, sentence.turnId) } }
                if (clip != null) player.playFrom(clip, 0, request.second)
                else ttsSpeak(tts, sentence.text, language.code, settings.speechRate * request.second)
            }
            heard = (heard + 1).coerceAtMost(3)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // The sentence can still be read and written without its sound.
        } finally {
            playing = false
        }
    }
    val videoError by ((controller as? VideoStatus)?.error ?: remember { MutableStateFlow<String?>(null) }).collectAsState()
    LaunchedEffect(videoError, sentence.id) { if (videoError != null) removed = removed + sentence.id }

    // On a computer the learner types at once. Without this the button pressed last keeps the focus, and a space presses it again.
    val paperFocus = remember { FocusRequester() }
    if (LocalDesktopLayout.current && round != DictationRound.LISTEN && !session.waitingForMeaning) {
        LaunchedEffect(sentence.id, round, request, session.typed) { paperFocus.requestFocus() }
    }

    val keyboardOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val direction = if (language.direction == TextDir.RTL) TextDirection.Rtl else TextDirection.Ltr
    Column(modifier) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) prompt@{
            // The keyboard leaves little room, and the paper matters more than the picture.
            AnimatedVisibility(!keyboardOpen) { RoundSteps(round, colors) }
            val count = stringResource(Res.string.dictation_count, formatReaderNumber(session.index + 1), formatReaderNumber(session.sentences.size))
            val frame = RoundedCornerShape(20.dp)
            if (showsVideo) Box(Modifier.fillMaxWidth(if (keyboardOpen) .6f else 1f)) {
                key(sentence.videoId, sentence.path) {
                    val screen = Modifier.fillMaxWidth().aspectRatio(16 / 9f).clip(frame)
                    when {
                        videoHidden && sentence.videoId.isNotBlank() -> VideoThumbnail(screen, container.videoThumbnails, sentence.videoId)
                        videoHidden -> Unit
                        sentence.path.isNotBlank() -> LocalVideoPlayer(sentence.path, { controller = it }, screen)
                        else -> YoutubePlayer(sentence.videoId, { controller = it }, screen, interactive = false)
                    }
                }
            } else AnimatedVisibility(!keyboardOpen) {
                LessonCoverImage(
                    sentence.picture, Modifier.fillMaxWidth().clip(frame), showPlaceholder = false,
                    contentScale = androidx.compose.ui.layout.ContentScale.FillWidth,
                )
            }
            Text(count, color = colors.muted, style = MaterialTheme.typography.labelLarge.forContent(count))
            if (deviceReads && !showsVideo) DictationText(stringResource(Res.string.dictation_voice_missing), colors.orangeInk, style = MaterialTheme.typography.bodySmall)
            else if (replaced && !offline) DictationText(stringResource(Res.string.dictation_video_replaced), colors.orangeInk, style = MaterialTheme.typography.bodySmall)
            else if (videoError != null) DictationText(stringResource(Res.string.watch_video_unavailable), colors.orangeInk)
            DictationText(
                stringResource(when (round) {
                    DictationRound.LISTEN -> Res.string.dictation_round_listen
                    DictationRound.HEAR -> Res.string.dictation_round_hear
                    else -> Res.string.dictation_round_meaning
                }),
                colors.secondary, style = MaterialTheme.typography.bodyMedium,
            )
            if (session.waitingForMeaning) {
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                return@prompt
            }
            val sound: @Composable () -> Unit = {
                DictationSpeaker(colors, playing) { rate -> request = request.first + 1 to rate }
            }
            if (round == DictationRound.HEAR) sound()
            if (round == DictationRound.MEANING) DictationText(sentence.meaning, colors.ink, style = MaterialTheme.typography.titleMedium)
            TypewriterPaper(advanced = solved) { ink, red, orange ->
                if (round == DictationRound.LISTEN) {
                    Text(sentence.text, Modifier.fillMaxWidth(), color = ink, style = typewriterStyle(sentence.text, direction))
                } else PaperTypingField(
                    session.typed, { change(session.copy(typed = it)) }, sentence.text, direction, marks, options.strictAccents,
                    clips, ink, red, orange, onDone = if (solved) ({ next(true) }) else null,
                    modifier = Modifier.focusRequester(paperFocus),
                )
            }
            if (round == DictationRound.LISTEN) {
                if (sentence.meaning.isNotBlank()) DictationText(sentence.meaning, colors.secondary)
                sound()
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    repeat(3) { Box(Modifier.size(6.dp).background(if (it < heard) lessonGreen else colors.border, CircleShape)) }
                }
            } else {
                if (round == DictationRound.MEANING && solved) sound()
                if (marks.accents.isNotEmpty() && !options.strictAccents) {
                    DictationText(stringResource(Res.string.dictation_accent_note), colors.orangeInk, style = MaterialTheme.typography.bodySmall)
                }
                OutlinedIconButton({ clips?.playKey(' '); change(session.hint(language)) }, enabled = !solved, border = androidx.compose.foundation.BorderStroke(1.dp, colors.border)) {
                    androidx.compose.material3.Icon(Icons.Outlined.Lightbulb, stringResource(Res.string.dictation_hint), Modifier.size(20.dp), tint = colors.secondary)
                }
            }
            Spacer(Modifier.height(4.dp))
        }
        if (!session.waitingForMeaning) {
            DictationButton(stringResource(Res.string.learn_lesson_continue), if (solved) lessonGreen else lessonBlue) { next(correct) }
        }
    }
}

private const val VIDEO_LEAD_IN_MS = 250L

/** With no connection the YouTube page stays silent and reports no error. */
private const val VIDEO_START_LIMIT_MS = 10_000L

/** False when the video did not start and a recording can take its place. */
private suspend fun VideoController.playPart(sentence: DictationSentence, rate: Float): Boolean {
    val start = (sentence.startMs - VIDEO_LEAD_IN_MS).coerceAtLeast(0)
    fun end() = durationMs.value.takeIf { it > 0 }?.let { minOf(it, sentence.endMs) } ?: sentence.endMs
    if (start >= end()) return true
    try {
        setRate(rate)
        seekTo(start)
        play()
        if (sentence.clip.isNotBlank() && withTimeoutOrNull(VIDEO_START_LIMIT_MS) { isPlaying.first { it } } == null) return false
        withTimeoutOrNull(24_000) {
            // The old position may still be reported for a moment after the jump.
            withTimeoutOrNull(4_000) { positionMs.first { it in start..<end() } }
            positionMs.combine(durationMs) { position, _ -> position >= end() }.first { it }
        }
        return true
    } finally {
        pause()
    }
}

@Composable
private fun DictationSpeaker(colors: InteractiveLessonColors, playing: Boolean, play: (rate: Float) -> Unit) {
    val halo by animateDpAsState(if (playing) 11.dp else 7.dp)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            val slow = stringResource(Res.string.dictation_play_slow)
            Box(
                Modifier.size(48.dp).padding(2.dp).clip(CircleShape).border(1.dp, colors.border, CircleShape)
                    .clickable(role = Role.Button) { play(.7f) }.semantics { contentDescription = slow },
                contentAlignment = Alignment.Center,
            ) { Text("0.7×", color = colors.secondary, style = MaterialTheme.typography.labelMedium) }
            Box(Modifier.size(86.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size(64.dp + halo * 2).background(lessonBlue.copy(alpha = .13f), CircleShape))
                Box(
                    Modifier.size(64.dp).clip(CircleShape).background(lessonBlue).clickable(role = Role.Button) { play(1f) },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.AutoMirrored.Filled.VolumeUp, stringResource(Res.string.dictation_play), Modifier.size(28.dp), tint = Color.White) }
            }
            Spacer(Modifier.width(48.dp))
        }
    }
}

/** A sheet of paper in the roller of a typewriter. It moves up a line when the sentence is right. */
@Composable
private fun TypewriterPaper(advanced: Boolean, content: @Composable (ink: Color, red: Color, orange: Color) -> Unit) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < .5f
    val paper = if (dark) Color(0xFF2C2A25) else Color(0xFFFFFDF7)
    val roller = if (dark) listOf(Color(0xFF6A779F), Color(0xFF333F6B)) else listOf(Color(0xFF4A5784), Color(0xFF1B2650))
    val shift by animateDpAsState(if (advanced) 14.dp else 0.dp)
    Box(Modifier.fillMaxWidth()) {
        Box(
            Modifier.padding(start = 12.dp, end = 12.dp, top = 7.dp + shift).fillMaxWidth()
                .shadow(6.dp, RoundedCornerShape(4.dp)).background(paper).heightIn(min = 112.dp)
                .padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 14.dp),
        ) {
            if (dark) content(Color(0xFFF1ECDF), Color(0xFFFF9A9A), Color(0xFFFFBE89))
            else content(Color(0xFF1B2340), Color(0xFFD02F37), Color(0xFFA86400))
        }
        // Behind the moved sheet the paper goes on up to the roller.
        Box(Modifier.padding(start = 12.dp, end = 12.dp, top = 7.dp).fillMaxWidth().height(shift + 2.dp).background(paper))
        Box(Modifier.fillMaxWidth().height(14.dp).background(Brush.verticalGradient(roller), RoundedCornerShape(7.dp)))
    }
}

private fun lineIcon(name: String, vararg paths: String): ImageVector = ImageVector.Builder(name, 40.dp, 22.dp, 40f, 22f).apply {
    paths.forEach {
        addPath(addPathNodes(it), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    }
}.build()

private const val EAR = "M4 9a6 6 0 0 1 12 0c0 4-4 4-4 8a3 3 0 0 1-5 2M7.5 9a2.5 2.5 0 0 1 5 0c0 1.8-1.8 2-1.8 3.5"
private const val PEN = "M24 18l1-4 8.5-8.5a2.1 2.1 0 0 1 3 3L28 17z"
private val roundIcons = listOf(
    lineIcon("Listen", EAR, "M22 11c4-6.5 11-6.5 15 0-4 6.5-11 6.5-15 0z", "M27.2 11a2.3 2.3 0 1 0 4.6 0a2.3 2.3 0 1 0 -4.6 0z"),
    lineIcon("Hear", EAR, PEN),
    lineIcon("Meaning", "M3 5h14v9H9l-3.5 3.5V14H3zM6.5 9.5h7", PEN),
)

@Composable
private fun RoundSteps(round: DictationRound, colors: InteractiveLessonColors) {
    val labels = listOf(Res.string.dictation_round_listen, Res.string.dictation_round_hear, Res.string.dictation_round_meaning)
    Row(verticalAlignment = Alignment.CenterVertically) {
        roundIcons.forEachIndexed { index, icon ->
            if (index > 0) Box(Modifier.width(22.dp).height(1.dp).background(colors.border))
            Box(
                Modifier.size(52.dp, 34.dp).background(if (index == round.ordinal) colors.blueTint else Color.Transparent, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                androidx.compose.material3.Icon(
                    icon, stringResource(labels[index]), Modifier.size(40.dp, 22.dp),
                    tint = if (index == round.ordinal) colors.blueInk else if (index < round.ordinal) lessonGreen else colors.muted,
                )
            }
        }
    }
}

@Composable
private fun DictationResult(
    modifier: Modifier,
    session: DictationSession,
    language: LanguageSpec,
    options: DictationOptions,
    colors: InteractiveLessonColors,
    button: StringResource = Res.string.dictation_again,
    repeat: (() -> Unit)? = null,
    next: () -> Unit,
) {
    Column(modifier) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val right = session.sentences.size - session.missed.size
            DictationText(
                stringResource(Res.string.dictation_count, formatReaderNumber(right), formatReaderNumber(session.sentences.size)),
                colors.greenInk, style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.ExtraBold),
            )
            DictationText(stringResource(Res.string.dictation_result_text), colors.secondary)
            if (session.skippedMeanings) {
                DictationText(stringResource(Res.string.dictation_no_translation), colors.orangeInk, style = MaterialTheme.typography.bodySmall)
            }
            session.sentences.forEach { sentence ->
                // The last wrong answer teaches more than a later right one.
                val answers = session.answers.filter { it.sentence == sentence.id }
                val answer = answers.lastOrNull { !it.correct } ?: answers.lastOrNull()
                val shape = RoundedCornerShape(18.dp)
                Column(
                    Modifier.fillMaxWidth().background(colors.card, shape).border(1.dp, colors.border, shape).padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (sentence.meaning.isNotBlank()) Text(
                        sentence.meaning, Modifier.fillMaxWidth(), color = colors.secondary,
                        style = MaterialTheme.typography.bodySmall.forContent(sentence.meaning),
                    )
                    CompositionLocalProvider(LocalLayoutDirection provides if (language.direction == TextDir.RTL) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                        Text(
                            if (answer == null || dictationCorrect(answer.typed, sentence.text, language, options.strictAccents, options.strictCase)) buildAnnotatedString { append(sentence.text) }
                            else correctedSentence(answer.typed, sentence.text, language, options, MaterialTheme.colorScheme.error, colors.greenInk),
                            Modifier.fillMaxWidth(), color = colors.ink,
                            style = MaterialTheme.typography.bodyLarge.forContent(sentence.text),
                        )
                    }
                }
            }
            if (session.missed.isNotEmpty()) DictationText(stringResource(Res.string.dictation_result_saved), colors.secondary, style = MaterialTheme.typography.bodySmall)
        }
        if (repeat != null) TextButton(repeat, Modifier.align(Alignment.CenterHorizontally)) { Text(stringResource(Res.string.dictation_repeat_lesson)) }
        DictationButton(stringResource(button), onClick = next)
    }
}

private fun correctedSentence(typed: String, sentence: String, language: LanguageSpec, options: DictationOptions, red: Color, green: Color) = buildAnnotatedString {
    if (typed.isBlank()) {
        withStyle(SpanStyle(color = green, fontWeight = FontWeight.Bold)) { append(sentence) }
        return@buildAnnotatedString
    }
    dictationDiff(typed, sentence, language, options.strictAccents, options.strictCase).forEachIndexed { index, word ->
        if (index > 0) append(' ')
        if (word.matches) { append(word.expected.orEmpty()); return@forEachIndexed }
        word.entered?.let { withStyle(SpanStyle(color = red, textDecoration = TextDecoration.LineThrough)) { append(it) } }
        if (word.entered != null && word.expected != null) append(' ')
        word.expected?.let { withStyle(SpanStyle(color = green, fontWeight = FontWeight.Bold, textDecoration = TextDecoration.Underline)) { append(it) } }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun DictationSettingsSheet(options: DictationOptions, prefs: DictationPrefs, voiceChoice: (@Composable () -> Unit)?, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    val clips = rememberKeySounds(options.sound)
    var picked by remember { mutableStateOf<KeySound?>(null) }
    var previewJob by remember { mutableStateOf<Job?>(null) }
    fun playPreview() {
        previewJob?.cancel()
        previewJob = clips?.let { scope.launch { preview(it) } }
    }
    LaunchedEffect(clips) { if (picked == options.sound) playPreview() }
    EditorialBottomSheet(close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 22.dp, end = 22.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            voiceChoice?.invoke()
            Text(stringResource(Res.string.dictation_key_sound), style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                keySoundLabels.forEach { (sound, label) ->
                    FilterChip(options.sound == sound, {
                        previewJob?.cancel()
                        picked = sound
                        if (options.sound == sound) playPreview()
                        scope.launch { prefs.setSound(sound) }
                    }, { Text(stringResource(label)) })
                }
            }
            DictationSwitch(options.strictCase, Res.string.dictation_case, Res.string.dictation_case_text) { scope.launch { prefs.setStrictCase(it) } }
            DictationSwitch(options.strictAccents, Res.string.dictation_strict, Res.string.dictation_strict_text) { scope.launch { prefs.setStrictAccents(it) } }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun DictationVoiceChoice(
    offline: Boolean,
    pack: DictationVoicePack?,
    state: DictationVoiceState?,
    change: (Boolean) -> Unit,
    download: () -> Unit,
    delete: () -> Unit,
) = Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        listOf(false to Res.string.dictation_voice_video, true to Res.string.dictation_voice_offline).forEachIndexed { index, (value, label) ->
            SegmentedButton(offline == value, { change(value) }, SegmentedButtonDefaults.itemShape(index, 2)) { Text(stringResource(label)) }
        }
    }
    Text(
        stringResource(if (offline) Res.string.dictation_voice_offline_text else Res.string.dictation_voice_video_text), Modifier.fillMaxWidth(),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (pack == null || state == null) return@Column
    val size = formatBackupSize(stringResource(Res.string.batch_a_backup_size_mb), pack.bytes)
    if (state is DictationVoiceState.Loading) {
        val percent = formatReaderNumber(state.percent)
        Text(stringResource(Res.string.dictation_voice_loading, percent), style = MaterialTheme.typography.labelLarge)
        LinearProgressIndicator({ state.percent / 100f }, Modifier.fillMaxWidth())
    } else FlowRow(verticalArrangement = Arrangement.Center, itemVerticalAlignment = Alignment.CenterVertically) {
        if (state == DictationVoiceState.Ready) {
            Text(stringResource(Res.string.dictation_voice_ready, size), style = MaterialTheme.typography.labelLarge)
            TextButton(delete) { Text(stringResource(Res.string.delete)) }
        } else {
            if (state == DictationVoiceState.Failed) Text(
                stringResource(Res.string.dictation_voice_failed), Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
            )
            FilledTonalButton(download) { Text(stringResource(Res.string.dictation_voice_download, size)) }
        }
    }
}

@Composable
private fun DictationSwitch(checked: Boolean, title: StringResource, text: StringResource, change: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = change).padding(vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    Column(Modifier.weight(1f)) {
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Switch(checked, onCheckedChange = null)
}

internal val keySoundLabels = listOf(
    KeySound.OLD to Res.string.dictation_sound_old, KeySound.FINE to Res.string.dictation_sound_fine,
    KeySound.SOFT to Res.string.dictation_sound_soft, KeySound.MECHANICAL to Res.string.dictation_sound_mechanical,
    KeySound.OFF to Res.string.dictation_sound_off,
)

internal suspend fun preview(clips: SoundClips) {
    delay(200) // Android decodes a new sound in the background first.
    for (char in "bonjour ") { clips.playKey(char); delay(if (char == 'n') 210 else 140) }
}
