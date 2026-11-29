package com.ziaee.zabankhan.learning

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun DialoguePreviewScreen(
    language: String,
    documents: List<TextDocument>,
    catalogResult: Result<LearningPackCatalog>?,
    back: () -> Unit,
    openGrammar: (() -> Unit)?,
    openLevelResources: (String) -> Unit,
    bestCorrect: Map<String, Int>,
    bestRecap: Map<String, Int>,
    openRecap: (DialoguePreviewUnit) -> Unit,
    openLesson: (DialoguePreviewLesson) -> Unit,
) {
    var level by rememberSaveable(language) { mutableStateOf(learningLevels.first()) }
    var revision by remember { mutableStateOf(0) }
    val result = key(level, revision) {
        val loaded by produceState<Result<Pair<DialoguePreviewBundle, LearningLevelInstallation?>>?>(null) {
            value = try {
                Result.success(loadDialogueBundle(level) to appLearningPackRepository.installation(level))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Result.failure(error)
            }
        }
        loaded
    }
    val catalog = catalogResult?.getOrNull()
    val entry = catalog?.newestFor(level)
    val installation = result?.getOrNull()?.second
    val scope = rememberCoroutineScope()
    var working by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<Float?>(null) }
    var operationError by remember(level) { mutableStateOf<StringResource?>(null) }
    var levelMenuOpen by remember { mutableStateOf(false) }
    val bundle = result?.getOrNull()?.first
    val lessonsForLanguage = bundle?.forLanguage(language).orEmpty()
    val lessons = lessonsForLanguage
    val units = bundle?.unitsFor(language, level).orEmpty()
    var selectedUnitId by rememberSaveable(language, level) { mutableStateOf<String?>(null) }
    val selectedUnit = units.firstOrNull { it.id == selectedUnitId }
    var playingLesson by remember(selectedUnit?.id) { mutableStateOf<DialoguePreviewLesson?>(null) }
    var playbackError by remember(selectedUnit?.id) { mutableStateOf<String?>(null) }
    val audioPlayer = remember { createAudioPlayer() }
    val currentLesson = playingLesson
    LaunchedEffect(currentLesson) {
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
    fun changeInstallation(errorMessage: StringResource, change: suspend () -> Unit) {
        working = true
        progress = null
        operationError = null
        playingLesson = null
        scope.launch {
            try {
                change()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                operationError = errorMessage
            } finally {
                revision++
                working = false
            }
        }
    }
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
            },
        )
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box {
                        OutlinedButton({ levelMenuOpen = true }, enabled = !working) {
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
            if (entry != null || installation != null || catalogResult?.isFailure == true) {
                item {
                    LevelDownloadCard(
                        level = level,
                        entry = entry,
                        lessonCount = bundle?.lessons?.size,
                        installation = installation,
                        offline = catalogResult?.isFailure == true,
                        enabled = result?.isSuccess == true && !working,
                        working = working,
                        progress = progress,
                        error = operationError,
                        download = {
                            changeInstallation(Res.string.learn_level_download_error) {
                                appLearningPackRepository.downloadLevel(level, requireNotNull(catalog)) { progress = it }
                            }
                        },
                        delete = {
                            changeInstallation(Res.string.learn_level_delete_error) {
                                appLearningPackRepository.deleteLevel(level)
                            }
                        },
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
                                Text(stringResource(Res.string.learn_dialogue_experimental), style = MaterialTheme.typography.bodyMedium)
                                EditorialProgressIndicator(
                                    progress.lessons.fraction,
                                    stringResource(Res.string.learn_lessons_completed, formatReaderNumber(progress.lessons.completed), formatReaderNumber(progress.lessons.total)),
                                )
                                Text(
                                    stringResource(Res.string.learn_units_completed, formatReaderNumber(progress.units.completed), formatReaderNumber(progress.units.total)),
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                    }
                    items(units, key = { it.id }) { unit ->
                        val unitLessons = lessons.filter { it.unitId == unit.id }
                        val unitProgress = groupProgress(unitLessons.map(::stateOf))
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
                                        unit.titleFa,
                                        style = MaterialTheme.typography.bodyMedium.merge(contentStyle(unit.titleFa)),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    EditorialProgressIndicator(
                                        unitProgress.fraction,
                                        stringResource(Res.string.learn_unit_lessons_count, formatReaderNumber(unitProgress.completed), formatReaderNumber(unitProgress.total)),
                                    )
                                    bestRecap[unit.id]?.let { best ->
                                        Text(
                                            stringResource(Res.string.learn_recap_result, formatReaderNumber(best), formatReaderNumber(unitLessons.sumOf { it.questions.size })),
                                            style = MaterialTheme.typography.labelMedium,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                else -> {
                    val unitLessons = lessons.filter { it.unitId == selectedUnit.id }.sortedBy { it.order }
                    itemsIndexed(unitLessons, key = { _, lesson -> lesson.id }) { index, lesson ->
                        val progress = percent(lesson)
                        val state = stateOf(lesson)
                        Column(
                            Modifier.fillMaxWidth().clickable { openLesson(lesson) }.padding(horizontal = 8.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                stringResource(Res.string.learn_dialogue_number, formatReaderNumber(index + 1)),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                val coverModifier = Modifier.size(width = 108.dp, height = 64.dp).clip(MaterialTheme.shapes.medium)
                                LessonCoverImage(lesson.cover, coverModifier) {
                                    Text(formatReaderNumber(index + 1), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            lesson.titleFr,
                                            Modifier.weight(1f),
                                            style = MaterialTheme.typography.titleMedium.merge(contentStyle(lesson.titleFr)),
                                        )
                                        if (state.complete) {
                                            Icon(Icons.Default.CheckCircle, stringResource(Res.string.learn_lesson_complete), tint = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                    Text(
                                        lesson.objectiveFr,
                                        style = MaterialTheme.typography.bodyMedium.merge(contentStyle(lesson.objectiveFr)),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            EditorialProgressIndicator(
                                state.score / 100f,
                                stringResource(Res.string.learn_lesson_score, formatReaderNumber(state.score)) + " · " +
                                    stringResource(Res.string.learn_dialogue_progress, formatReaderNumber(progress)),
                            )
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
                        if (index != unitLessons.lastIndex) HorizontalDivider()
                    }
                    item {
                        val recapTotal = unitLessons.sumOf { it.questions.size }
                        val best = bestRecap[selectedUnit.id]
                        OutlinedButton({ openRecap(selectedUnit) }, Modifier.fillMaxWidth()) {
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
private fun LevelDownloadCard(
    level: String,
    entry: LearningPackEntry?,
    lessonCount: Int?,
    installation: LearningLevelInstallation?,
    offline: Boolean,
    enabled: Boolean,
    working: Boolean,
    progress: Float?,
    error: StringResource?,
    download: () -> Unit,
    delete: () -> Unit,
) {
    val version = installation?.version
    val update = entry != null && version != null && entry.version > version
    val downloaded = installation?.audioComplete == true && !update
    EditorialCard {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val title = stringResource(Res.string.learn_select_level, level)
            Text(title, style = MaterialTheme.typography.titleMedium.merge(contentStyle(title)))
            (entry?.lessons ?: lessonCount)?.let {
                val count = stringResource(Res.string.learn_level_lesson_count, formatReaderNumber(it))
                Text(count, style = MaterialTheme.typography.bodyMedium.merge(contentStyle(count)))
            }
            if (entry != null) {
                val size = stringResource(Res.string.learn_level_download_size, formatResourceSize(entry.bytes + entry.audioBytes))
                Text(size, style = MaterialTheme.typography.bodyMedium.merge(contentStyle(size)))
            }
            if (offline) {
                val message = stringResource(Res.string.learn_level_catalog_offline)
                Text(message, style = contentStyle(message))
            }
            if (downloaded) {
                val label = stringResource(Res.string.learn_level_downloaded)
                Text(label, style = MaterialTheme.typography.labelLarge.merge(contentStyle(label)))
            } else if (entry != null && (version == null || version <= entry.version)) {
                val label = stringResource(when {
                    error == Res.string.learn_level_download_error || (version == entry.version && installation?.audioComplete == false) ->
                        Res.string.learn_level_retry
                    update -> Res.string.learn_level_update
                    else -> Res.string.learn_level_download
                })
                Button(download, Modifier.fillMaxWidth(), enabled = enabled) {
                    Text(label, style = contentStyle(label))
                }
            }
            if (installation != null) {
                val label = stringResource(Res.string.learn_level_delete)
                OutlinedButton(delete, Modifier.fillMaxWidth(), enabled = enabled) {
                    Text(label, style = contentStyle(label))
                }
            }
            if (working) {
                if (progress == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                else LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            }
            if (error != null) {
                val message = stringResource(error)
                Text(message, style = contentStyle(message), color = MaterialTheme.colorScheme.error)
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
