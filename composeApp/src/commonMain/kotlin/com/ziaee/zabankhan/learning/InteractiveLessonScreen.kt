package com.ziaee.zabankhan.learning

import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ziaee.zabankhan.lang.LanguageSpec
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.lang.TextDir
import com.ziaee.zabankhan.lang.isRtlText
import com.ziaee.zabankhan.lang.tokenize
import com.ziaee.zabankhan.lang.wordAt
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.speech.ShadowPhase
import com.ziaee.zabankhan.assistant.AssistantContext
import com.ziaee.zabankhan.assistant.AssistantFab
import com.ziaee.zabankhan.speech.ShadowingController
import com.ziaee.zabankhan.speech.createAudioPlayer
import com.ziaee.zabankhan.speech.createTts
import com.ziaee.zabankhan.speech.createSpeechRecognizer
import com.ziaee.zabankhan.speech.passes
import com.ziaee.zabankhan.ui.SectionTour
import com.ziaee.zabankhan.ui.TourSection
import com.ziaee.zabankhan.ui.TourTarget
import com.ziaee.zabankhan.ui.tourTarget
import com.ziaee.zabankhan.ui.LocalDesktopLayout
import com.ziaee.zabankhan.ui.reader.ReaderSelection
import com.ziaee.zabankhan.ui.reader.ShadowingAlignment
import com.ziaee.zabankhan.speech.rememberVoiceRecordingPermission
import com.ziaee.zabankhan.ui.contentStyle
import com.ziaee.zabankhan.ui.reader.formatReaderNumber
import com.ziaee.zabankhan.datapack.LanguageDataPacks
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import com.ziaee.zabankhan.ui.IconButton
import com.ziaee.zabankhan.ui.Icon

internal val lessonBlue = Color(0xFF2F6BFF)
private val lessonBlueEdge = Color(0xFF1C4BD1)
private val lessonStreak = Color(0xFFE8730C)
internal val lessonGreen = Color(0xFF22A06B)
internal val lessonRed = Color(0xFFE5484D)
/** Room at the end of every scrolling lesson page, so its last line can clear the floating assistant button. */
private val assistantFabClearance = 64.dp
private val lessonEasing = CubicBezierEasing(.2f, .8f, .2f, 1f)
private class LessonWordTap(val language: LanguageSpec, val open: (ReaderSelection) -> Unit)
private val LocalLessonWordTap = staticCompositionLocalOf<LessonWordTap?> { null }
private enum class InteractiveLessonPage { None, Retell, Dictation, Resources }
private fun wordsMatchRate(words: List<DictationWord>): Float = if (words.isEmpty()) 1f else words.count { it.matches }.toFloat() / words.size
private val interactiveDraftSaver = Saver<LessonQuestionDraft, String>(
    save = { Json.encodeToString(LessonQuestionDraft.serializer(), it) },
    restore = { Json.decodeFromString<LessonQuestionDraft>(it) },
)

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun InteractiveLessonScreen(
    lesson: DialoguePreviewLesson,
    meaningLocale: String,
    draft: LessonQuestionDraft,
    feedbackPrefs: LessonFeedbackPrefs,
    speechRate: Float,
    dictionary: @Composable (close: () -> Unit) -> Unit,
    wordSheet: @Composable (selection: ReaderSelection, close: () -> Unit) -> Unit,
    runAction: (suspend () -> Unit) -> Unit,
    savePractice: suspend (LessonQuestionDraft) -> Unit,
    finishPractice: suspend (Int) -> Unit,
    back: () -> Unit,
    openLessonText: () -> Unit,
    next: () -> Unit,
    nextLabel: StringResource,
    requirePass: Boolean,
    retellPage: @Composable (back: () -> Unit) -> Unit,
    dictationPage: @Composable (back: () -> Unit) -> Unit,
    resourcesPage: @Composable (back: () -> Unit, openRetell: () -> Unit, openDictation: () -> Unit) -> Unit,
    otherLessonQuestions: List<DialogueQuestion> = emptyList(),
    openGrammarNote: ((String) -> Unit)? = null,
    practicePage: @Composable (questions: List<DialogueQuestion>, back: () -> Unit) -> Unit = { _, _ -> },
) {
    var practiceNote by rememberSaveable(lesson.id) { mutableStateOf<String?>(null) }
    var page by rememberSaveable(lesson.id) { mutableStateOf(InteractiveLessonPage.None) }
    val steps = remember(lesson, meaningLocale) { lessonSteps(lesson, meaningLocale) }
    val questions = remember(lesson) { lesson.questions.sortedBy { it.isGrammar } }
    val feedback by feedbackPrefs.options.collectAsState(initial = null)
    val dictationOptions by com.ziaee.zabankhan.app.LocalAppContainer.current.settings.dictation.options.collectAsState(DictationOptions())
    var practice by rememberSaveable(lesson.id, stateSaver = interactiveDraftSaver) {
        mutableStateOf(restoreInteractiveDraft(steps, draft))
    }
    val stepIndex = practice.step
    val step = steps[stepIndex]
    val results = remember(practice.answers) { stepResults(practice) }
    val answer = practice.answers[ACTIVE_ANSWER]
    val checked = results[stepIndex].takeIf { practice.checked }
    val streak = if (checked == false) 0 else streakBefore(steps, results, stepIndex) + if (checked == true) 1 else 0
    var working by remember(lesson.id) { mutableStateOf(false) }
    var summaryRecorded by rememberSaveable(lesson.id) { mutableStateOf(false) }
    var finishFailed by remember(lesson.id) { mutableStateOf(false) }
    val summary = step == LessonStep.Summary
    val finishPending = shouldFinish(summaryRecorded, summary) && !finishFailed
    var checkAnimation by remember(stepIndex) { mutableIntStateOf(0) }

    fun persist(block: suspend () -> Unit) {
        if (working) return
        working = true
        runAction {
            try {
                block()
            } finally {
                working = false
            }
        }
    }

    fun leave(action: () -> Unit) {
        val atSummary = practice.step == steps.lastIndex
        if (shouldFinish(summaryRecorded, atSummary) && !finishFailed) return
        persist {
            if (!atSummary) savePractice(practice)
            action()
        }
    }
    var dictionaryOpen by rememberSaveable(lesson.id) { mutableStateOf(false) }
    BackHandler(enabled = !dictionaryOpen && practiceNote == null) { if (page != InteractiveLessonPage.None) page = InteractiveLessonPage.None else leave(back) }

    LaunchedEffect(lesson.id, summary, finishFailed) {
        if (finishPending) {
            try {
                finishPractice(score(steps, results).comprehensionCorrect)
                summaryRecorded = true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                finishFailed = true
            }
        }
    }

    val options = feedback ?: return
    val effects = rememberLessonResponseEffects(options, lesson.id)
    val motion = options.motion
    val colors = interactiveLessonColors()
    val restart: () -> Unit = {
        persist {
            val empty = LessonQuestionDraft()
            savePractice(empty)
            summaryRecorded = false
            practice = empty
        }
    }
    fun advance() = persist {
        val next = stepIndex + 1
        if (next == steps.lastIndex) {
            // Keep the last checked draft recoverable until finishPractice clears it.
            practice = practice.copy(step = next)
        } else {
            val advanced = LessonQuestionDraft(step = next, answers = practice.answers - ACTIVE_ANSWER)
            savePractice(advanced)
            practice = advanced
        }
    }

    val player = remember(lesson.id) { createAudioPlayer() }
    val tts = remember(lesson.id) { createTts() }
    var audioRequest by remember(stepIndex) { mutableStateOf<Pair<String?, Int>?>(null) }
    // Dialogue lines appear one at a time, each as its audio starts.
    var revealedTurns by remember(stepIndex) { mutableIntStateOf((step as? LessonStep.Dialogue)?.from ?: 0) }
    fun playTurn(turnId: String) {
        audioRequest = turnId to ((audioRequest?.second ?: 0) + 1)
    }
    fun stopTurn() {
        audioRequest = null to ((audioRequest?.second ?: 0) + 1)
        player.stop()
        tts.stop()
    }
    fun openPage(destination: InteractiveLessonPage) {
        stopTurn()
        page = destination
    }
    DisposableEffect(player, tts) {
        onDispose {
            player.stop()
            tts.stop()
        }
    }
    LaunchedEffect(lesson.id, stepIndex, audioRequest, page) {
        if (page != InteractiveLessonPage.None) return@LaunchedEffect
        val request = audioRequest
        val dictation = (step as? LessonStep.Exercise)?.spec as? LessonExercise.Dictation
        val turnIds = when {
            request != null -> listOfNotNull(request.first)
            step is LessonStep.Dialogue -> lesson.turns.subList(step.from, step.to).map { it.id }
            dictation != null -> listOf(dictation.turnId)
            step is LessonStep.RepeatSentence && checked == null -> listOf(step.turn.id)
            else -> emptyList()
        }
        val dialogue = step as? LessonStep.Dialogue
        // A tapped line or Stop interrupts the sequence: show every line of the step.
        if (dialogue != null && request != null) revealedTurns = dialogue.to
        try {
            if (request == null && turnIds.isNotEmpty() && motion) delay(300)
            for (id in turnIds) {
                if (dialogue != null && request == null) {
                    revealedTurns = maxOf(revealedTurns, lesson.turns.indexOfFirst { it.id == id } + 1)
                    if (motion) delay(250) // let the bubble start sliding in before its voice
                }
                try {
                    playStudyTurns(
                        lesson, listOf(id),
                        resolveClip = { turn -> withContext(Dispatchers.IO) { lessonTurnAudioPath(lesson, turn.id) } },
                        playClip = player::play,
                        speak = { text, language -> ttsSpeak(tts, text, language, speechRate) },
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Dialogue stays usable if a clip or the speech engine is unavailable.
                }
            }
        } finally {
            player.stop()
            if (dialogue != null) revealedTurns = dialogue.to
        }
    }

    // The dialogue starts again after the tour, so none of it is lost under the balloon.
    SectionTour(TourSection.LESSON, ready = !summary && !working && !dictionaryOpen && practiceNote == null && page == InteractiveLessonPage.None,
        onStart = ::stopTurn, onEnd = { revealedTurns = (step as? LessonStep.Dialogue)?.from ?: 0; audioRequest = null })

    val task = interactiveTask(step, lesson, questions, meaningLocale, dictationOptions)
    com.ziaee.zabankhan.ui.KeyboardResizeEffect(task?.dictation == true)
    val continueLabel = stringResource(Res.string.learn_lesson_continue)
    val focusManager = LocalFocusManager.current
    practiceNote?.let { noteId ->
        practicePage(practiceSet(noteId, otherLessonQuestions, lesson.questions)) { practiceNote = null }
        return
    }
    if (page != InteractiveLessonPage.None) {
        val close = { page = InteractiveLessonPage.None }
        when (page) {
            InteractiveLessonPage.Retell -> retellPage(close)
            InteractiveLessonPage.Dictation -> dictationPage(close)
            else -> resourcesPage(close, { openPage(InteractiveLessonPage.Retell) }, { openPage(InteractiveLessonPage.Dictation) })
        }
        return
    }
    var feedbackHeight by remember { mutableIntStateOf(0) }
    var tappedWord by remember(stepIndex) { mutableStateOf<ReaderSelection?>(null) }
    val wordTap = remember(lesson.id, stepIndex) {
        Languages.byCode(lesson.targetLanguage)?.let { language ->
            LessonWordTap(language) {
                stopTurn()
                tappedWord = it
            }
        }
    }
    val hasActionBar = step is LessonStep.Dialogue || task != null && checked == null
    CompositionLocalProvider(LocalLessonWordTap provides wordTap) {
    Box(Modifier.fillMaxSize()) {
      Column(
        Modifier.fillMaxSize().background(colors.page)
            .then(if (task?.dictation == true) Modifier.imePadding() else Modifier),
      ) {
        InteractiveLessonHeader(
            progress = lessonProgressFraction(stepIndex, steps.size),
            streak = streak,
            pop = checked == true && checkAnimation > 0,
            motion = motion,
            enabled = !working && !finishPending,
            summary = summary,
            colors = colors,
            close = { leave(back) },
            openDictionary = { dictionaryOpen = true },
            openLessonText = { leave(openLessonText) },
            openResources = { openPage(InteractiveLessonPage.Resources) },
        )
        AnimatedContent(
            targetState = stepIndex,
            modifier = Modifier.weight(1f).fillMaxWidth().clipToBounds(),
            transitionSpec = {
                if (motion) {
                    val direction = if (targetState > initialState) 1 else -1
                    (fadeIn(tween(300)) + slideInHorizontally(tween(300)) { direction * it / 7 }) togetherWith
                        (fadeOut(tween(300)) + slideOutHorizontally(tween(300)) { -direction * it / 7 })
                } else {
                    (EnterTransition.None togetherWith ExitTransition.None).using(null)
                }
            },
            label = "lesson step",
        ) { index ->
            val displayed = steps[index]
            val active = index == stepIndex
            when (displayed) {
                is LessonStep.Dialogue -> LessonDialogue(
                    lesson, displayed, meaningLocale, motion, colors, active, ::playTurn,
                    visibleTo = if (active) revealedTurns.coerceIn(displayed.from, displayed.to) else displayed.to,
                )
                is LessonStep.Exercise, is LessonStep.Comprehension -> {
                    val displayedTask = if (active) task else interactiveTask(displayed, lesson, questions, meaningLocale, dictationOptions)
                    if (displayedTask != null) {
                        LessonTaskContent(
                            task = displayedTask,
                            answer = answer.takeIf { active },
                            checked = checked.takeIf { active },
                            animateCheck = motion && active && checkAnimation > 0,
                            enabled = active && !working && checked == null,
                            colors = colors,
                            typing = if (options.sound) dictationOptions else dictationOptions.copy(sound = KeySound.OFF),
                            select = { value ->
                                if (active && !working && !practice.checked) {
                                    val answers = practice.answers - ACTIVE_ANSWER
                                    practice = practice.copy(answers = if (value == null) answers else answers + (ACTIVE_ANSWER to value))
                                }
                            },
                            playTurn = if (active) ::playTurn else null,
                        )
                    }
                }
                is LessonStep.RepeatSentence -> LessonRepeatSentence(
                    turn = displayed.turn,
                    language = requireNotNull(Languages.byCode(lesson.targetLanguage)),
                    locale = meaningLocale,
                    showControls = active && checked == null,
                    enabled = !working,
                    motion = motion,
                    colors = colors,
                    playOriginal = { playTurn(displayed.turn.id) },
                    stopOriginal = ::stopTurn,
                    skip = ::advance,
                    onResult = { effects.start(it, options) },
                    good = {
                        persist {
                            val marked = practice.copy(
                                answers = practice.answers + ("r$stepIndex" to "1"),
                                checked = true,
                            )
                            savePractice(marked)
                            stopTurn()
                            checkAnimation++
                            practice = marked
                        }
                    },
                )
                LessonStep.Summary -> {
                    val score = score(steps, results)
                    InteractiveLessonSummary(
                        lesson.cover, score, wrongWords(steps, results), colors, motion,
                        weakTopics = weakTopics(steps, results, questions), language = lesson.targetLanguage,
                        onPractice = { practiceNote = it }, openNote = openGrammarNote,
                        enabled = active && !working && summaryRecorded,
                        restart = restart,
                        retryFinish = if (active && finishFailed && !working) ({ finishFailed = false }) else null,
                        onRetell = { openPage(InteractiveLessonPage.Retell) },
                        onDictation = { openPage(InteractiveLessonPage.Dictation) },
                        onResources = { openPage(InteractiveLessonPage.Resources) },
                    ) {
                        val passed = passesLesson(score.comprehensionCorrect, steps.count { it is LessonStep.Comprehension })
                        if (!requirePass || options.unlockLessons || passed) {
                            LessonAction(stringResource(nextLabel), enabled = true, colors = colors, onClick = next)
                        } else {
                            LessonText(stringResource(Res.string.learn_pass_to_unlock), colors.secondary, 15)
                        }
                    }
                }
            }
        }
        if (hasActionBar) {
            Box(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 28.dp)) {
                if (task == null) {
                    LessonAction(continueLabel, !working, colors, onClick = ::advance)
                } else {
                    LessonAction(
                        stringResource(Res.string.learn_dialogue_check),
                        enabled = !working && task.answered(answer),
                        colors = colors,
                    ) {
                        val selected = answer ?: if (task.dictation) "" else return@LessonAction
                        val correct = task.isCorrect(selected)
                        if (task.dictation) focusManager.clearFocus()
                        persist {
                            val marked = practice.copy(
                                answers = practice.answers + ("r$stepIndex" to if (correct) "1" else "0"),
                                checked = true,
                            )
                            savePractice(marked)
                            checkAnimation++
                            practice = marked
                            effects.start(correct, options)
                            if (correct && options.sound) task.audioTurnId?.let(::playTurn)
                        }
                    }
                }
            }
        }
        AnimatedVisibility(
            visible = checked != null,
            modifier = Modifier.onSizeChanged { feedbackHeight = it.height },
            enter = if (motion) slideInVertically(tween(350, easing = lessonEasing)) { it } else EnterTransition.None,
            exit = ExitTransition.None,
        ) {
            if (checked != null) {
                LessonFeedbackSheet(task, answer ?: "".takeIf { task?.dictation == true }, checked, continueLabel, !working, colors, ::advance)
            }
        }
      }
      AssistantFab(
          Modifier.align(Alignment.BottomEnd).padding(
              end = 20.dp,
              // Above the action bar or the feedback sheet, so the button never covers them.
              bottom = if (hasActionBar) 96.dp else with(LocalDensity.current) { (if (checked != null) feedbackHeight else 0).toDp() } + 12.dp,
          ),
          context = { AssistantContext(lesson.titleFr, lesson.asMarkdown(meaningLocale), lesson.targetLanguage, threadKey = "lesson:${lesson.id}") },
      )
    }
    }
    tappedWord?.let { wordSheet(it) { tappedWord = null } }
    if (dictionaryOpen) {
        val close = { dictionaryOpen = false }
        Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().safeDrawingPadding()) { dictionary(close) }
            }
        }
    }
}

private data class InteractiveTask(
    val prompt: String,
    /** The prompt is lesson text, not an instruction of the app. */
    val lessonPrompt: Boolean = false,
    val line: String? = null,
    val audioTurnId: String? = null,
    val hint: String? = null,
    val wordDiff: ((String) -> List<DictationWord>)? = null,
    val dictationLanguage: LanguageSpec? = null,
    val inputDirection: TextDirection = TextDirection.Content,
    val choices: List<Pair<String, String>> = emptyList(),
    val tokens: List<String> = emptyList(),
    val correctAnswer: String,
    val answered: (String?) -> Boolean,
    val isCorrect: (String) -> Boolean,
    val explanation: (String) -> List<String>,
) {
    val dictation: Boolean get() = wordDiff != null
}

@Composable
private fun interactiveTask(
    step: LessonStep,
    lesson: DialoguePreviewLesson,
    questions: List<DialogueQuestion>,
    locale: String,
    typing: DictationOptions,
): InteractiveTask? = when (step) {
    is LessonStep.Exercise -> when (val exercise = step.spec) {
        is LessonExercise.MeaningChoice -> choiceTask(
            stringResource(Res.string.learn_lesson_meaning_prompt),
            exercise.french, exercise.turnId, exercise.options, exercise.correct, exercise.why,
        )
        is LessonExercise.FillBlank -> choiceTask(
            stringResource(Res.string.learn_lesson_fill_prompt),
            exercise.template, exercise.turnId, exercise.options, exercise.correct, exercise.why,
        )
        is LessonExercise.BuildSentence -> {
            val turn = lesson.turns.first { it.id == exercise.turnId }
            InteractiveTask(
                prompt = stringResource(Res.string.learn_lesson_build_prompt),
                audioTurnId = turn.id,
                hint = meaningText(turn.persian, turn.persianI18n, locale),
                tokens = exercise.tokens,
                correctAnswer = exercise.sentence,
                answered = { chosenIndices(it, exercise.tokens.size).isNotEmpty() },
                isCorrect = { value ->
                    chosenIndices(value, exercise.tokens.size).joinToString(" ") { exercise.tokens[it] } == exercise.sentence
                },
                explanation = { exercise.why },
            )
        }
        is LessonExercise.Dictation -> {
            val language = requireNotNull(Languages.byCode(lesson.targetLanguage))
            InteractiveTask(
                prompt = stringResource(Res.string.learn_lesson_dictation_prompt),
                audioTurnId = exercise.turnId,
                wordDiff = { dictationDiff(it, exercise.sentence, language, typing.strictAccents, typing.strictCase, typing.strictCommas) },
                dictationLanguage = language,
                inputDirection = if (language.direction == TextDir.RTL) TextDirection.Rtl else TextDirection.Ltr,
                correctAnswer = exercise.sentence,
                // Never a dead end: an empty answer shows the sentence and the lesson goes on.
                answered = { true },
                isCorrect = { dictationCorrect(it, exercise.sentence, language, typing.strictAccents, typing.strictCase, typing.strictCommas) },
                explanation = { exercise.why },
            )
        }
    }
    is LessonStep.Comprehension -> {
        val question = questions[step.index]
        val reorder = question.reorder
        if (reorder != null) {
            val turn = lesson.turns.firstOrNull { reorder.sentence in it.french }
            val meaning = turn?.let { meaningText(it.persian, it.persianI18n, locale) }.orEmpty()
            InteractiveTask(
                prompt = questionPrompt(lesson.targetLanguage, reorder.prompt, locale),
                lessonPrompt = !reorder.prompt[lesson.targetLanguage].isNullOrBlank(),
                audioTurnId = turn?.id,
                tokens = reorder.tokens,
                correctAnswer = reorder.sentence,
                answered = question::answered,
                isCorrect = question::isCorrect,
                explanation = { listOf(reorder.sentence, meaning) },
            )
        } else question.correctChoice()?.let { correct ->
            val exercise = question.choice
            val cloze = BLANK_MARK in exercise.stimulus
            val filled = exercise.stimulus.replace(BLANK_MARK, correct.value)
            val turn = lesson.turns.firstOrNull { filled in it.french }
            InteractiveTask(
                prompt = questionPrompt(lesson.targetLanguage, exercise.prompt, locale),
                lessonPrompt = !exercise.prompt[lesson.targetLanguage].isNullOrBlank(),
                line = exercise.stimulus.takeIf { cloze },
                audioTurnId = turn?.id?.takeUnless { cloze },
                choices = exercise.options.lessonChoiceOrder(question.id).map { it.key to it.value },
                correctAnswer = correct.value,
                answered = question::answered,
                isCorrect = question::isCorrect,
                explanation = { listOf(filled, exercise.evaluate(it, locale)?.feedback.orEmpty()) },
            )
        }
    }
    is LessonStep.Dialogue, is LessonStep.RepeatSentence, LessonStep.Summary -> null
}

private fun choiceTask(
    prompt: String,
    line: String,
    turnId: String,
    options: List<String>,
    correct: Int,
    why: List<String>,
) = InteractiveTask(
    prompt = prompt,
    line = line,
    audioTurnId = turnId,
    choices = options.mapIndexed { index, text -> index.toString() to text },
    correctAnswer = options[correct],
    answered = { it?.toIntOrNull()?.let { index -> index in options.indices } == true },
    isCorrect = { it == correct.toString() },
    explanation = { why },
)

private fun chosenIndices(answer: String?, tokenCount: Int): List<Int> =
    answer?.split(',').orEmpty().mapNotNull { it.toIntOrNull()?.takeIf { index -> index in 0 until tokenCount } }.distinct()

internal data class InteractiveLessonColors(
    val page: Color,
    val card: Color,
    val ink: Color,
    val secondary: Color,
    val muted: Color,
    val border: Color,
    val blueTint: Color,
    val blueInk: Color,
    val speakerOrange: Color,
    val disabled: Color,
    val greenTint: Color,
    val greenInk: Color,
    val orangeTint: Color,
    val orangeInk: Color,
    val redTint: Color,
)

@Composable
internal fun interactiveLessonColors(): InteractiveLessonColors {
    val theme = MaterialTheme.colorScheme
    val dark = theme.surface.luminance() < .5f
    return if (dark) {
        InteractiveLessonColors(
            page = theme.surface, card = theme.surfaceContainer, ink = theme.onSurface,
            secondary = theme.onSurfaceVariant, muted = theme.onSurfaceVariant,
            border = theme.outlineVariant, blueTint = Color(0xFF202F53), blueInk = Color(0xFFABC5FF),
            speakerOrange = Color(0xFFFFB483), disabled = Color(0xFF46536E),
            greenTint = Color(0xFF193E30), greenInk = Color(0xFF9EE4C2),
            orangeTint = Color(0xFF452B1A), orangeInk = Color(0xFFFFBE89),
            redTint = Color(0xFF48252A),
        )
    } else {
        InteractiveLessonColors(
            page = Color(0xFFF7F8FC), card = Color.White, ink = Color(0xFF1B2340),
            secondary = Color(0xFF5A6280), muted = Color(0xFF6D748C),
            border = Color(0xFFDDE2EE), blueTint = Color(0xFFEAF0FF), blueInk = lessonBlue,
            speakerOrange = Color(0xFFC2410C), disabled = Color(0xFFB8C2DA),
            greenTint = Color(0xFFE3F7EE), greenInk = Color(0xFF137A4F),
            orangeTint = Color(0xFFFFF1E6), orangeInk = Color(0xFFB4530F),
            redTint = Color(0xFFFDECEC),
        )
    }
}

@Composable
private fun InteractiveLessonHeader(
    progress: Float,
    streak: Int,
    pop: Boolean,
    motion: Boolean,
    enabled: Boolean,
    summary: Boolean,
    colors: InteractiveLessonColors,
    close: () -> Unit,
    openDictionary: () -> Unit,
    openLessonText: () -> Unit,
    openResources: () -> Unit,
) {
    val shownProgress = if (motion) {
        val animated by animateFloatAsState(progress, tween(500, easing = lessonEasing), label = "lesson progress")
        animated
    } else progress
    val scale = lessonPopScale(motion && pop, 1.2f)
    Row(
        Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 16.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = close, enabled = enabled, modifier = Modifier.size(44.dp)) {
            Icon(Icons.Default.Close, stringResource(Res.string.learn_lesson_close), tint = colors.muted)
        }
        if (!summary) {
            val track = RoundedCornerShape(6.dp)
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Box(Modifier.weight(1f).height(12.dp).progressSemantics(progress).clip(track).background(colors.border)) {
                    Box(Modifier.fillMaxWidth(shownProgress).fillMaxHeight().background(lessonBlue, track))
                }
            }
        } else Spacer(Modifier.weight(1f))
        if (!summary) {
        Row(
            Modifier.height(36.dp).width(64.dp).graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
                .background(colors.orangeTint, RoundedCornerShape(16.dp)).padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Default.LocalFireDepartment, stringResource(Res.string.learn_lesson_streak),
                Modifier.size(19.dp), tint = lessonStreak,
            )
            Text(formatReaderNumber(streak), color = colors.orangeInk, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
        }
        }
        if (!summary) {
        IconButton(onClick = openLessonText, enabled = enabled, modifier = Modifier.size(44.dp).tourTarget(TourTarget.LESSON_TEXT)) {
            Icon(Icons.AutoMirrored.Outlined.Article, stringResource(Res.string.learn_full_lesson_text), Modifier.size(24.dp), tint = colors.muted)
        }
        IconButton(onClick = openResources, enabled = enabled, modifier = Modifier.size(44.dp)) {
            Icon(Icons.Outlined.FolderOpen, stringResource(Res.string.learn_resources_tile_title), Modifier.size(24.dp), tint = colors.muted)
        }
        IconButton(onClick = openDictionary, modifier = Modifier.size(44.dp)) {
            Icon(Icons.Outlined.Translate, stringResource(Res.string.learn_lesson_open_dictionary), Modifier.size(24.dp), tint = colors.muted)
        }
        }
    }
    if (summary) HorizontalDivider(color = colors.border.copy(alpha = 0.72f), thickness = 1.dp)
}

@Composable
private fun lessonPopScale(pop: Boolean, peak: Float): Float {
    if (!pop) return 1f
    val scale = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        scale.animateTo(peak, spring(dampingRatio = .65f, stiffness = 650f))
        scale.animateTo(1f, spring(dampingRatio = .65f, stiffness = 420f))
    }
    return scale.value
}

@Composable
private fun LessonDialogue(
    lesson: DialoguePreviewLesson,
    step: LessonStep.Dialogue,
    locale: String,
    motion: Boolean,
    colors: InteractiveLessonColors,
    active: Boolean,
    play: (String) -> Unit,
    visibleTo: Int = step.to,
) {
    val scroll = rememberScrollState()
    LaunchedEffect(step, motion, visibleTo) {
        if (step.from > 0 || visibleTo > 1) {
            // Follow the end: the new line and the cover are measured after this effect starts.
            snapshotFlow { scroll.maxValue }.filter { it != Int.MAX_VALUE }.collectLatest { bottom ->
                if (motion) scroll.animateScrollTo(bottom, tween(300)) else scroll.scrollTo(bottom)
            }
        }
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(scroll).padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = assistantFabClearance),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            LessonText(stringResource(Res.string.learn_lesson_listen), colors.secondary, 14, FontWeight.SemiBold)
            LessonText(lesson.titleFr, colors.secondary, 14, FontWeight.SemiBold, tapWords = true)
        }
        if (step.from == 0) {
            LessonScene(lesson.cover, motion)
        }
        for (index in 0 until visibleTo) {
            val turn = lesson.turns[index]
            val reply = turn.speaker != lesson.turns.first().speaker
            val offset = if (reply == (LocalLayoutDirection.current == LayoutDirection.Ltr)) 40.dp else (-40).dp
            val animate = motion && index >= step.from
            val entrance = if (animate) {
                val amount = remember { Animatable(0f) }
                LaunchedEffect(Unit) {
                    // The line is added when its audio is about to start, so it enters right away.
                    if (index == step.from) delay(200L)
                    amount.animateTo(1f, tween(750, easing = lessonEasing))
                }
                amount.value
            } else 1f
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val bubbleWidth = maxWidth * .8f
                Column(
                    Modifier.align(if (reply) Alignment.CenterEnd else Alignment.CenterStart)
                        .graphicsLayer {
                            alpha = (entrance * 1.6f).coerceAtMost(1f)
                            translationX = offset.toPx() * .6f * (1f - entrance)
                            translationY = 28.dp.toPx() * (1f - entrance)
                            scaleX = .9f + .1f * entrance
                            scaleY = scaleX
                            transformOrigin = TransformOrigin(if (reply) 1f else 0f, 1f)
                        },
                    horizontalAlignment = if (reply) Alignment.End else Alignment.Start,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    LessonText(
                        turn.speaker, if (reply) colors.blueInk else colors.speakerOrange, 12, FontWeight.Bold,
                    )
                    LessonAudioLine(
                        turn.french, colors, Modifier.widthIn(max = bubbleWidth),
                        background = if (reply && colors.card == Color.White) Color(0xFFDCE7FF)
                        else if (reply) colors.blueTint else colors.card,
                        onPlay = if (active) ({ play(turn.id) }) else null,
                    )
                    LessonText(
                        meaningText(turn.persian, turn.persianI18n, locale), colors.muted, 13,
                        modifier = Modifier.widthIn(max = bubbleWidth),
                    )
                }
            }
            turn.image?.let { LessonScene(it, animate) }
        }
    }
}

@Composable
private fun LessonRepeatSentence(
    turn: DialogueTurn,
    language: LanguageSpec,
    locale: String,
    showControls: Boolean,
    enabled: Boolean,
    motion: Boolean,
    colors: InteractiveLessonColors,
    playOriginal: () -> Unit,
    stopOriginal: () -> Unit,
    skip: () -> Unit,
    onResult: (Boolean) -> Unit,
    good: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val recorder = remember(language, turn) { createSpeechRecognizer() }
    val controller = remember(recorder) { ShadowingController(scope, recorder, {}) }
    val phase by controller.phase.collectAsState()
    var requesting by remember(controller) { mutableStateOf(false) }
    var permissionDenied by remember(controller) { mutableStateOf(false) }
    var startFailed by remember(controller) { mutableStateOf(false) }
    DisposableEffect(controller, showControls) {
        if (showControls) controller.target(language, textId = null, sentence = turn.french)
        onDispose { controller.cancel() }
    }

    fun startRecording() {
        stopOriginal()
        startFailed = !controller.listen()
    }
    val permission = rememberVoiceRecordingPermission { granted ->
        if (requesting) {
            requesting = false
            if (showControls && enabled) {
                if (granted) startRecording() else permissionDenied = true
            }
        }
    }

    val recording = phase == ShadowPhase.Recording
    val saving = phase == ShadowPhase.Saving
    val result = phase as? ShadowPhase.Result
    val recorded = result != null
    LaunchedEffect(result) { result?.let { onResult(it.alignment.passes()) } }
    val notHeard = (phase as? ShadowPhase.Error)?.notHeard == true
    val unavailable = startFailed || (phase is ShadowPhase.Error && !notHeard)
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = assistantFabClearance),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.weight(1f, fill = true))
        LessonText(stringResource(Res.string.learn_lesson_repeat_prompt), colors.ink, 20, FontWeight.ExtraBold, Modifier.fillMaxWidth())
        LessonAudioLine(
            turn.french, colors, Modifier.fillMaxWidth(), framed = true, tapWords = !recording && !saving,
            onPlay = playOriginal.takeIf { showControls && enabled && !requesting && !recording && !saving && !recorded },
        )
        LessonText(meaningText(turn.persian, turn.persianI18n, locale), colors.secondary, 15, modifier = Modifier.fillMaxWidth())
        if (showControls && (unavailable || permissionDenied)) {
            LessonText(
                stringResource(
                    if (unavailable) Res.string.learn_lesson_repeat_unavailable
                    else Res.string.learn_lesson_repeat_permission,
                ),
                colors.secondary, 15,
            )
            LessonAction(stringResource(Res.string.learn_lesson_repeat_skip), enabled, colors, onClick = skip)
        } else if (showControls) {
            val label = stringResource(when {
                recording -> Res.string.learn_lesson_repeat_stop
                saving -> Res.string.learn_lesson_repeat_saving
                recorded -> Res.string.learn_lesson_repeat_compare
                else -> Res.string.learn_lesson_repeat_record
            })
            Box(Modifier.size(128.dp), contentAlignment = Alignment.Center) {
                if (recording && motion) {
                    val pulse by rememberInfiniteTransition(label = "recording pulse").animateFloat(
                        initialValue = 0f, targetValue = 1f,
                        animationSpec = infiniteRepeatable(tween(850), RepeatMode.Reverse),
                        label = "recording ring",
                    )
                    Box(
                        Modifier.size(118.dp).graphicsLayer {
                            scaleX = 0.94f + 0.12f * pulse
                            scaleY = scaleX
                            alpha = 0.5f - 0.35f * pulse
                        }.border(4.dp, lessonRed, CircleShape),
                    )
                }
                IconButton(
                    onClick = {
                        when {
                            recording -> controller.finishRecording()
                            permission.granted -> startRecording()
                            else -> {
                                stopOriginal()
                                requesting = true
                                try {
                                    permission.request()
                                } catch (_: Exception) {
                                    requesting = false
                                    startFailed = true
                                }
                            }
                        }
                    },
                    enabled = enabled && !requesting && !saving && !recorded,
                    modifier = Modifier.size(104.dp).background(if (recording) lessonRed else lessonBlue, CircleShape),
                ) {
                    Icon(
                        if (recording) Icons.Default.Stop else Icons.Default.Mic,
                        label, Modifier.size(38.dp), tint = Color.White,
                    )
                }
            }
            LessonText(label, colors.secondary, 15)
            if (!recording && !saving) {
                TextButton(onClick = skip, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), colors = ButtonDefaults.textButtonColors(contentColor = colors.blueInk)) {
                    Text(stringResource(Res.string.learn_lesson_cant_speak))
                }
            }
            if (notHeard) LessonText(stringResource(Res.string.shadowing_not_heard), colors.secondary, 15)
            if (result != null) {
                val ok = result.alignment.passes()
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ShadowingAlignment(result.alignment)
                        LessonText(
                            stringResource(Res.string.shadowing_score, result.alignment.matched, result.alignment.total),
                            if (ok) lessonGreen else lessonRed, 16, FontWeight.Bold,
                        )
                        LessonText(stringResource(Res.string.learn_lesson_repeat_heard, result.heard), colors.secondary, 15)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { controller.replayMine(); stopOriginal() },
                        enabled = enabled && controller.hasRecording,
                        modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                    ) { Text(stringResource(Res.string.learn_lesson_repeat_mine)) }
                    OutlinedButton(
                        onClick = { controller.stopReplay(); playOriginal() },
                        enabled = enabled,
                        modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                    ) { Text(stringResource(Res.string.learn_lesson_repeat_original)) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { stopOriginal(); controller.cancel() },
                        enabled = enabled,
                        modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                    ) { Text(stringResource(Res.string.learn_lesson_repeat_again)) }
                    Button(
                        onClick = if (ok) good else skip,
                        enabled = enabled,
                        modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = if (ok) lessonGreen else lessonBlue, contentColor = Color.White),
                    ) { Text(stringResource(if (ok) Res.string.learn_lesson_repeat_continue else Res.string.learn_lesson_repeat_anyway)) }
                }
            }
        }
        Spacer(Modifier.weight(1f, fill = true))
    }
}

@Composable
private fun LessonAudioLine(
    text: String,
    colors: InteractiveLessonColors,
    modifier: Modifier = Modifier,
    background: Color = colors.card,
    framed: Boolean = false,
    tapWords: Boolean = true,
    onPlay: (() -> Unit)?,
) {
    val shape = RoundedCornerShape(18.dp)
    val direction = if (isRtlText(text)) LayoutDirection.Rtl else LayoutDirection.Ltr
    CompositionLocalProvider(LocalLayoutDirection provides direction) {
        Row(
            modifier.clip(shape).background(if (framed) background else colors.ink.copy(alpha = .08f))
                .padding(bottom = if (framed) 0.dp else 2.dp)
                .background(background, shape)
                .then(if (framed) Modifier.border(2.dp, colors.border, shape) else Modifier)
                .heightIn(min = 48.dp)
                .padding(start = if (onPlay == null) 14.dp else 4.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onPlay != null) LessonSpeaker(colors, onPlay)
            LessonText(
                text, colors.ink, if (framed) 20 else 17,
                modifier = Modifier.weight(1f, fill = false), tapWords = tapWords,
            )
        }
    }
}

@Composable
private fun LessonSpeaker(colors: InteractiveLessonColors, play: () -> Unit) {
    IconButton(onClick = play, modifier = Modifier.size(56.dp)) {
        Icon(
            Icons.AutoMirrored.Filled.VolumeUp,
            stringResource(Res.string.learn_lesson_play_line),
            Modifier.size(24.dp), tint = colors.blueInk,
        )
    }
}

/** The word at [index] of [text], in its lesson [sentence]; null for a word the sentence does not have (a learner's typo). */
internal fun lessonWordSelection(text: String, index: Int, language: LanguageSpec, sentence: String = text): ReaderSelection? {
    if (index !in 0..text.length) return null
    val word = wordAt(text, index, language) ?: return null
    val start = if (sentence == text) word.start
    else tokenize(sentence, language).firstOrNull { it.text == word.text }?.start ?: return null
    return ReaderSelection(word.text, sentence, start until start + word.text.length, true)
}

/** A tapped word opens the dictionary; [text] may start at [offset] inside the shown text. */
@Composable
private fun Modifier.lessonWordTap(
    text: String, layout: State<TextLayoutResult?>, offset: Int = 0, sentence: String = text,
): Modifier {
    val tap = LocalLessonWordTap.current ?: return this
    return pointerInput(tap, text, offset, sentence) {
        detectTapGestures { position ->
            val shown = layout.value ?: return@detectTapGestures
            val line = shown.getLineForVerticalPosition(position.y)
            // The empty space beside a line belongs to no word.
            if (position.x !in shown.getLineLeft(line)..shown.getLineRight(line)) return@detectTapGestures
            lessonWordSelection(text, shown.getOffsetForPosition(position) - offset, tap.language, sentence)?.let(tap.open)
        }
    }
}

@Composable
private fun LessonText(
    text: String,
    color: Color,
    size: Int,
    weight: FontWeight = FontWeight.Normal,
    modifier: Modifier = Modifier,
    tapWords: Boolean = false,
) {
    val rtl = isRtlText(text)
    val layout = remember(text) { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        if (rtl) isolateLtrRuns(text) else text,
        // Lookup is for the lesson's language; right-to-left text here is a meaning, not lesson text.
        modifier = if (tapWords && !rtl) modifier.lessonWordTap(text, layout) else modifier,
        onTextLayout = { layout.value = it },
        color = color,
        fontSize = size.sp,
        lineHeight = (size * 1.45f).sp,
        fontWeight = weight,
        style = contentStyle(text).copy(textDirection = if (rtl) TextDirection.Rtl else TextDirection.Ltr),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LessonTaskContent(
    task: InteractiveTask,
    answer: String?,
    checked: Boolean?,
    animateCheck: Boolean,
    enabled: Boolean,
    colors: InteractiveLessonColors,
    typing: DictationOptions,
    select: (String?) -> Unit,
    playTurn: ((String) -> Unit)?,
) {
    val pop = lessonPopScale(animateCheck && checked == true, 1.08f)
    val shake = if (animateCheck && checked == false) {
        val offset = remember { Animatable(0f) }
        LaunchedEffect(Unit) {
            offset.animateTo(0f, keyframes {
                durationMillis = 400
                -8f at 80
                8f at 160
                -8f at 240
                8f at 320
            })
        }
        offset.value
    } else 0f
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = assistantFabClearance),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        val onPlay = task.audioTurnId?.let { id -> playTurn?.let { play -> { play(id) } } }
        CompositionLocalProvider(LocalLayoutDirection provides if (isRtlText(task.prompt)) LayoutDirection.Rtl else LayoutDirection.Ltr) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LessonText(task.prompt, colors.ink, 20, FontWeight.ExtraBold, Modifier.weight(1f), tapWords = task.lessonPrompt)
                if (task.line == null && onPlay != null) LessonSpeaker(colors, onPlay)
            }
        }
        task.line?.let { line ->
            LessonAudioLine(
                line, colors, Modifier.fillMaxWidth(), framed = true,
                onPlay = onPlay,
            )
        }
        task.hint?.let { LessonText(it, colors.secondary, 16, modifier = Modifier.fillMaxWidth()) }
        if (task.dictation) {
            TypewriterField(
                value = answer.orEmpty(),
                onValueChange = { select(it.takeUnless(String::isBlank)) },
                sentence = task.correctAnswer,
                language = requireNotNull(task.dictationLanguage),
                direction = task.inputDirection,
                enabled = enabled && checked == null,
                options = typing,
            )
        } else if (task.tokens.isNotEmpty()) {
            LessonTiles(task.tokens, task.correctAnswer, answer, checked, pop, shake, enabled, colors, select)
        } else {
            FlowRow(
                Modifier.fillMaxWidth().selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                task.choices.forEach { (id, value) ->
                    val selected = answer == id
                    val right = checked != null && task.isCorrect(id)
                    val wrong = checked == false && selected
                    val stroke = when {
                        right -> lessonGreen
                        wrong -> lessonRed
                        selected -> lessonBlue
                        else -> colors.border
                    }
                    val background = when {
                        right -> colors.greenTint
                        wrong -> colors.redTint
                        selected -> colors.blueTint
                        else -> colors.card
                    }
                    val shape = RoundedCornerShape(16.dp)
                    Box(
                        Modifier.fillMaxWidth().heightIn(min = 60.dp).graphicsLayer {
                            if (right) {
                                scaleX = pop
                                scaleY = pop
                            }
                            if (wrong) translationX = shake.dp.toPx()
                        }.clip(shape).background(stroke)
                            .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = { select(id) })
                            .padding(start = 2.dp, end = 2.dp, top = 2.dp, bottom = 4.dp)
                            .background(background, RoundedCornerShape(14.dp)).padding(horizontal = 16.dp, vertical = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        // Before the check a tap picks the option; afterwards its words can be looked up.
                        LessonText(value, colors.ink, 18, tapWords = checked != null)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LessonTiles(
    tokens: List<String>,
    sentence: String,
    answer: String?,
    checked: Boolean?,
    pop: Float,
    shake: Float,
    enabled: Boolean,
    colors: InteractiveLessonColors,
    select: (String?) -> Unit,
) {
    val placed = chosenIndices(answer, tokens.size)
    val border = when (checked) {
        true -> lessonGreen
        false -> lessonRed
        null -> colors.border
    }
    fun place(indices: List<Int>) = select(indices.takeIf { it.isNotEmpty() }?.joinToString(","))
    val direction = if (isRtlText(sentence)) LayoutDirection.Rtl else LayoutDirection.Ltr
    CompositionLocalProvider(LocalLayoutDirection provides direction) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(
                Modifier.fillMaxWidth().graphicsLayer {
                    scaleX = pop
                    scaleY = pop
                    translationX = shake.dp.toPx()
                },
            ) {
                FlowRow(
                    Modifier.fillMaxWidth().heightIn(min = 62.dp).padding(bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    placed.forEach { index ->
                        LessonTile(tokens[index], border, colors, enabled = enabled, onClick = { place(placed - index) })
                    }
                }
                HorizontalDivider(thickness = 2.dp, color = border)
            }
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                tokens.forEachIndexed { index, token ->
                    val used = index in placed
                    LessonTile(token, colors.border, colors, enabled && !used, used) { place(placed + index) }
                }
            }
        }
    }
}

@Composable
private fun LessonTile(
    token: String,
    border: Color,
    colors: InteractiveLessonColors,
    enabled: Boolean,
    used: Boolean = false,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        Modifier.alpha(if (used) .25f else 1f).clip(shape).background(colors.card).border(2.dp, border, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp).widthIn(min = 44.dp).padding(horizontal = 16.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        LessonText(token, colors.ink, 18)
    }
}

@Composable
private fun LessonAction(
    label: String,
    enabled: Boolean,
    colors: InteractiveLessonColors,
    background: Color = lessonBlue,
    foreground: Color = Color.White,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    val edge = if (enabled && background == lessonBlue) lessonBlueEdge else colors.disabled
    val hasEdge = background == lessonBlue
    Box(
        Modifier.fillMaxWidth().clip(shape).background(edge)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(bottom = if (hasEdge) 4.dp else 0.dp)
            .background(if (enabled) background else colors.disabled, shape).heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        LessonText(label, if (enabled) foreground else colors.ink, 18, FontWeight.ExtraBold)
    }
}

@Composable
private fun LessonFeedbackSheet(
    task: InteractiveTask?,
    answer: String?,
    correct: Boolean,
    continueLabel: String,
    enabled: Boolean,
    colors: InteractiveLessonColors,
    next: () -> Unit,
) {
    val ink = if (correct) colors.greenInk else colors.orangeInk
    val background = if (correct) colors.greenTint else colors.orangeTint
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
            .background(background).padding(start = 18.dp, end = 18.dp, top = 20.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(
            Modifier.heightIn(max = 180.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            LessonText(
                stringResource(if (correct) Res.string.learn_lesson_well_done else if (task?.dictation == true && wordsMatchRate(task.wordDiff?.invoke(answer.orEmpty()).orEmpty()) < .5f) Res.string.learn_lesson_not_quite else Res.string.learn_lesson_almost),
                ink, 20, FontWeight.ExtraBold,
            )
            if (!correct && task != null && answer != null && task.correctAnswer.isNotBlank()) {
                val words = remember(task.correctAnswer, answer) { task.wordDiff?.invoke(answer) }
                if (words == null) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        val shown = stringResource(Res.string.learn_lesson_correct_answer, task.correctAnswer)
                        val layout = remember(shown) { mutableStateOf<TextLayoutResult?>(null) }
                        Text(
                            shown, onTextLayout = { layout.value = it },
                            modifier = Modifier.fillMaxWidth().then(
                                if (isRtlText(task.correctAnswer)) Modifier
                                else Modifier.lessonWordTap(task.correctAnswer, layout, shown.indexOf(task.correctAnswer)),
                            ), color = ink, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                            style = contentStyle(task.correctAnswer).copy(textDirection = TextDirection.Ltr),
                        )
                    }
                } else {
                    LessonText(stringResource(Res.string.learn_lesson_correct_answer_heading), ink, 15, FontWeight.Bold)
                    val correction = buildAnnotatedString {
                        words.forEachIndexed { index, word ->
                            if (index > 0) append(' ')
                            if (word.matches) {
                                append(requireNotNull(word.expected))
                            } else {
                                word.entered?.let {
                                    withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { append(it) }
                                }
                                if (word.entered != null && word.expected != null) append(' ')
                                word.expected?.let {
                                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, textDecoration = TextDecoration.Underline)) {
                                        append(it)
                                    }
                                }
                            }
                        }
                    }
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        val layout = remember(correction) { mutableStateOf<TextLayoutResult?>(null) }
                        Text(
                            correction, onTextLayout = { layout.value = it },
                            modifier = Modifier.fillMaxWidth().lessonWordTap(correction.text, layout, sentence = task.correctAnswer), color = ink, fontSize = 15.sp, lineHeight = 22.sp,
                            style = contentStyle(task.correctAnswer).copy(textDirection = TextDirection.Ltr),
                        )
                    }
                }
            }
            if (task == null) {
                LessonText(stringResource(Res.string.learn_lesson_repeat_feedback), ink, 15)
            } else if (answer != null) {
                task.explanation(answer).forEach { line ->
                    if (line.isNotBlank() && (correct || line != task.correctAnswer)) {
                        LessonText(line, ink, 15, modifier = Modifier.fillMaxWidth(), tapWords = true)
                    }
                }
            }
        }
        LessonAction(continueLabel, enabled, colors, ink, background, next)
    }
}

@Composable
private fun LessonScene(
    cover: String?,
    motion: Boolean,
    maxHeight: androidx.compose.ui.unit.Dp = 200.dp,
    badge: (@Composable BoxScope.() -> Unit)? = null,
) {
    val entrance = remember(cover, motion) { Animatable(if (motion) 0f else 1f) }
    LaunchedEffect(entrance) {
        if (motion) entrance.animateTo(1f, tween(500, easing = lessonEasing))
    }
    LessonCoverImage(
        cover,
        // Cut only from the bottom, never through the faces, and low enough that two lines fit without scrolling it away.
        Modifier.fillMaxWidth().heightIn(max = if (LocalDesktopLayout.current) 250.dp else maxHeight).graphicsLayer {
            alpha = entrance.value
            scaleX = .96f + .04f * entrance.value
            scaleY = scaleX
        }.clip(RoundedCornerShape(20.dp)),
        showPlaceholder = false,
        overlay = badge,
        contentScale = ContentScale.FillWidth,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InteractiveLessonSummary(
    cover: String?,
    score: LessonScore,
    reviewWords: List<String>,
    colors: InteractiveLessonColors,
    motion: Boolean,
    weakTopics: List<WeakTopic>,
    language: String,
    onPractice: (String) -> Unit,
    openNote: ((String) -> Unit)?,
    enabled: Boolean,
    restart: () -> Unit,
    retryFinish: (() -> Unit)?,
    onRetell: () -> Unit,
    onDictation: () -> Unit,
    onResources: () -> Unit,
    content: @Composable () -> Unit,
) {
    val title = stringResource(Res.string.learn_lesson_finished)
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = assistantFabClearance),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        LessonScene(cover, motion, maxHeight = 180.dp) {
            Icon(
                Icons.Default.CheckCircle, null,
                Modifier.align(Alignment.TopEnd).padding(10.dp).size(40.dp)
                    .background(colors.card, CircleShape).padding(3.dp),
                tint = lessonGreen,
            )
        }
        LessonText(title, colors.ink, 28, FontWeight.ExtraBold)
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            LessonStat(
                stringResource(Res.string.learn_lesson_correct_count, formatReaderNumber(score.correct), formatReaderNumber(score.total)),
                stringResource(Res.string.learn_lesson_correct_answers),
                colors.blueTint, colors.blueInk, Modifier.weight(1f).fillMaxHeight(),
            )
            LessonStat(
                stringResource(Res.string.learn_lesson_points_gained, formatReaderNumber(score.points)),
                stringResource(Res.string.learn_lesson_points),
                colors.blueTint, colors.blueInk, Modifier.weight(1f).fillMaxHeight(),
            )
        }
        if (reviewWords.isNotEmpty()) {
            LessonText(stringResource(Res.string.learn_lesson_review_words, ""), colors.secondary, 15)
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    reviewWords.forEach { word -> Text(word, color = colors.blueInk, modifier = Modifier.background(colors.blueTint, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 6.dp)) }
                }
            }
        }
        weakTopics.forEach { WeakTopicCard(it, language, colors, onPractice, openNote) }
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = restart, enabled = enabled, modifier = Modifier.weight(1f).heightIn(min = 56.dp).fillMaxHeight()) { Text(stringResource(Res.string.learn_lesson_restart)) }
            Box(Modifier.weight(1f).heightIn(min = 56.dp), contentAlignment = Alignment.Center) { content() }
        }
        if (retryFinish != null) {
            LessonText(stringResource(Res.string.error_save), colors.secondary, 15)
            LessonAction(stringResource(Res.string.learn_dialogue_retry), enabled = true, colors = colors, onClick = retryFinish)
        }
        if (enabled) {
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SummaryTile(stringResource(Res.string.learn_retell_tile_title), stringResource(Res.string.learn_retell_tile_subtitle), Icons.Default.Mic, colors, onRetell, Modifier.weight(1f).fillMaxHeight())
                SummaryTile(stringResource(Res.string.learn_resources_tile_title), stringResource(Res.string.learn_resources_tile_subtitle), Icons.AutoMirrored.Outlined.Article, colors, onResources, Modifier.weight(1f).fillMaxHeight())
            }
            DictationTile(colors, onDictation)
        }
    }
}

@Composable
internal fun SummaryTile(title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector, colors: InteractiveLessonColors, onClick: () -> Unit, modifier: Modifier) {
    Column(modifier.heightIn(min = 116.dp).clip(RoundedCornerShape(18.dp)).background(colors.card).border(1.dp, colors.border, RoundedCornerShape(18.dp)).clickable(onClick = onClick).padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
            Icon(icon, null, tint = colors.blueInk)
            Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = colors.muted)
        }
        Text(title, color = colors.ink, fontWeight = FontWeight.Bold, maxLines = 2, style = MaterialTheme.typography.titleSmall)
        Text(subtitle, color = colors.muted, fontSize = 12.sp)
    }
}

@Composable
private fun LessonStat(value: String, label: String, background: Color, ink: Color, modifier: Modifier) {
    Column(
        modifier.background(background, RoundedCornerShape(16.dp)).padding(horizontal = 10.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        LessonText(value, ink, 24, FontWeight.ExtraBold)
        LessonText(label, ink, 13)
    }
}

@Composable
private fun WeakTopicCard(
    topic: WeakTopic,
    language: String,
    colors: InteractiveLessonColors,
    onPractice: (String) -> Unit,
    openNote: ((String) -> Unit)?,
) {
    val title by produceState(topic.noteId, language, topic.noteId) {
        value = try {
            LanguageDataPacks.load(language)?.grammar.orEmpty().firstOrNull { it.id == topic.noteId }?.titleLearning ?: topic.noteId
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            topic.noteId
        }
    }
    Column(
        Modifier.fillMaxWidth().background(colors.card, RoundedCornerShape(16.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LessonText(title, colors.ink, 17, FontWeight.Bold)
        LessonText(stringResource(Res.string.learn_weak_topic_wrong, formatReaderNumber(topic.wrong)), lessonRed, 14)
        LessonAction(stringResource(Res.string.learn_weak_topic_practice), enabled = true, colors = colors, onClick = { onPractice(topic.noteId) })
        if (openNote != null) {
            TextButton(onClick = { openNote(topic.noteId) }) { Text(stringResource(Res.string.learn_weak_topic_note)) }
        }
    }
}

@Composable
internal fun DictationTile(colors: InteractiveLessonColors, onClick: () -> Unit) =
    SummaryTile(stringResource(Res.string.dictation_title), stringResource(Res.string.dictation_lesson_subtitle), Icons.Default.Keyboard, colors, onClick, Modifier.fillMaxWidth())
