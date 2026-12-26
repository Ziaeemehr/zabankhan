package com.ziaee.zabankhan.learning

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Spellcheck
import androidx.compose.material.icons.filled.Style
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.data.TextDocument
import com.ziaee.zabankhan.lang.Languages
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
import org.jetbrains.compose.resources.StringResource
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
    openExams: (() -> Unit)?,
    openResources: () -> Unit,
    openDownloads: () -> Unit,
    openReview: () -> Unit,
    downloadsRevision: Int,
    openLevel: (String) -> Unit,
    downloads: LessonDownloadsState,
    finishedStudies: Map<String, Int>,
    openAlphabet: () -> Unit,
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
            if (hasAlphabetLesson(language)) item { AlphabetEntryCard(language, finishedStudies, openAlphabet) }
            if (Languages.byCode(language)?.experimental == true && levelRows.isEmpty()) {
                item { ResourceMessage(stringResource(Res.string.learn_catalog_empty)) }
                return@LazyColumn
            }
            item { StudyGuideCard() }
            openDailyWriting?.let { open ->
                item {
                    EditorialCard(containerColor = MaterialTheme.colorScheme.primaryContainer) {
                        EditorialListRow(stringResource(Res.string.learn_daily_writing), Icons.Default.Spellcheck, open)
                    }
                }
            }
            if (levelRows.isNotEmpty()) item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(Res.string.learn_your_levels), style = MaterialTheme.typography.titleMedium)
                    levelRows.forEach { (level, hasLessons) ->
                        val progress = progressByLevel[level]
                        LevelRow(level, progress, if (hasLessons) ({ openLevel(level) }) else openDownloads)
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
                            Button({ if (feedback.unlockLessons) openLesson(lesson) else openLevel(lesson.level) }, Modifier.fillMaxWidth()) {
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
                EditorialListRow(stringResource(Res.string.learn_downloads_title), Icons.Default.CloudDownload, openDownloads)
                HorizontalDivider()
                EditorialListRow(stringResource(Res.string.learn_vocab_review), Icons.Default.Style, openReview)
            }
        }
    }
}

@Composable
private fun LevelRow(level: String, progress: LevelProgress?, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    EditorialCard(onClick = onClick) {
        Row(
            Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(shape = MaterialTheme.shapes.medium, color = colors.primaryContainer, contentColor = colors.onPrimaryContainer) {
                Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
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
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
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
    val uriHandler = LocalUriHandler.current
    val telegramLink = isTelegramLink(link.trim())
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
    val result by produceState<Result<List<ResourceItem>>?>(null, language) {
        value = try {
            val catalog = LocalLearningResources.fromJson(Res.readBytes("files/learning/resources.json").decodeToString())
            val suggestions = LocalLearningResources.fromJson(Res.readBytes("files/learning/suggested-links.json").decodeToString())
            val curated = (catalog.browse(language) + suggestions.entries(language)).distinctBy { it.id }.map { it.toItem() }
            val channel = com.ziaee.zabankhan.lang.Languages.byCode(language)?.channelCatalogFile?.let { parseChannelCatalog(Res.readBytes("files/learning/$it").decodeToString()) } ?: emptyList()
            Result.success(curated + channel)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(error)
        }
    }
    var query by rememberSaveable(language) { mutableStateOf("") }
    var selectedLevel by rememberSaveable(language, initialLevel) { mutableStateOf(initialLevel?.takeIf { it in learningLevels }) }
    var sourceName by rememberSaveable(language) { mutableStateOf<String?>(null) }
    var category by rememberSaveable(language) { mutableStateOf<String?>(null) }
    var subcategory by rememberSaveable(language) { mutableStateOf<String?>(null) }
    var series by rememberSaveable(language) { mutableStateOf<String?>(null) }
    val source = sourceName?.let(ResourceSource::valueOf)
    val available = result?.getOrNull().orEmpty()
    val filtered = filterResources(available, query, selectedLevel, source)
    val searching = query.isNotBlank()
    val goBack: () -> Unit = {
        when {
            series != null -> series = null
            category != null -> { category = null; subcategory = null }
            else -> back()
        }
    }
    BackHandler(enabled = series != null || category != null) { goBack() }

    Column(Modifier.fillMaxSize()) {
        EditorialTopAppBar(stringResource(Res.string.learn_resources), back = goBack)
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (category == null && !searching) item {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(importPdf, Modifier.fillMaxWidth().height(48.dp)) {
                        Text(stringResource(Res.string.pdf_import))
                    }
                    OutlinedButton({ showLink = true; downloadError = false }, Modifier.fillMaxWidth().height(48.dp)) {
                        Text(stringResource(Res.string.learn_import_pdf_link))
                    }
                }
            }
            when {
                result == null -> item {
                    EditorialCard {
                        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator()
                            Text(stringResource(Res.string.learn_catalog_loading), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                result?.isFailure == true -> item { ResourceMessage(stringResource(Res.string.learn_catalog_error)) }
                available.isEmpty() -> item { ResourceMessage(stringResource(Res.string.learn_catalog_empty)) }
                else -> {
                    item {
                        EditorialCard {
                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                EditorialSearchEntry(query, { query = it })
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    val allLabel = stringResource(Res.string.learn_filter_all)
                                    FilterDropdown(
                                        stringResource(Res.string.learn_filter_level),
                                        listOf<Pair<String?, String>>(null to allLabel) + available.flatMap { it.levels }.distinct().sorted().map { it to it },
                                        selectedLevel,
                                        Modifier.weight(1f),
                                    ) { selectedLevel = it }
                                    if (available.any { it.source == ResourceSource.CHANNEL }) FilterDropdown(
                                        stringResource(Res.string.learn_filter_source),
                                        listOf(
                                            null to allLabel,
                                            ResourceSource.CURATED.name to stringResource(Res.string.learn_source_curated),
                                            ResourceSource.CHANNEL.name to stringResource(Res.string.learn_source_channel),
                                        ),
                                        sourceName,
                                        Modifier.weight(1f),
                                    ) { sourceName = it }
                                }
                                if (source != ResourceSource.CURATED && available.any { it.source == ResourceSource.CHANNEL }) {
                                    Text(stringResource(Res.string.learn_telegram_hint), style = MaterialTheme.typography.labelMedium.merge(contentStyle(stringResource(Res.string.learn_telegram_hint))), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    when {
                        searching -> {
                            item { Text(stringResource(Res.string.learn_results_count, formatReaderNumber(filtered.size)), style = MaterialTheme.typography.titleSmall) }
                            if (filtered.isEmpty()) item { ResourceMessage(stringResource(Res.string.learn_no_matches)) }
                            items(filtered.take(100), key = { it.id }) { ResourceCard(it) { url -> uriHandler.openUri(url) } }
                        }
                        category == null -> {
                            val counts = filtered.groupingBy { it.category }.eachCount()
                            if (counts.isEmpty()) item { ResourceMessage(stringResource(Res.string.learn_no_matches)) }
                            else item {
                                EditorialCard {
                                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                        Text(stringResource(Res.string.learn_resources), style = MaterialTheme.typography.titleMedium)
                                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            resourceCategories.filter { it in counts }.forEach { id ->
                                                val label = stringResource(categoryLabel(id))
                                                AssistChip(
                                                    onClick = { category = id },
                                                    label = { Text("$label · ${formatReaderNumber(counts.getValue(id))}", style = MaterialTheme.typography.labelLarge.merge(contentStyle(label))) },
                                                    leadingIcon = { Icon(categoryIcon(id), contentDescription = null, modifier = Modifier.size(18.dp)) },
                                                    modifier = Modifier.fillMaxWidth().height(48.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        else -> {
                            val inCategory = filtered.filter { it.category == category }
                            val subcategories = inCategory.mapNotNull { it.subcategory }.distinct()
                            val shown = inCategory.filter { subcategory == null || it.subcategory == subcategory }
                            item {
                                Text(stringResource(categoryLabel(category!!)), style = MaterialTheme.typography.titleMedium)
                                if (series == null && subcategories.size > 1) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(subcategory == null, { subcategory = null }, { Text(stringResource(Res.string.learn_filter_all)) })
                                    subcategories.forEach { sub ->
                                        FilterChip(subcategory == sub, { subcategory = sub.takeUnless { subcategory == it } }, { Text(stringResource(subcategoryLabel(sub))) })
                                    }
                                }
                            }
                            if (shown.isEmpty()) item { ResourceMessage(stringResource(Res.string.learn_no_matches)) }
                            val bySeries = shown.groupBy { it.series }
                            if (series != null) {
                                items(bySeries[series].orEmpty(), key = { it.id }) { ResourceCard(it) { url -> uriHandler.openUri(url) } }
                            } else bySeries.entries.sortedBy { foldForSearch(it.key) }.forEach { (name, group) ->
                                if (group.size == 1) item(key = group.single().id) { ResourceCard(group.single()) { url -> uriHandler.openUri(url) } }
                                else item(key = "series:$name") {
                                    EditorialCard(onClick = { series = name }) {
                                        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text(name, style = MaterialTheme.typography.titleMedium.merge(contentStyle(name)))
                                            Text(stringResource(Res.string.learn_items_count, formatReaderNumber(group.size)), style = MaterialTheme.typography.labelMedium)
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
}

@Composable
private fun ResourceCard(item: ResourceItem, open: (String) -> Unit) {
    val url = item.url
    EditorialCard(onClick = url?.takeIf { item.source == ResourceSource.CHANNEL }?.let { { open(it) } }) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(item.title, style = MaterialTheme.typography.titleMedium.merge(contentStyle(item.title)))
            val meta = listOfNotNull(
                item.levels.joinToString(" · ").ifEmpty { null }, item.fileType?.uppercase(),
                item.sizeBytes?.let(::formatResourceSize), item.date,
            ).joinToString(" · ")
            if (meta.isNotEmpty()) Text(meta, style = MaterialTheme.typography.labelMedium.merge(contentStyle(meta)))
            if (item.draft) Text(stringResource(Res.string.learn_suggested_link), style = MaterialTheme.typography.labelMedium)
            val description = item.descriptions[androidx.compose.ui.text.intl.Locale.current.language]
                ?: item.descriptions["en"] ?: item.descriptions["fa"]
            if (description != null) Text(description, style = MaterialTheme.typography.bodyMedium.merge(contentStyle(description)))
            if (url != null) OutlinedButton({ open(url) }, Modifier.defaultMinSize(minHeight = 48.dp)) {
                Text(stringResource(if (url.startsWith("https://t.me/")) Res.string.learn_open_in_telegram else Res.string.learn_official_source))
            }
        }
    }
}

@Composable
private fun ResourceMessage(message: String) {
    EditorialCard(containerColor = MaterialTheme.colorScheme.surfaceVariant) {
        Text(message, Modifier.fillMaxWidth().padding(20.dp), style = MaterialTheme.typography.bodyMedium.merge(contentStyle(message)), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FilterDropdown(
    label: String,
    options: List<Pair<String?, String>>,
    selected: String?,
    modifier: Modifier = Modifier,
    onSelect: (String?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedLabel = options.firstOrNull { it.first == selected }?.second.orEmpty()
    ExposedDropdownMenuBox(expanded, { expanded = it }, modifier) {
        OutlinedTextField(
            value = selectedLabel,
            onValueChange = {}, readOnly = true, singleLine = true,
            label = { Text(label, style = MaterialTheme.typography.bodySmall.merge(contentStyle(label))) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier.menuAnchor().fillMaxWidth().height(56.dp),
            textStyle = MaterialTheme.typography.bodyLarge.merge(contentStyle(selectedLabel)),
        )
        ExposedDropdownMenu(expanded, { expanded = false }) {
            options.forEach { (value, text) -> DropdownMenuItem(text = { Text(text) }, onClick = { onSelect(value); expanded = false }) }
        }
    }
}

private fun categoryLabel(id: String): StringResource = when (id) {
    "magazines" -> Res.string.learn_cat_magazines
    "fle" -> Res.string.learn_cat_fle
    "grammar" -> Res.string.learn_cat_grammar
    "readers" -> Res.string.learn_cat_readers
    "exams" -> Res.string.learn_cat_exams
    "media" -> Res.string.learn_cat_media
    else -> Res.string.learn_cat_sites
}

private fun categoryIcon(id: String): ImageVector = when (id) {
    "magazines" -> Icons.Default.AutoStories
    "fle" -> Icons.Default.School
    "grammar" -> Icons.Default.Spellcheck
    "readers" -> Icons.Default.MenuBook
    "exams" -> Icons.Default.FactCheck
    "media" -> Icons.Default.Headphones
    else -> Icons.Default.Language
}

private fun subcategoryLabel(id: String): StringResource = when (id) {
    "children" -> Res.string.learn_sub_children
    "teen" -> Res.string.learn_sub_teen
    "science" -> Res.string.learn_sub_science
    "exercises" -> Res.string.learn_sub_exercises
    "method" -> Res.string.learn_sub_method
    "grammar" -> Res.string.learn_sub_grammar
    "vocabulary" -> Res.string.learn_sub_vocabulary
    "tef" -> Res.string.learn_sub_tef
    "documentary" -> Res.string.learn_sub_documentary
    "story" -> Res.string.learn_sub_story
    "graded" -> Res.string.learn_sub_graded
    else -> Res.string.learn_sub_magazine
}

/** Telegram post links open an HTML page, not the file, so they go to the Telegram app instead of the downloader. */
internal fun isTelegramLink(url: String): Boolean =
    url.startsWith("https://t.me/") || url.startsWith("https://telegram.me/") || url.startsWith("tg://")
