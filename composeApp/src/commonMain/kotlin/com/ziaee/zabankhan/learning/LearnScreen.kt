package com.ziaee.zabankhan.learning

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Style
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.data.TextDocument
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.ui.EditorialCard
import com.ziaee.zabankhan.ui.EditorialListRow
import com.ziaee.zabankhan.ui.EditorialProgressIndicator
import com.ziaee.zabankhan.ui.reader.formatReaderNumber
import com.ziaee.zabankhan.ui.EditorialSearchEntry
import com.ziaee.zabankhan.ui.EditorialTopAppBar
import com.ziaee.zabankhan.ui.contentStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun LearnScreen(
    language: String,
    documents: List<TextDocument>,
    bestCorrect: Map<String, Int>,
    back: () -> Unit,
    openLesson: (DialoguePreviewLesson) -> Unit,
    openGeneral: () -> Unit,
    openExams: (() -> Unit)?,
    openResources: () -> Unit,
    openReview: () -> Unit,
) {
    val bundle by produceState<DialoguePreviewBundle?>(null) {
        value = try {
            DialoguePreviewBundle.fromJson(Res.readBytes("files/learning/previews/dialogues.json").decodeToString())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }
    val documentsByKey = documents.associateBy { it.externalKey }
    fun readingOf(lesson: DialoguePreviewLesson) = dialogueReadingPercent(documentsByKey[lesson.externalKey])
    fun stateOf(lesson: DialoguePreviewLesson): LessonState {
        val reading = readingOf(lesson)
        val correct = bestCorrect[lesson.id] ?: 0
        return LessonState(lessonScore(reading, correct, lesson.questions.size), lessonComplete(reading, correct, lesson.questions.size))
    }
    val levelProgress = bundle?.let { loaded ->
        val levels = loaded.forLanguage(language).map { it.level }.distinct().sortedBy { learningLevels.indexOf(it) }
        val all = levels.map { it to loaded.levelProgress(language, it, ::stateOf) }
        all.firstOrNull { it.second.lessons.completed < it.second.lessons.total } ?: all.lastOrNull()
    }
    val nextLesson = levelProgress?.let { (level, _) ->
        bundle?.let { resumeLesson(it.orderedLessons(language, level), ::readingOf, ::stateOf) }
    }
    Column(Modifier.fillMaxSize()) {
        EditorialTopAppBar(stringResource(Res.string.learn_title), back = back)
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            levelProgress?.let { (level, progress) ->
                item {
                    EditorialCard(onClick = openGeneral) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(stringResource(Res.string.learn_select_level, level), style = MaterialTheme.typography.titleMedium)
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
            }
            nextLesson?.let { lesson ->
                item {
                    val progress = readingOf(lesson)
                    EditorialCard(containerColor = MaterialTheme.colorScheme.primaryContainer) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                stringResource(Res.string.learn_general_path),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            Text(
                                lesson.titleFr,
                                style = MaterialTheme.typography.titleLarge.merge(contentStyle(lesson.titleFr)),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            EditorialProgressIndicator(
                                progress / 100f,
                                stringResource(Res.string.learn_dialogue_progress, formatReaderNumber(progress)),
                            )
                            Button({ openLesson(lesson) }, Modifier.fillMaxWidth()) {
                                Text(stringResource(Res.string.learn_continue_lesson))
                            }
                        }
                    }
                }
            }
            item {
                Text(stringResource(Res.string.learn_paths), style = MaterialTheme.typography.titleMedium)
                EditorialListRow(stringResource(Res.string.learn_general_path), Icons.Default.AutoStories, openGeneral)
                openExams?.let {
                    HorizontalDivider()
                    EditorialListRow(stringResource(Res.string.learn_exam_path), Icons.Default.FactCheck, it)
                }
            }
            item {
                Text(stringResource(Res.string.learn_tools), style = MaterialTheme.typography.titleMedium)
                EditorialListRow(stringResource(Res.string.learn_resources), Icons.Default.FolderOpen, openResources)
                HorizontalDivider()
                EditorialListRow(stringResource(Res.string.learn_vocab_review), Icons.Default.Style, openReview)
            }
        }
    }
}

@Composable
fun LearningResourceScreen(
    language: String,
    back: () -> Unit,
    importPdf: () -> Unit,
    initialLevel: String? = null,
    importPdfLink: suspend (String) -> Long,
    openPdf: (Long) -> Unit,
) {
    var showLink by rememberSaveable { mutableStateOf(false) }
    var link by rememberSaveable { mutableStateOf("") }
    var downloading by androidx.compose.runtime.remember { mutableStateOf(false) }
    var downloadError by androidx.compose.runtime.remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    if (showLink) {
        AlertDialog(
            onDismissRequest = { if (!downloading) showLink = false },
            title = { Text(stringResource(Res.string.learn_import_pdf_link)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = link,
                        onValueChange = { link = it; downloadError = false },
                        enabled = !downloading,
                        singleLine = true,
                        label = { Text(stringResource(Res.string.learn_direct_pdf_url)) },
                    )
                    if (downloading) CircularProgressIndicator()
                    if (downloadError) Text(stringResource(Res.string.learn_pdf_url_failed), color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                TextButton(enabled = !downloading && link.trim().startsWith("https://"), onClick = {
                    downloading = true
                    scope.launch {
                        try {
                            val id = importPdfLink(link.trim())
                            showLink = false
                            link = ""
                            openPdf(id)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            downloadError = true
                        } finally {
                            downloading = false
                        }
                    }
                }) { Text(stringResource(Res.string.learn_download_add)) }
            },
        )
    }
    val result by produceState<Result<List<LearningResource>>?>(null, language) {
        value = try {
            val catalog = LocalLearningResources.fromJson(Res.readBytes("files/learning/resources.json").decodeToString())
            val suggestions = LocalLearningResources.fromJson(Res.readBytes("files/learning/suggested-links.json").decodeToString())
            Result.success((catalog.browse(language) + suggestions.entries(language)).distinctBy { it.id })
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(error)
        }
    }
    var query by rememberSaveable(language) { mutableStateOf("") }
    var selectedLevel by rememberSaveable(language, initialLevel) { mutableStateOf(initialLevel?.takeIf { it in learningLevels }) }
    val available = result?.getOrNull().orEmpty()
    val levels = available.flatMap { it.levels }.distinct().sorted()
    val search = query.trim()
    val shown = available.filter { resource ->
        (selectedLevel == null || selectedLevel in resource.levels) &&
            (resource.series.contains(search, ignoreCase = true) ||
                resource.descriptions.values.any { it.contains(search, ignoreCase = true) })
    }
    val uriHandler = LocalUriHandler.current

    Column(Modifier.fillMaxSize()) {
        EditorialTopAppBar(stringResource(Res.string.learn_resources), back = back)
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                OutlinedButton(importPdf, Modifier.fillMaxWidth()) {
                    Text(stringResource(Res.string.pdf_import))
                }
                OutlinedButton({ showLink = true; downloadError = false }, Modifier.fillMaxWidth()) {
                    Text(stringResource(Res.string.learn_import_pdf_link))
                }
            }
            when {
                result == null -> item { CircularProgressIndicator() }
                result?.isFailure == true -> item { Text(stringResource(Res.string.learn_catalog_error)) }
                available.isEmpty() -> item { Text(stringResource(Res.string.learn_catalog_empty)) }
                else -> {
                    item {
                        EditorialSearchEntry(query, { query = it }, Modifier.fillMaxWidth())
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            levels.forEach { level ->
                                FilterChip(
                                    selectedLevel == level,
                                    { selectedLevel = level.takeUnless { selectedLevel == it } },
                                    { Text(level) },
                                )
                            }
                        }
                    }
                    if (shown.isEmpty()) item { Text(stringResource(Res.string.learn_no_matches)) }
                    items(shown, key = { it.id }) { resource ->
                        EditorialCard {
                            Column(
                                Modifier.fillMaxWidth().padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(resource.series, style = MaterialTheme.typography.titleMedium.merge(contentStyle(resource.series)))
                                Text(resource.levels.joinToString(" · "))
                                if (resource.status == LearningResourceStatus.DRAFT) {
                                    Text(stringResource(Res.string.learn_suggested_link), style = MaterialTheme.typography.labelMedium)
                                }
                                val description = resource.descriptions[androidx.compose.ui.text.intl.Locale.current.language]
                                    ?: resource.descriptions["en"] ?: resource.descriptions.getValue("fa")
                                Text(description, style = MaterialTheme.typography.bodyMedium.merge(contentStyle(description)))
                                resource.officialUrl?.let { url ->
                                    OutlinedButton({ uriHandler.openUri(url) }) {
                                        val label = if (url.startsWith("https://t.me/")) Res.string.learn_open_in_telegram
                                        else Res.string.learn_official_source
                                        Text(stringResource(label))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
