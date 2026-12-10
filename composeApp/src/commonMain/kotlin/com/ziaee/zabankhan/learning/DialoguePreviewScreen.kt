package com.ziaee.zabankhan.learning

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.data.TextDocument
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.speech.createAudioPlayer
import com.ziaee.zabankhan.ui.EditorialCard
import com.ziaee.zabankhan.ui.EditorialIconButton
import com.ziaee.zabankhan.ui.EditorialProgressIndicator
import com.ziaee.zabankhan.ui.EditorialTopAppBar
import com.ziaee.zabankhan.ui.contentStyle
import com.ziaee.zabankhan.ui.reader.formatReaderNumber
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun DialoguePreviewScreen(
    language: String,
    meaningLocale: String,
    documents: List<TextDocument>,
    downloads: LessonDownloadsState,
    back: () -> Unit,
    openGrammar: (() -> Unit)?,
    openLevelResources: (String) -> Unit,
    bestCorrect: Map<String, Int>,
    bestRecap: Map<String, Int>,
    openRecap: (DialoguePreviewUnit) -> Unit,
    openLesson: (DialoguePreviewLesson) -> Unit,
    initialLevel: String? = null,
    openAssessment: (String) -> Unit = {},
    openMidcourse: (String) -> Unit = {},
    feedbackPrefs: LessonFeedbackPrefs,
) {
    var level by rememberSaveable(language, initialLevel) { mutableStateOf(initialLevel?.takeIf { it in learningLevels } ?: learningLevels.first()) }
    val feedback by feedbackPrefs.options.collectAsState(LessonFeedbackOptions())
    val catalog = downloads.catalogResult?.getOrNull()
    val catalogEntry = catalog?.newestFor(language, level)
    val working = (language to level) in downloads.operations
    val revision = downloads.revision
    val result = key(language, level, revision) {
        val loaded by produceState<Result<DialoguePreviewBundle>?>(null) {
            value = try {
                Result.success(loadDialogueBundle(language, level))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Result.failure(error)
            }
        }
        loaded
    }
    var levelMenuOpen by remember { mutableStateOf(false) }
    val bundle = result?.getOrNull()
    val lessonsForLanguage = bundle?.forLanguage(language).orEmpty()
    val lessons = lessonsForLanguage
    val units = bundle?.unitsFor(language, level).orEmpty()
    var selectedUnitId by rememberSaveable(language, level) { mutableStateOf<String?>(null) }
    val selectedUnit = units.firstOrNull { it.id == selectedUnitId }
    var playingLesson by remember(selectedUnit?.id) { mutableStateOf<DialoguePreviewLesson?>(null) }
    var playbackError by remember(selectedUnit?.id) { mutableStateOf<String?>(null) }
    val audioPlayer = remember { createAudioPlayer() }
    val currentLesson = playingLesson
    LaunchedEffect(currentLesson, working) {
        if (working) {
            playingLesson = null
            return@LaunchedEffect
        }
        if (currentLesson == null) return@LaunchedEffect
        try {
            for (turn in currentLesson.turns) {
                val path = withContext(Dispatchers.IO) { lessonTurnAudioPath(currentLesson, turn.id) }
                audioPlayer.play(requireNotNull(path))
            }
            if (playingLesson == currentLesson) playingLesson = null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            if (playingLesson == currentLesson) {
                playbackError = currentLesson.id
                playingLesson = null
            }
        }
    }
    val documentsByKey = documents.associateBy { it.externalKey }
    fun percent(lesson: DialoguePreviewLesson) = dialogueReadingPercent(documentsByKey[lesson.externalKey])
    fun stateOf(lesson: DialoguePreviewLesson): LessonState {
        val reading = percent(lesson)
        val correct = bestCorrect[lesson.id] ?: 0
        return LessonState(lessonScore(reading, correct, lesson.questions.size), lessonComplete(reading, correct, lesson.questions.size))
    }
    val nextAtLevel = bundle?.orderedLessons(language, level)?.let { resumeLesson(it, ::percent, ::stateOf) }
    BackHandler(enabled = selectedUnit != null) { selectedUnitId = null }
    Column(Modifier.fillMaxSize()) {
        EditorialTopAppBar(
            selectedUnit?.titleFr ?: stringResource(Res.string.learn_general_path),
            { if (selectedUnit != null) selectedUnitId = null else back() },
            titleStyle = selectedUnit?.let { MaterialTheme.typography.titleMedium.merge(contentStyle(it.titleFr)) },
            actions = {
                openGrammar?.let {
                    EditorialIconButton(it, Icons.Default.MenuBook, stringResource(Res.string.learn_grammar))
                }
                EditorialIconButton(
                    { openLevelResources(level) },
                    Icons.AutoMirrored.Filled.LibraryBooks,
                    stringResource(Res.string.learn_level_resources, level),
                )
                LessonFeedbackMenu(feedbackPrefs, feedback)
            },
        )
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(if (selectedUnit == null) 8.dp else 0.dp),
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box {
                        OutlinedButton({ levelMenuOpen = true }) {
                            Text(stringResource(Res.string.learn_select_level, level))
                        }
                        DropdownMenu(expanded = levelMenuOpen, onDismissRequest = { levelMenuOpen = false }) {
                            learningLevels.forEach { choice ->
                                DropdownMenuItem(text = { Text(choice) }, onClick = {
                                    level = choice
                                    levelMenuOpen = false
                                })
                            }
                        }
                    }
                }
            }
            if (catalogEntry != null) {
                item { LevelDownloadRow(catalogEntry, downloads, compact = true) }
            } else if (catalog != null && catalog.packs.none { it.language == language }) {
                item {
                    Text(
                        stringResource(Res.string.learn_downloads_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            when {
                result == null -> item { CircularProgressIndicator() }
                result?.isFailure == true -> item { Text(stringResource(Res.string.learn_dialogue_error)) }
                lessons.isEmpty() -> item { Text(stringResource(Res.string.learn_no_lessons_at_level, level)) }
                selectedUnit == null -> {
                    item {
                        val progress = requireNotNull(bundle).levelProgress(language, level, ::stateOf)
                        EditorialCard {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(stringResource(Res.string.learn_lesson_map), style = MaterialTheme.typography.titleLarge)
                                EditorialProgressIndicator(
                                    progress.lessons.fraction,
                                    stringResource(Res.string.learn_lessons_completed, formatReaderNumber(progress.lessons.completed), formatReaderNumber(progress.lessons.total)),
                                )
                                Text(
                                    stringResource(Res.string.learn_units_completed, formatReaderNumber(progress.units.completed), formatReaderNumber(progress.units.total)),
                                    style = MaterialTheme.typography.labelMedium,
                                )
                                nextAtLevel?.let { lesson ->
                                    Button({ openLesson(lesson) }) { Text(stringResource(Res.string.learn_path_continue)) }
                                }
                            }
                        }
                    }
                    // Midcourse sits after the middle unit, the level assessment after the last one.
                    val midpoint = (units.size + 1) / 2
                    units.forEachIndexed { unitIndex, unit -> item(key = unit.id) {
                        val unitLessons = lessons.filter { it.unitId == unit.id }
                        val unitProgress = groupProgress(unitLessons.map(::stateOf))
                        val title = isolateLtrRuns(meaningText(unit.titleFa, unit.titleI18n, meaningLocale))
                        EditorialCard(onClick = { selectedUnitId = unit.id }) {
                            Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                if (unit.cover != null) {
                                    LessonCoverImage(
                                        unit.cover,
                                        Modifier.size(width = 108.dp, height = 64.dp).clip(MaterialTheme.shapes.medium),
                                    )
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(unit.titleFr, style = MaterialTheme.typography.titleMedium.merge(contentStyle(unit.titleFr)))
                                    Text(
                                        title,
                                        style = MaterialTheme.typography.bodyMedium.merge(contentStyle(title)),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    EditorialProgressIndicator(
                                        unitProgress.fraction,
                                        stringResource(Res.string.learn_unit_lessons_count, formatReaderNumber(unitProgress.completed), formatReaderNumber(unitProgress.total)),
                                    )
                                    val reviewKey = unitReviewScoreKey(language, unit.id)
                                    bestRecap[reviewKey]?.let { best ->
                                        Text(
                                            stringResource(Res.string.learn_recap_result, formatReaderNumber(best), formatReaderNumber(unitReviewQuestions(requireNotNull(bundle), language, unit).size)),
                                            style = MaterialTheme.typography.labelMedium,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (unitIndex == midpoint - 1 && units.any { it.midcourseQuestions.isNotEmpty() }) item(key = "midcourse") {
                        AssessmentCard(
                            Res.string.learn_midcourse_assessment,
                            { openMidcourse(level) },
                            bestRecap[levelAssessmentScoreKey(language, level, midcourse = true)],
                            units.sumOf { it.midcourseQuestions.size },
                        )
                    }
                    }
                    if (units.any { it.assessmentQuestions.isNotEmpty() }) item(key = "assessment") {
                        AssessmentCard(
                            Res.string.learn_level_assessment,
                            { openAssessment(level) },
                            bestRecap[levelAssessmentScoreKey(language, level)],
                            levelAssessmentQuestions(requireNotNull(bundle), language, level).size,
                        )
                    }
                }
                else -> {
                    val unitLessons = lessons.filter { it.unitId == selectedUnit.id }.sortedBy { it.order }
                    val states = unitLessons.map(::stateOf)
                    val suggested = resumeLesson(unitLessons, ::percent, ::stateOf)
                    val completed = states.count { it.complete }
                    item {
                        Text(
                            stringResource(Res.string.learn_lessons_completed, formatReaderNumber(completed), formatReaderNumber(unitLessons.size)),
                            modifier = Modifier.padding(vertical = 8.dp),
                            style = MaterialTheme.typography.titleSmall,
                        )
                    }
                    itemsIndexed(unitLessons, key = { _, lesson -> lesson.id }) { index, lesson ->
                        val state = states[index]
                        val current = suggested?.id == lesson.id
                        LessonPathStop(
                            number = formatReaderNumber(index + 1),
                            alternate = index % 2 != 0,
                            state = state,
                            current = current,
                            hasPrevious = index > 0,
                            hasFollowing = index < unitLessons.lastIndex,
                            previousComplete = states.getOrNull(index - 1)?.complete == true,
                            motionEnabled = feedback.motion,
                        ) {
                            EditorialCard(
                                onClick = { openLesson(lesson) },
                                containerColor = if (current) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                            ) {
                                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        if (lesson.cover != null) {
                                            LessonCoverImage(lesson.cover, Modifier.size(46.dp).clip(MaterialTheme.shapes.small))
                                        }
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                            Text(
                                                lesson.titleFr,
                                                style = MaterialTheme.typography.titleMedium.merge(contentStyle(lesson.titleFr)),
                                            )
                                            Text(
                                                lesson.objectiveFr,
                                                style = MaterialTheme.typography.bodySmall.merge(contentStyle(lesson.objectiveFr)),
                                            )
                                        }
                                    }
                                    EditorialProgressIndicator(
                                        state.score / 100f,
                                        stringResource(Res.string.learn_lesson_score, formatReaderNumber(state.score)) + " · " +
                                            stringResource(Res.string.learn_dialogue_progress, formatReaderNumber(percent(lesson))),
                                    )
                                }
                            }
                            LessonAudioControls(
                                lesson,
                                playing = currentLesson?.id == lesson.id,
                                playbackFailed = playbackError == lesson.id,
                                enabled = !working,
                                revision = revision,
                                togglePlayback = {
                                    playbackError = null
                                    playingLesson = if (currentLesson?.id == lesson.id) null else lesson
                                },
                            )
                        }
                    }
                    item {
                        val recapTotal = unitReviewQuestions(requireNotNull(bundle), language, selectedUnit).size
                        val best = bestRecap[unitReviewScoreKey(language, selectedUnit.id)]
                        OutlinedButton({ openRecap(selectedUnit) }, Modifier.fillMaxWidth().padding(top = 8.dp)) {
                            Text(
                                stringResource(Res.string.learn_unit_recap) +
                                    (best?.let { " · " + stringResource(Res.string.learn_recap_result, formatReaderNumber(it), formatReaderNumber(recapTotal)) }.orEmpty()),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LessonAudioControls(
    lesson: DialoguePreviewLesson,
    playing: Boolean,
    playbackFailed: Boolean,
    enabled: Boolean,
    revision: Int,
    togglePlayback: () -> Unit,
) {
    val downloaded by produceState(false, lesson, revision) {
        value = withContext(Dispatchers.IO) { isLessonAudioDownloaded(lesson) }
    }
    if (downloaded) {
        OutlinedButton(togglePlayback, Modifier.padding(horizontal = 8.dp), enabled = enabled) {
            val label = stringResource(if (playing) Res.string.learn_audio_stop else Res.string.learn_audio_play)
            Text(label, style = contentStyle(label))
        }
    }
    if (playbackFailed) {
        val message = stringResource(Res.string.learn_audio_play_error)
        Text(message, style = contentStyle(message), color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun AssessmentCard(label: StringResource, open: () -> Unit, best: Int?, count: Int) {
    EditorialCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(open, Modifier.fillMaxWidth()) { Text(stringResource(label)) }
            best?.let {
                Text(
                    stringResource(Res.string.learn_assessment_result, formatReaderNumber(it), formatReaderNumber(count)),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
}
