package com.ziaee.zabankhan.learning

import com.ziaee.zabankhan.app.LocalAppContainer
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Surface
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.ziaee.zabankhan.app.AppViewModel
import com.ziaee.zabankhan.speech.SoundClips
import com.ziaee.zabankhan.datapack.LanguageDataPacks
import com.ziaee.zabankhan.exams.ExamQuestionSet
import com.ziaee.zabankhan.grammar.grammarIsRtlText
import com.ziaee.zabankhan.grammar.isolateGrammarText
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.ui.EditorialCard
import com.ziaee.zabankhan.ui.EditorialTopAppBar
import com.ziaee.zabankhan.ui.EditorialPrimaryButton
import com.ziaee.zabankhan.ui.KeyboardResizeEffect
import com.ziaee.zabankhan.ui.keyboardDialogProperties
import com.ziaee.zabankhan.ui.MetadataBadge
import com.ziaee.zabankhan.ui.contentStyle
import com.ziaee.zabankhan.ui.reader.formatReaderNumber
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import com.ziaee.zabankhan.ui.FilledTonalIconButton
import com.ziaee.zabankhan.ui.Icon

private enum class WritingMode(val label: StringResource) {
    DAILY(Res.string.learn_write_daily_tab),
    PICTURE(Res.string.learn_write_picture_tab),
    TCF(Res.string.learn_write_tcf_tab),
    PATHS(Res.string.learn_write_paths_tab),
    CUSTOM(Res.string.custom_writing_tab),
}

@OptIn(ExperimentalResourceApi::class)
@Composable
internal fun DailyWritingScreen(vm: AppViewModel, language: String, back: () -> Unit) {
    if (Languages.byCode(language)?.experimental == true) {
        Column(Modifier.fillMaxSize()) {
            EditorialTopAppBar(stringResource(Res.string.learn_daily_writing), back)
            Text(stringResource(Res.string.learn_catalog_empty), Modifier.padding(24.dp))
        }
        return
    }
    val practice = vm.container.settings.learningPractice
    var mode by rememberSaveable { mutableStateOf(WritingMode.DAILY) }
    var level by rememberSaveable { mutableStateOf(dailyWritingLevels.first()) }
    var cycleStart by rememberSaveable { mutableStateOf(dailyWritingStart.toEpochDays().toLong()) }
    var day by rememberSaveable { mutableIntStateOf(0) }
    var restoredDay by rememberSaveable { mutableStateOf(false) }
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
                day = dailyWritingDayIndex(date)
                cycleStart = date.toEpochDays().toLong() - day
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
            "custom-writing" -> {
                if (parts.getOrNull(1) != language) return
                mode = WritingMode.CUSTOM
            }
            else -> return
        }
        resumeId = id
        resumeRevision++
    }

    LaunchedEffect(practice) {
        if (!restoredDay) {
            val saved = loadWritingContent { practice.readLastDailyWritingDraft() }
            saved.getOrNull()?.let(::resumeDraft)
            restoredDay = true
        }
    }

    Column(Modifier.fillMaxSize()) {
        EditorialTopAppBar(stringResource(Res.string.learn_daily_writing), back) {
            lastDraft?.takeIf { restoredDay }?.let { id ->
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
                                require(entries.keys == dailyWritingLevels.toSet() && entries.values.all { it.size == DAILY_WRITING_DAYS })
                            }
                        }
                    }
                    val entry = result?.getOrNull()?.get(level)?.getOrNull(day)
                    val scrollState = key(level, cycleStart, day) { rememberScrollState() }
                    WritingScroll(scrollState) {
                        if (restoredDay) WritingLevelPicker(level, { level = it }, stringResource(Res.string.learn_write_daily_intro))
                        WritingLoadStatus(!restoredDay || result == null, entry != null)
                        if (restoredDay && entry != null) {
                            val id = dailyWritingPracticeId(level, cycleStart + day)
                            val daysInCycle = if (cycleStart < dailyWritingStart.toEpochDays().toLong()) 7 else DAILY_WRITING_DAYS
                            val dayStatuses by key(level, cycleStart) {
                                remember(practice, level, cycleStart, daysInCycle) {
                                    practice.observeDailyWritingPlan(level, cycleStart, daysInCycle)
                                }.collectAsState(initial = emptyList())
                            }
                            WritingPager(
                                stringResource(
                                    Res.string.learn_write_day_position,
                                    formatReaderNumber(day + 1), formatReaderNumber(daysInCycle),
                                ),
                                day, daysInCycle,
                                onPrevious = { day-- }, onNext = { day++ },
                                onSelect = { day = it },
                                dayStatuses = dayStatuses,
                            )
                            if (daysInCycle < DAILY_WRITING_DAYS) {
                                TextButton(onClick = {
                                    cycleStart = dailyWritingStart.toEpochDays().toLong()
                                    day = 0
                                }) {
                                    Text(stringResource(Res.string.learn_write_start_full_plan))
                                }
                            }
                            key(id) {
                                GuidedWritingTask(
                                    entry.titleFr, entry.task, level, vm, practice, id,
                                    onNextDay = if (day < daysInCycle - 1) ({ day++ }) else null,
                                )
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
                WritingMode.CUSTOM -> CustomWritingPractice(vm, practice, language, resumeId)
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
internal fun WritingScroll(
    scrollState: ScrollState = rememberScrollState(),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(scrollState).imePadding().padding(16.dp),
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
private fun WritingPager(
    label: String, index: Int, size: Int, onPrevious: () -> Unit, onNext: () -> Unit,
    onSelect: ((Int) -> Unit)? = null,
    dayStatuses: List<DailyWritingDayStatus> = emptyList(),
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        FilledTonalIconButton(onClick = onPrevious, enabled = index > 0) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(Res.string.pack_previous))
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            if (onSelect == null) {
                Text(label, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge)
            } else {
                var expanded by remember { mutableStateOf(false) }
                TextButton(onClick = { expanded = true }) { Text(label, textAlign = TextAlign.Center) }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    repeat(size) { day ->
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(stringResource(Res.string.learn_daily_day, formatReaderNumber(day + 1)))
                                    val statusLabel = when (dayStatuses.getOrNull(day)) {
                                        DailyWritingDayStatus.NOT_STARTED -> Res.string.learn_daily_not_started
                                        DailyWritingDayStatus.DRAFT -> Res.string.learn_daily_draft_saved
                                        DailyWritingDayStatus.COMPLETED -> Res.string.learn_daily_done
                                        null -> null
                                    }
                                    statusLabel?.let { Text(stringResource(it), style = MaterialTheme.typography.bodySmall) }
                                }
                            },
                            modifier = Modifier.semantics { selected = day == index },
                            trailingIcon = if (day == index) ({ Icon(Icons.Default.Check, contentDescription = null) }) else null,
                            onClick = { expanded = false; onSelect(day) },
                        )
                    }
                }
            }
        }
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
    onNextDay: (() -> Unit)? = null,
) {
    val state by remember(id) { practice.observe(id) }.collectAsState(initial = null)
    val length = when (level) {
        "A1" -> if (image != null) Res.string.learn_write_a1_length else Res.string.learn_write_a1_daily_length
        "A2" -> if (image != null) Res.string.learn_write_a2_length else Res.string.learn_write_a2_daily_length
        else -> if (image != null) Res.string.learn_write_b1_picture_length else Res.string.learn_write_b1_length
    }
    val lengthLabel = target ?: stringResource(length)
    EditorialCard {
        if (image != null) WritingPromptImage(image, title)
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            MetadataBadge(lengthLabel)
            WritingText(title, MaterialTheme.typography.titleLarge)
            WritingText(task.promptFr, MaterialTheme.typography.bodyLarge)
            WritingTranslation(listOf(task.promptFa))
            ProductionHint(task.hintFa, id)
        }
    }
    val feedback: @Composable (String) -> Unit = { draft ->
        WritingDraftFeedback(vm, practice, "CEFR $level", task.promptFr, task.checklistFr, draft, id)
    }
    val draft = WritingDraft(vm, practice, id, state, lengthLabel, title, listOf(task.promptFr), image, feedback)
    WritingReview(task.checklistFr, task.sampleAnswer) { feedback(draft) }
    WritingCompletion(practice, id, state)
    if (state?.completed == true && onNextDay != null) {
        FilledTonalButton(onClick = onNextDay, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(Res.string.learn_daily_next_day))
        }
    }
}

/** Feedback on the learner's own question; no level or model answer is known for it. */
private val customWritingCriteria = listOf("Je réponds à toute la question.", "J’organise mes idées clairement.")

@Composable
internal fun CustomWritingTask(topic: WritingTopic, vm: AppViewModel, practice: LearningPracticePrefs, id: String) {
    val state by remember(id) { practice.observe(id) }.collectAsState(initial = null)
    EditorialCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (topic.folder.isNotEmpty()) MetadataBadge(topic.folder)
            if (topic.title.isNotBlank()) WritingText(topic.title, MaterialTheme.typography.titleLarge)
            WritingText(topic.question, MaterialTheme.typography.bodyLarge)
        }
    }
    val feedback: @Composable (String) -> Unit = { draft ->
        WritingDraftFeedback(vm, practice, topic.label, topic.question, customWritingCriteria, draft, id)
    }
    val draft = WritingDraft(vm, practice, id, state, null, topic.label, listOf(topic.question), feedback = feedback)
    if (draft.isNotBlank()) EditorialCard { Column(Modifier.padding(16.dp)) { feedback(draft) } }
    WritingCompletion(practice, id, state)
}

@Composable
private fun WritingPromptImage(image: DrawableResource, title: String) {
    val painter = painterResource(image)
    val ratio = (painter.intrinsicSize.width / painter.intrinsicSize.height).takeIf { it.isFinite() } ?: 1.4f
    Image(
        painter,
        contentDescription = title,
        modifier = Modifier.fillMaxWidth().aspectRatio(ratio.coerceAtLeast(1.4f)),
        contentScale = ContentScale.Fit,
    )
}

@Composable
private fun WritingReview(criteria: List<String>, answer: String?, feedback: @Composable () -> Unit) {
    var showAnswer by rememberSaveable { mutableStateOf(false) }
    EditorialCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WritingChecklist(criteria)
            if (answer != null) {
                FilledTonalButton(onClick = { showAnswer = !showAnswer }) {
                    Text(stringResource(if (showAnswer) Res.string.learn_hide_model else Res.string.learn_model_answer))
                }
                if (showAnswer) WritingText(answer, MaterialTheme.typography.bodyMedium)
            }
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
                val instructions = question.texts.map { it.fr }
                val model = models[question.id]
                val criteria = model?.checklist ?: tcfWritingFeedbackCriteria(task.task)
                val context = "${exam.variant} · ${task.titleFr} · ${range.first}–${range.last} mots"
                val feedback: @Composable (String) -> Unit = { draft ->
                    WritingDraftFeedback(vm, practice, context, instructions.joinToString("\n\n"), criteria, draft, id)
                }
                val draft = WritingDraft(vm, practice, id, state, target, task.titleFr, instructions, feedback = feedback)
                WritingReview(criteria, model?.answer) { feedback(draft) }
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
    vm: AppViewModel,
    practice: LearningPracticePrefs,
    id: String,
    state: LearningPracticeState?,
    target: String?,
    title: String,
    instructions: List<String>,
    image: DrawableResource? = null,
    feedback: @Composable (String) -> Unit,
): String {
    var edited by rememberSaveable(id) { mutableStateOf<String?>(null) }
    val draft = edited ?: state?.draft.orEmpty()
    EditorialCard {
        Column(Modifier.padding(16.dp)) {
            WritingDraftLauncher(title, instructions, draft, state != null, target, image, feedback) { value ->
                edited = value
                vm.action { practice.updateWritingDraft(id, value) }
            }
        }
    }
    return draft
}

@Composable
internal fun WritingDraftLauncher(
    title: String,
    instructions: List<String>,
    draft: String,
    enabled: Boolean,
    target: String? = null,
    image: DrawableResource? = null,
    feedback: @Composable (String) -> Unit,
    onValueChange: (String) -> Unit,
) {
    var editorOpen by rememberSaveable { mutableStateOf(false) }
    val count = formatReaderNumber(writingWordCount(draft))
    val wordCount = if (target == null) {
        stringResource(Res.string.learn_write_word_count_only, count)
    } else {
        stringResource(Res.string.learn_write_word_count, count, target)
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(Res.string.learn_personal_draft), style = MaterialTheme.typography.titleMedium)
        if (draft.isNotBlank()) {
            Text(
                draft,
                modifier = Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.bodyMedium.merge(contentStyle(draft)),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(wordCount, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FilledTonalButton(onClick = { editorOpen = true }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(Res.string.learn_write_open_editor))
        }
    }
    if (editorOpen) {
        WritingEditor(
            title = title,
            instructions = instructions,
            image = image,
            draft = draft,
            wordCount = wordCount,
            enabled = enabled,
            onValueChange = onValueChange,
            back = { editorOpen = false },
            feedback = feedback,
        )
    }
}

@Composable
private fun WritingEditor(
    title: String,
    instructions: List<String>,
    image: DrawableResource?,
    draft: String,
    wordCount: String,
    enabled: Boolean,
    onValueChange: (String) -> Unit,
    back: () -> Unit,
    feedback: @Composable (String) -> Unit,
) {
    var showInstructions by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val dictation = LocalAppContainer.current.settings.dictation
    val typing by dictation.options.collectAsState(null)
    val clips = rememberKeySounds(typing?.writingKeys ?: KeySound.OFF)
    Dialog(onDismissRequest = back, properties = keyboardDialogProperties) {
        KeyboardResizeEffect()
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                EditorialTopAppBar(stringResource(Res.string.learn_personal_draft), back, subtitle = title) {
                    typing?.let { options -> WritingKeySoundMenu(options.writingKeys, clips) { scope.launch { dictation.setWritingKeys(it) } } }
                }
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    // Above the keyboard the page gets all the room; otherwise feedback stays in sight below it.
                    val editorHeight = if (maxHeight < 420.dp) (maxHeight - 72.dp).coerceAtLeast(120.dp) else maxHeight * .7f
                    Column(
                        Modifier.fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp),
                    ) {
                        OutlinedTextField(
                            value = draft,
                            onValueChange = { typeWithSound(draft, it, clips, onValueChange) },
                            // Scrolls inside once it is tall, so the cursor stays above the keyboard.
                            modifier = Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(max = editorHeight),
                            enabled = enabled,
                            placeholder = { Text(stringResource(Res.string.learn_write_placeholder)) },
                            shape = MaterialTheme.shapes.large,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surface,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                                focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = .5f),
                                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                            ),
                            // A new empty line starts on the left too: the languages learned here are written left to right.
                            textStyle = MaterialTheme.typography.bodyLarge.merge(contentStyle(draft)).copy(textDirection = TextDirection.ContentOrLtr),
                            minLines = 6,
                        )
                        // The same two columns as the feedback buttons below.
                        Row(
                            Modifier.fillMaxWidth().padding(top = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                wordCount.replace(" · ", "\n"),
                                Modifier.weight(1f),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            WritingAction(stringResource(Res.string.learn_write_show_task), Modifier.weight(1f)) { showInstructions = true }
                        }
                        Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp)) {
                            feedback(draft)
                        }
                    }
                }
            }
        }
    }
    if (showInstructions) {
        AlertDialog(
            onDismissRequest = { showInstructions = false },
            title = { WritingText(title, MaterialTheme.typography.titleLarge) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (image != null) WritingPromptImage(image, title)
                    instructions.forEach { WritingText(it, MaterialTheme.typography.bodyMedium) }
                }
            },
            confirmButton = {
                TextButton(onClick = { showInstructions = false }) { Text(stringResource(Res.string.back)) }
            },
        )
    }
}

/** Choosing a sound plays it; the menu stays open so that sounds can be compared. */
@Composable
private fun WritingKeySoundMenu(current: KeySound, clips: SoundClips?, choose: (KeySound) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf<KeySound?>(null) }
    LaunchedEffect(clips, picked) { if (clips != null && picked == current) preview(clips) }
    Box {
        TextButton(onClick = { picked = null; open = true }) {
            Icon(Icons.Default.Keyboard, null)
            Text(stringResource(Res.string.learn_write_key_sound), Modifier.padding(start = 6.dp), maxLines = 1)
        }
        DropdownMenu(open, { open = false; picked = null }) {
            keySoundLabels.forEach { (sound, label) ->
                DropdownMenuItem(
                    text = { Text(stringResource(label)) },
                    onClick = { picked = sound; choose(sound) },
                    modifier = Modifier.semantics { selected = sound == current },
                    trailingIcon = { if (sound == current) Icon(Icons.Default.Check, null) },
                )
            }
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
internal fun WritingText(text: String, style: TextStyle) {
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
