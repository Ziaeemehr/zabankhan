package com.ziaee.zabankhan.learning

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.data.TextDocument
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.ui.EditorialCard
import com.ziaee.zabankhan.ui.EditorialIconButton
import com.ziaee.zabankhan.ui.EditorialProgressIndicator
import com.ziaee.zabankhan.ui.EditorialTopAppBar
import com.ziaee.zabankhan.ui.contentStyle
import com.ziaee.zabankhan.ui.reader.formatReaderNumber
import kotlinx.coroutines.CancellationException
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun DialoguePreviewScreen(
    language: String,
    documents: List<TextDocument>,
    back: () -> Unit,
    openGrammar: (() -> Unit)?,
    openGrammarNote: ((String) -> Unit)?,
    openLevelResources: (String) -> Unit,
    bestCorrect: Map<String, Int>,
    recordCorrect: (String, Int) -> Unit,
    bestRecap: Map<String, Int>,
    recordRecap: (String, Int) -> Unit,
    saveWords: (DialoguePreviewLesson) -> Unit,
    openLesson: (DialoguePreviewLesson) -> Unit,
) {
    val result by produceState<Result<DialoguePreviewBundle>?>(null) {
        value = try {
            Result.success(DialoguePreviewBundle.fromJson(Res.readBytes("files/learning/previews/dialogues.json").decodeToString()))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(error)
        }
    }
    var level by rememberSaveable(language) { mutableStateOf(learningLevels.first()) }
    var levelMenuOpen by remember { mutableStateOf(false) }
    val bundle = result?.getOrNull()
    val lessonsForLanguage = bundle?.forLanguage(language).orEmpty()
    val lessons = lessonsForLanguage.filter { it.level == level }
    val units = bundle?.unitsFor(language, level).orEmpty()
    var selectedUnitId by rememberSaveable(language, level) { mutableStateOf<String?>(null) }
    val selectedUnit = units.firstOrNull { it.id == selectedUnitId }
    val documentsByKey = documents.associateBy { it.externalKey }
    var questionsLessonId by rememberSaveable(language) { mutableStateOf<String?>(null) }
    val questionsLesson = lessonsForLanguage.firstOrNull { it.id == questionsLessonId }
    var recapUnitId by rememberSaveable(language) { mutableStateOf<String?>(null) }
    val recapUnit = units.firstOrNull { it.id == recapUnitId }
    fun percent(lesson: DialoguePreviewLesson) = dialogueReadingPercent(documentsByKey[lesson.externalKey])
    fun stateOf(lesson: DialoguePreviewLesson): LessonState {
        val reading = percent(lesson)
        val correct = bestCorrect[lesson.id] ?: 0
        return LessonState(lessonScore(reading, correct, lesson.questions.size), lessonComplete(reading, correct, lesson.questions.size))
    }
    BackHandler(enabled = questionsLesson != null || recapUnit != null || selectedUnit != null) {
        when {
            questionsLesson != null -> questionsLessonId = null
            recapUnit != null -> recapUnitId = null
            else -> selectedUnitId = null
        }
    }
    if (questionsLesson != null) {
        val ordered = requireNotNull(bundle).orderedLessons(language, questionsLesson.level)
        val following = nextLessonAfter(ordered, questionsLesson.id)
        DialogueQuestionsScreen(
            questionsLesson.id, questionsLesson.titleFr, questionsLesson.questions,
            { recordCorrect(questionsLesson.id, it) }, { questionsLessonId = null },
            next = following?.let { target -> { questionsLessonId = null; openLesson(target) } },
        )
        return
    }
    if (recapUnit != null) {
        DialogueQuestionsScreen(
            "recap:${recapUnit.id}", recapUnit.titleFr,
            requireNotNull(bundle).lessonsIn(language, recapUnit.id).flatMap { it.questions },
            { recordRecap(recapUnit.id, it) }, { recapUnitId = null },
        )
        return
    }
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
            when {
                result == null -> item { CircularProgressIndicator() }
                result?.isFailure == true -> item { Text(stringResource(Res.string.learn_dialogue_error)) }
                lessonsForLanguage.isEmpty() -> item { Text(stringResource(Res.string.learn_dialogue_empty)) }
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
                                lessonCover(unit.cover)?.let { cover ->
                                    Image(
                                        painter = painterResource(cover),
                                        contentDescription = null,
                                        modifier = Modifier.size(width = 108.dp, height = 64.dp).clip(MaterialTheme.shapes.medium),
                                        contentScale = ContentScale.Crop,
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
                                lessonCover(lesson.cover)?.let { cover ->
                                    Image(
                                        painter = painterResource(cover),
                                        contentDescription = null,
                                        modifier = Modifier.size(width = 108.dp, height = 64.dp).clip(MaterialTheme.shapes.medium),
                                        contentScale = ContentScale.Crop,
                                    )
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
                                        val grammarId = lesson.grammarNoteId
                                        if (grammarId != null && openGrammarNote != null) {
                                            EditorialIconButton(
                                                { openGrammarNote(grammarId) },
                                                Icons.Default.MenuBook,
                                                stringResource(Res.string.learn_related_grammar),
                                            )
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
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton({ questionsLessonId = lesson.id }) {
                                    Text(stringResource(Res.string.learn_lesson_questions))
                                }
                                OutlinedButton({ saveWords(lesson) }) {
                                    Text(stringResource(Res.string.learn_add_lesson_words))
                                }
                            }
                        }
                        if (index != unitLessons.lastIndex) HorizontalDivider()
                    }
                    item {
                        val recapTotal = unitLessons.sumOf { it.questions.size }
                        val best = bestRecap[selectedUnit.id]
                        OutlinedButton({ recapUnitId = selectedUnit.id }, Modifier.fillMaxWidth()) {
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

private fun lessonCover(key: String?) = when (key) {
    "meeting" -> Res.drawable.lesson_meeting
    "cafe" -> Res.drawable.lesson_cafe
    "directions" -> Res.drawable.lesson_directions
    "market" -> Res.drawable.lesson_market
    "train_station" -> Res.drawable.lesson_train_station
    "family" -> Res.drawable.lesson_family
    else -> null
}
