package com.ziaee.zabankhan.learning

import androidx.compose.foundation.Image
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.app.AppViewModel
import com.ziaee.zabankhan.datapack.LanguageDataPacks
import com.ziaee.zabankhan.exams.ExamQuestionSet
import com.ziaee.zabankhan.grammar.grammarIsRtlText
import com.ziaee.zabankhan.grammar.isolateGrammarText
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.statistics.localToday
import com.ziaee.zabankhan.ui.EditorialCard
import com.ziaee.zabankhan.ui.EditorialTopAppBar
import com.ziaee.zabankhan.ui.EditorialPrimaryButton
import com.ziaee.zabankhan.ui.MetadataBadge
import com.ziaee.zabankhan.ui.contentStyle
import com.ziaee.zabankhan.ui.reader.formatReaderNumber
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private const val WEEK_DAYS = 7

@Serializable
internal data class DailyWritingEntry(val titleFr: String, val task: LearningProductionTask) {
    init { require(titleFr.isNotBlank()) }
}

private enum class WritingMode(val label: StringResource) {
    DAILY(Res.string.learn_write_daily_tab),
    PICTURE(Res.string.learn_write_picture_tab),
    TCF(Res.string.learn_write_tcf_tab),
    PATHS(Res.string.learn_write_paths_tab),
}

@OptIn(ExperimentalResourceApi::class)
@Composable
internal fun DailyWritingScreen(vm: AppViewModel, language: String, back: () -> Unit) {
    val practice = vm.container.settings.learningPractice
    var mode by rememberSaveable { mutableStateOf(WritingMode.DAILY) }
    var level by rememberSaveable { mutableStateOf(dailyWritingLevels.first()) }
    val today = localToday()
    val todayIndex = today.dayOfWeek.ordinal
    val currentWeek = today.toEpochDays().toLong() - todayIndex
    var weekStart by rememberSaveable(currentWeek) { mutableStateOf(currentWeek) }
    var day by rememberSaveable(currentWeek) { mutableIntStateOf(todayIndex) }
    var pictureIndex by rememberSaveable { mutableIntStateOf(0) }
    var resumeId by rememberSaveable { mutableStateOf<String?>(null) }
    var resumeRevision by rememberSaveable { mutableIntStateOf(0) }
    val lastDraft by remember(practice) { practice.observeLastWritingDraft() }.collectAsState(initial = null)

    fun resumeDraft(id: String) {
        val parts = id.split(':')
        when (parts.firstOrNull()) {
            "daily-writing" -> {
                val draftLevel = parts.getOrNull(1)?.takeIf { it in dailyWritingLevels } ?: return
                val date = parts.getOrNull(2)?.toIntOrNull()?.let { LocalDate.fromEpochDays(it) } ?: return
                level = draftLevel
                day = date.dayOfWeek.ordinal
                weekStart = date.toEpochDays().toLong() - day
                mode = WritingMode.DAILY
            }
            "picture-writing" -> {
                if (parts.getOrNull(1) != language) return
                level = parts.getOrNull(2)?.takeIf { it in dailyWritingLevels } ?: return
                mode = WritingMode.PICTURE
            }
            "path-writing" -> {
                if (parts.getOrNull(1) != language) return
                mode = WritingMode.PATHS
            }
            "tcf-writing" -> {
                if (parts.getOrNull(1) != language) return
                mode = WritingMode.TCF
            }
            else -> return
        }
        resumeId = id
        resumeRevision++
    }

    Column(Modifier.fillMaxSize()) {
        EditorialTopAppBar(stringResource(Res.string.learn_daily_writing), back) {
            lastDraft?.let { id ->
                TextButton(onClick = { resumeDraft(id) }) {
                    Text(stringResource(Res.string.learn_write_resume))
                }
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WritingMode.entries.forEach { option ->
                    FilterChip(
                        selected = mode == option,
                        onClick = {
                            if (mode != option) {
                                resumeId = null
                                mode = option
                            }
                        },
                        label = { Text(stringResource(option.label)) },
                    )
                }
            }
        }
        key(mode, resumeRevision) {
            when (mode) {
                WritingMode.DAILY -> {
                    val result by produceState<Result<Map<String, List<DailyWritingEntry>>>?>(null) {
                        value = loadWritingContent {
                            val text = Res.readBytes("files/learning/daily-writing-$language.json").decodeToString()
                            strictJson.decodeFromString<Map<String, List<DailyWritingEntry>>>(text).also { entries ->
                                require(entries.keys == dailyWritingLevels.toSet() && entries.values.all { it.size == WEEK_DAYS })
                            }
                        }
                    }
                    val entry = result?.getOrNull()?.get(level)?.getOrNull(day)
                    WritingScroll {
                        WritingLevelPicker(level, { level = it }, stringResource(Res.string.learn_write_daily_intro))
                        WritingLoadStatus(result == null, entry != null)
                        if (entry != null) {
                            val id = dailyWritingPracticeId(level, weekStart + day)
                            WritingPager(
                                stringResource(
                                    if (weekStart == currentWeek && day == todayIndex) Res.string.learn_daily_today else Res.string.learn_daily_day,
                                    formatReaderNumber(day + 1),
                                ),
                                day, WEEK_DAYS,
                                onPrevious = { day-- }, onNext = { day++ },
                            )
                            if (weekStart != currentWeek) {
                                TextButton(onClick = { weekStart = currentWeek; day = todayIndex; resumeId = null }) {
                                    Text(stringResource(Res.string.learn_write_back_today))
                                }
                            }
                            key(id) {
                                GuidedWritingTask(entry.titleFr, entry.task, level, vm, practice, id)
                            }
                        }
                    }
                }
                WritingMode.PICTURE -> {
                    val result by produceState<Result<Map<String, List<PictureWritingEntry>>>?>(null) {
                        value = loadWritingContent {
                            val text = Res.readBytes("files/learning/picture-writing-$language.json").decodeToString()
                            strictJson.decodeFromString<Map<String, List<PictureWritingEntry>>>(text).also { entries ->
                                require(entries.keys == dailyWritingLevels.toSet())
                                require(entries.values.all { group ->
                                    group.isNotEmpty() && group.distinctBy { it.image }.size == group.size &&
                                        group.all { bundledLessonCover(it.image) != null }
                                })
                            }
                        }
                    }
                    val entries = result?.getOrNull()?.get(level).orEmpty()
                    LaunchedEffect(entries, resumeId) {
                        val target = resumeId?.substringAfterLast(':')
                        val destination = entries.indexOfFirst { it.image == target }
                        if (destination >= 0) pictureIndex = destination
                    }
                    val scene = entries.getOrNull(pictureIndex)
                    WritingScroll {
                        WritingLevelPicker(level, { level = it; pictureIndex = 0 }, stringResource(Res.string.learn_write_picture_intro))
                        WritingLoadStatus(result == null, scene != null)
                        if (scene != null) {
                            val id = "picture-writing:$language:$level:${scene.image}"
                            WritingPager(
                                writingPosition(pictureIndex, entries.size), pictureIndex, entries.size,
                                onPrevious = { pictureIndex-- }, onNext = { pictureIndex++ },
                            )
                            key(id) {
                                GuidedWritingTask(
                                    scene.titleFr, scene.task, level, vm, practice, id,
                                    image = bundledLessonCover(scene.image),
                                )
                            }
                        }
                    }
                }
                WritingMode.TCF -> TcfWritingPractice(vm, practice, language, resumeId)
                WritingMode.PATHS -> WritingPaths(vm, practice, language, resumeId)
            }
        }
    }
}

private suspend fun <T> loadWritingContent(load: suspend () -> T): Result<T> = try {
    Result.success(load())
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (error: Exception) {
    Result.failure(error)
}

@Composable
private fun WritingScroll(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

@Composable
private fun WritingLevelPicker(level: String, select: (String) -> Unit, intro: String) {
    EditorialCard(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(intro, style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                dailyWritingLevels.forEach { option ->
                    FilterChip(selected = level == option, onClick = { select(option) }, label = { Text(option) })
                }
            }
        }
    }
}

@Composable
private fun WritingLoadStatus(loading: Boolean, available: Boolean) {
    if (loading) CircularProgressIndicator()
    else if (!available) Text(stringResource(Res.string.learn_practice_load_error), color = MaterialTheme.colorScheme.error)
}

@Composable
private fun writingPosition(index: Int, size: Int) = stringResource(
    Res.string.learn_write_position, formatReaderNumber(index + 1), formatReaderNumber(size),
)

@Composable
private fun WritingPager(label: String, index: Int, size: Int, onPrevious: () -> Unit, onNext: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        FilledTonalIconButton(onClick = onPrevious, enabled = index > 0) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(Res.string.pack_previous))
        }
        Text(label, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge)
        FilledTonalIconButton(onClick = onNext, enabled = index < size - 1) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(Res.string.pack_next))
        }
    }
}

@Composable
private fun GuidedWritingTask(
    title: String,
    task: LearningProductionTask,
    level: String,
    vm: AppViewModel,
    practice: LearningPracticePrefs,
    id: String,
    image: DrawableResource? = null,
    target: String? = null,
) {
    val state by remember(id) { practice.observe(id) }.collectAsState(initial = null)
    val length = when (level) {
        "A1" -> if (image != null) Res.string.learn_write_a1_length else Res.string.learn_write_a1_daily_length
        "A2" -> if (image != null) Res.string.learn_write_a2_length else Res.string.learn_write_a2_daily_length
        else -> if (image != null) Res.string.learn_write_b1_picture_length else Res.string.learn_write_b1_length
    }
    val lengthLabel = target ?: stringResource(length)
    EditorialCard {
        if (image != null) {
            val painter = painterResource(image)
            // Vector painters have no intrinsic size; NaN would crash aspectRatio.
            val ratio = (painter.intrinsicSize.width / painter.intrinsicSize.height).takeIf { it.isFinite() } ?: 1.4f
            Image(
                painter, contentDescription = title,
                modifier = Modifier.fillMaxWidth().aspectRatio(ratio.coerceAtLeast(1.4f)),
                contentScale = ContentScale.Fit,
            )
        }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            MetadataBadge(lengthLabel)
            WritingText(title, MaterialTheme.typography.titleLarge)
            WritingText(task.promptFr, MaterialTheme.typography.bodyLarge)
            WritingTranslation(listOf(task.promptFa))
            ProductionHint(task.hintFa, id)
        }
    }
    WritingDraft(vm, practice, id, state, lengthLabel)
    WritingReview(task.checklistFr, task.sampleAnswer) { CopyWritingFeedbackButton(level, task, id) }
    WritingCompletion(practice, id, state)
}

@Composable
private fun WritingReview(criteria: List<String>, answer: String, feedback: @Composable () -> Unit = {}) {
    var showAnswer by rememberSaveable { mutableStateOf(false) }
    EditorialCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WritingChecklist(criteria)
            FilledTonalButton(onClick = { showAnswer = !showAnswer }) {
                Text(stringResource(if (showAnswer) Res.string.learn_hide_model else Res.string.learn_model_answer))
            }
            if (showAnswer) WritingText(answer, MaterialTheme.typography.bodyMedium)
            feedback()
        }
    }
}

@OptIn(ExperimentalResourceApi::class)
@Composable
private fun WritingPaths(vm: AppViewModel, practice: LearningPracticePrefs, language: String, resumeId: String?) {
    val result by produceState<Result<List<WritingPath>>?>(null, language) {
        value = loadWritingContent {
            val text = Res.readBytes("files/learning/writing-paths-$language.json").decodeToString()
            strictJson.decodeFromString<List<WritingPath>>(text).also { paths ->
                require(paths.isNotEmpty() && paths.distinctBy { it.id }.size == paths.size)
                require(paths.all { bundledLessonCover(it.image) != null })
            }
        }
    }
    val paths = result?.getOrNull().orEmpty()
    var pathId by rememberSaveable { mutableStateOf<String?>(null) }
    var step by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(paths, resumeId) {
        val parts = resumeId?.split(':').orEmpty()
        val path = paths.firstOrNull { it.id == parts.getOrNull(2) } ?: return@LaunchedEffect
        val destination = parts.getOrNull(3)?.toIntOrNull()?.takeIf { it in path.steps.indices } ?: return@LaunchedEffect
        pathId = path.id
        step = destination
    }
    val path = paths.firstOrNull { it.id == pathId } ?: paths.firstOrNull()
    WritingScroll {
        EditorialCard(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(Res.string.learn_write_paths_intro), style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    paths.forEach { option ->
                        FilterChip(
                            selected = path?.id == option.id,
                            onClick = { pathId = option.id; step = 0 },
                            label = { Text(option.titleFr) },
                        )
                    }
                }
            }
        }
        WritingLoadStatus(result == null, path != null)
        if (path != null) {
            val id = "path-writing:$language:${path.id}:$step"
            val stepTitle = when (step) {
                0 -> Res.string.learn_write_path_short
                1 -> Res.string.learn_write_path_picture
                else -> Res.string.learn_write_path_message
            }
            WritingPager(writingPosition(step, path.steps.size), step, path.steps.size, { step-- }, { step++ })
            key(id) {
                val image = if (step == 1) bundledLessonCover(path.image) else null
                val target = when (step) {
                    0 -> stringResource(Res.string.learn_write_a1_length)
                    2 -> stringResource(Res.string.learn_write_word_target, formatReaderNumber(60), formatReaderNumber(120))
                    else -> null
                }
                GuidedWritingTask(
                    stringResource(stepTitle), path.steps[step], dailyWritingLevels[step],
                    vm, practice, id, image, target,
                )
            }
        }
    }
}

@OptIn(ExperimentalResourceApi::class)
@Composable
private fun TcfWritingPractice(vm: AppViewModel, practice: LearningPracticePrefs, language: String, resumeId: String?) {
    val result by produceState<Result<ExamQuestionSet>?>(null, language) {
        value = loadWritingContent { requireNotNull(LanguageDataPacks.load(language)).questions }
    }
    val exam = result?.getOrNull()
    val tasks = remember(exam) { exam?.writingTasks().orEmpty() }
    val models by produceState(emptyMap<String, TcfWritingModel>(), language) {
        value = loadWritingContent {
            val text = Res.readBytes("files/learning/tcf-writing-models-$language.json").decodeToString()
            strictJson.decodeFromString<Map<String, TcfWritingModel>>(text)
        }.getOrDefault(emptyMap())
    }
    var taskNumber by rememberSaveable { mutableIntStateOf(1) }
    var index by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(tasks, resumeId) {
        val parts = resumeId?.split(':').orEmpty()
        val destination = tasks.firstOrNull { it.id == parts.getOrNull(2) } ?: return@LaunchedEffect
        val item = destination.items.indexOfFirst { it.id == parts.getOrNull(3) }
        if (item >= 0) {
            taskNumber = destination.task
            query = ""
            index = item
        }
    }
    val task = tasks.firstOrNull { it.task == taskNumber }
    val items = remember(task, query) { task?.items.orEmpty().searchWritingTopics(query) }
    val question = items.getOrNull(index)

    WritingScroll {
        EditorialCard(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(Res.string.learn_write_tcf_intro), style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    tasks.forEach { option ->
                        FilterChip(
                            selected = taskNumber == option.task,
                            onClick = { taskNumber = option.task; index = 0 },
                            label = { Text(stringResource(Res.string.learn_write_tcf_task, formatReaderNumber(option.task))) },
                        )
                    }
                }
            }
        }
        if (task != null) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it; index = 0 },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(Res.string.learn_write_search_topics)) },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.merge(contentStyle(query)),
            )
        }
        WritingLoadStatus(result == null, task != null)
        if (task != null && items.isEmpty()) Text(stringResource(Res.string.learn_write_no_topics))
        if (exam != null && task != null && question != null) {
            WritingPager(
                writingPosition(index, items.size), index, items.size,
                onPrevious = { index-- }, onNext = { index++ },
            )
            key(task.id, question.id) {
                val id = "tcf-writing:$language:${task.id}:${question.id}"
                val state by remember(id) { practice.observe(id) }.collectAsState(initial = null)
                val range = tcfWritingWordRange(task.task)
                val target = stringResource(
                    Res.string.learn_write_word_target, formatReaderNumber(range.first), formatReaderNumber(range.last),
                )
                val guidance = when (task.task) {
                    1 -> Res.string.learn_write_tcf_message
                    2 -> Res.string.learn_write_tcf_story
                    else -> Res.string.learn_write_tcf_compare
                }
                EditorialCard {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        MetadataBadge(target)
                        WritingText(task.titleFr, MaterialTheme.typography.titleLarge)
                        Text(stringResource(guidance), style = MaterialTheme.typography.bodyMedium)
                        question.texts.forEachIndexed { documentIndex, text ->
                            if (question.texts.size > 1) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                Text(
                                    stringResource(Res.string.learn_write_document, formatReaderNumber(documentIndex + 1)),
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }
                            WritingText(text.fr, MaterialTheme.typography.bodyMedium)
                        }
                        WritingTranslation(question.texts.map { it.fa })
                    }
                }
                WritingDraft(vm, practice, id, state, target)
                models[question.id]?.let { WritingReview(it.checklist, it.answer) }
                WritingCompletion(practice, id, state)
                Text(
                    stringResource(Res.string.learn_write_topic_source, exam.source.title),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun WritingDraft(
    vm: AppViewModel, practice: LearningPracticePrefs, id: String, state: LearningPracticeState?, target: String,
) {
    var edited by rememberSaveable(id) { mutableStateOf<String?>(null) }
    val draft = edited ?: state?.draft.orEmpty()
    EditorialCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(Res.string.learn_personal_draft), style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = draft,
                onValueChange = { value ->
                    edited = value
                    vm.action { practice.updateWritingDraft(id, value) }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = state != null,
                placeholder = { Text(stringResource(Res.string.learn_write_placeholder)) },
                minLines = 4,
                maxLines = 12,
                shape = MaterialTheme.shapes.medium,
                textStyle = MaterialTheme.typography.bodyLarge.merge(contentStyle(draft)),
            )
            Text(
                stringResource(Res.string.learn_write_word_count, formatReaderNumber(writingWordCount(draft)), target),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun WritingTranslation(translations: List<String>) {
    if (translations.none(String::isNotBlank)) return
    var expanded by rememberSaveable { mutableStateOf(false) }
    FilledTonalButton(onClick = { expanded = !expanded }) {
        Text(stringResource(if (expanded) Res.string.learn_hide_translation else Res.string.pdf_translate))
    }
    if (expanded) translations.forEach {
        if (it.isNotBlank()) WritingText(it, MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun WritingText(text: String, style: TextStyle) {
    val display = if (grammarIsRtlText(text)) "\u200F" + isolateGrammarText(text, rtl = true).text else text
    Text(display, Modifier.fillMaxWidth(), style = contentStyle(display).merge(style))
}

@Composable
private fun WritingChecklist(criteria: List<String>) {
    Text(stringResource(Res.string.learn_production_checklist), style = MaterialTheme.typography.titleMedium)
    criteria.forEach { criterion ->
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("•", color = MaterialTheme.colorScheme.primary, modifier = Modifier.clearAndSetSemantics {})
                Box(Modifier.weight(1f)) { WritingText(criterion, MaterialTheme.typography.bodyMedium) }
            }
        }
    }
}

@Composable
private fun WritingCompletion(practice: LearningPracticePrefs, id: String, state: LearningPracticeState?) {
    val scope = rememberCoroutineScope()
    val completed = state?.completed == true
    var saving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf(false) }
    if (completed) Text(stringResource(Res.string.learn_daily_done), color = MaterialTheme.colorScheme.primary)
    EditorialPrimaryButton(
        text = stringResource(if (completed) Res.string.learn_daily_undo else Res.string.learn_daily_mark_done),
        enabled = state != null,
        loading = saving,
        modifier = Modifier.fillMaxWidth(),
        onClick = {
            saving = true
            saveError = false
            scope.launch {
                try {
                    practice.setCompleted(id, !completed)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    saveError = true
                } finally {
                    saving = false
                }
            }
        },
    )
    if (saveError) Text(stringResource(Res.string.learn_daily_save_error), color = MaterialTheme.colorScheme.error)
}

@Composable
internal fun CopyWritingFeedbackButton(level: String, task: LearningProductionTask, key: String) {
    val clipboard = LocalClipboardManager.current
    var copied by remember(key) { mutableStateOf(false) }
    val prompt = stringResource(
        Res.string.learn_feedback_template,
        level,
        task.promptFr,
        task.checklistFr.joinToString("\n") { "• $it" },
    )
    TextButton(onClick = {
        clipboard.setText(AnnotatedString(prompt))
        copied = true
    }) {
        Text(stringResource(if (copied) Res.string.learn_feedback_copied else Res.string.learn_copy_feedback))
    }
}
