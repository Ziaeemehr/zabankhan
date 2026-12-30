package com.ziaee.zabankhan.learning

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.material.icons.filled.Spellcheck
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.data.TextDocument
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.plan.DailyPlanState
import com.ziaee.zabankhan.plan.anyLessonFinished
import com.ziaee.zabankhan.plan.startsWithAlphabet
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.ui.EditorialCard
import com.ziaee.zabankhan.ui.EditorialListRow
import com.ziaee.zabankhan.ui.EditorialProgressIndicator
import com.ziaee.zabankhan.ui.reader.formatReaderNumber
import com.ziaee.zabankhan.ui.EditorialTopAppBar
import com.ziaee.zabankhan.ui.contentStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun LearnScreen(
    language: String,
    documents: List<TextDocument>,
    bestCorrect: Map<String, Int>,
    feedbackPrefs: LessonFeedbackPrefs,
    back: () -> Unit,
    openLesson: (DialoguePreviewLesson) -> Unit,
    openGeneral: () -> Unit,
    openDailyWriting: (() -> Unit)?,
    openDictation: () -> Unit,
    openExams: (() -> Unit)?,
    openResources: () -> Unit,
    openDownloads: () -> Unit,
    downloadsRevision: Int,
    openLevel: (String) -> Unit,
    downloads: LessonDownloadsState,
    finishedStudies: Map<String, Int>,
    openAlphabet: () -> Unit,
    minimizeAlphabet: () -> Unit,
    plan: DailyPlanState?,
    alphabetSkipped: Boolean,
) {
    val bundle by produceState<DialoguePreviewBundle?>(null, language, downloadsRevision) {
        value = try {
            loadDialogueBundle(language)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }
    val alphabet by produceState<AlphabetLesson?>(null, language) { value = loadAlphabetLesson(language) }
    val documentsByKey = documents.associateBy { it.externalKey }
    fun readingOf(lesson: DialoguePreviewLesson) = dialogueReadingPercent(documentsByKey[lesson.externalKey])
    fun stateOf(lesson: DialoguePreviewLesson): LessonState {
        val reading = readingOf(lesson)
        val correct = bestCorrect[lesson.id] ?: 0
        return LessonState(lessonScore(reading, correct, lesson.questions.size), lessonComplete(reading, correct, lesson.questions.size))
    }
    val progressByLevel = bundle?.let { loaded ->
        loaded.forLanguage(language).map { it.level }.distinct()
            .associateWith { loaded.levelProgress(language, it, ::stateOf) }
    }.orEmpty()
    val levelProgress = progressByLevel.entries
        .sortedBy { learningLevels.indexOf(it.key) }
        .let { all -> all.firstOrNull { it.value.lessons.completed < it.value.lessons.total } ?: all.lastOrNull() }
        ?.let { it.key to it.value }
    val catalog = downloads.catalogResult?.getOrNull()
    val catalogLevels = learningLevels.filter { catalog?.newestFor(language, it) != null }
    val levelRows = learnLevelRows(progressByLevel.keys, catalogLevels)
    val nextLesson = levelProgress?.let { (level, _) ->
        bundle?.let { resumeLesson(it.orderedLessons(language, level), ::readingOf, ::stateOf) }
    }
    val alphabetFirst = plan != null && startsWithAlphabet(plan.levels[language],
        alphabetOpen = !alphabetSkipped && alphabet?.isFinished(language, finishedStudies) == false,
        lessonFinished = anyLessonFinished(language, plan.lessons, documents))
    Column(Modifier.fillMaxSize()) {
        val feedback by feedbackPrefs.options.collectAsState(LessonFeedbackOptions())
        EditorialTopAppBar(stringResource(Res.string.learn_title), back = back, actions = {
            LessonFeedbackMenu(feedbackPrefs, feedback, learningSettings = true)
        })
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Bundled, so it also serves a beginner who has not downloaded any lesson.
            // No key: the list would follow the card when it moves, and open scrolled down.
            fun alphabetCard() {
                if (hasAlphabetLesson(language)) item { AlphabetEntryCard(language, finishedStudies, !alphabetFirst, minimizeAlphabet, openAlphabet) }
            }
            // One clear start: the alphabet for a beginner, the next lesson for everyone else. Levels follow, then the tools.
            if (alphabetFirst) alphabetCard()
            if (Languages.byCode(language)?.experimental == true && levelRows.isEmpty()) {
                if (!alphabetFirst) alphabetCard()
                item { ResourceMessage(stringResource(Res.string.learn_catalog_empty)) }
                return@LazyColumn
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
                            Button({ if (feedback.unlockLessons) openLesson(lesson) else openLevel(lesson.level) }, Modifier.fillMaxWidth()) {
                                Text(stringResource(Res.string.learn_continue_lesson))
                            }
                        }
                    }
                }
            }
            // Short daily work comes right after the lesson, before the long list of levels.
            item {
                LearnSection(stringResource(Res.string.home_group_practice), listOfNotNull(
                    openDailyWriting?.let { { EditorialListRow(stringResource(Res.string.learn_daily_writing), Icons.Default.Spellcheck, it) } },
                    { EditorialListRow(stringResource(Res.string.dictation_title), Icons.Default.Keyboard, openDictation) },
                ))
            }
            if (levelRows.isNotEmpty()) item {
                LearnSection(stringResource(Res.string.learn_your_levels), levelRows.map { (level, hasLessons) ->
                    { LevelRow(level, progressByLevel[level], if (hasLessons) ({ openLevel(level) }) else openDownloads) }
                })
            }
            item {
                LearnSection(stringResource(Res.string.learn_paths), listOfNotNull(
                    if (!alphabetFirst && hasAlphabetLesson(language)) {
                        { EditorialListRow(stringResource(Res.string.alphabet_title), Icons.Default.SortByAlpha, openAlphabet) }
                    } else null,
                    { EditorialListRow(stringResource(Res.string.learn_general_path), Icons.Default.AutoStories, openGeneral) },
                    openExams?.let { { EditorialListRow(stringResource(Res.string.learn_exam_path), Icons.Default.FactCheck, it) } },
                ))
            }
            item {
                LearnSection(stringResource(Res.string.learn_tools), listOf(
                    { EditorialListRow(stringResource(Res.string.resources_title), Icons.Default.FolderOpen, openResources) },
                    { EditorialListRow(stringResource(Res.string.learn_downloads_title), Icons.Default.CloudDownload, openDownloads) },
                    { StudyGuideRow() },
                ))
            }
        }
    }
}

/** Every group of the Learn tab looks the same: a title and one card with its rows. */
@Composable
private fun LearnSection(title: String, rows: List<@Composable () -> Unit>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, Modifier.padding(start = 4.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        EditorialCard {
            rows.forEachIndexed { index, row ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f))
                row()
            }
        }
    }
}

@Composable
private fun LevelRow(level: String, progress: LevelProgress?, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(shape = MaterialTheme.shapes.medium, color = colors.primaryContainer, contentColor = colors.onPrimaryContainer) {
            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                Text(level, style = MaterialTheme.typography.titleMedium.merge(contentStyle(level)), maxLines = 1)
            }
        }
        if (progress == null) {
            Text(
                stringResource(Res.string.learn_level_not_downloaded), Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
            )
            Icon(Icons.Default.CloudDownload, stringResource(Res.string.learn_level_download), Modifier.size(20.dp), tint = colors.primary)
        } else {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val summary = pluralStringResource(Res.plurals.learn_downloads_lessons, progress.lessons.total, formatReaderNumber(progress.lessons.total)) +
                    " · " + pluralStringResource(Res.plurals.learn_downloads_units, progress.units.total, formatReaderNumber(progress.units.total))
                Text(summary, style = MaterialTheme.typography.bodyMedium.merge(contentStyle(summary)))
                EditorialProgressIndicator(
                    progress.lessons.fraction,
                    stringResource(Res.string.learn_level_row_completed, formatReaderNumber(progress.lessons.completed), formatReaderNumber(progress.lessons.total)),
                )
            }
        }
    }
}

/** Downloads a PDF from a direct link into the library. */
@Composable
internal fun PdfLinkDialog(importPdfLink: suspend (String) -> Long, openPdf: (Long) -> Unit, dismiss: () -> Unit) {
    var link by rememberSaveable { mutableStateOf("") }
    var downloading by remember { mutableStateOf(false) }
    var downloadError by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    val telegramLink = isTelegramLink(link.trim())
    AlertDialog(
        onDismissRequest = { if (!downloading) dismiss() },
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
                if (telegramLink) Text(stringResource(Res.string.learn_telegram_link_hint), style = MaterialTheme.typography.bodySmall)
                if (downloading) CircularProgressIndicator()
                if (downloadError) Text(stringResource(Res.string.learn_pdf_url_failed), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            if (telegramLink) {
                TextButton(onClick = { runCatching { uriHandler.openUri(link.trim()) } }) {
                    Text(stringResource(Res.string.learn_open_in_telegram))
                }
            } else TextButton(enabled = !downloading && link.trim().startsWith("https://"), onClick = {
                downloading = true
                scope.launch {
                    try {
                        val id = importPdfLink(link.trim())
                        dismiss()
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

@Composable
private fun ResourceMessage(message: String) {
    EditorialCard(containerColor = MaterialTheme.colorScheme.surfaceVariant) {
        Text(message, Modifier.fillMaxWidth().padding(20.dp), style = MaterialTheme.typography.bodyMedium.merge(contentStyle(message)), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Telegram post links open an HTML page, not the file, so they go to the Telegram app instead of the downloader. */
internal fun isTelegramLink(url: String): Boolean =
    url.startsWith("https://t.me/") || url.startsWith("https://telegram.me/") || url.startsWith("tg://")
