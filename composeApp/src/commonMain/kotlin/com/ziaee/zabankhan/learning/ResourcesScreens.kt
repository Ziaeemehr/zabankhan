@file:OptIn(ExperimentalLayoutApi::class)

package com.ziaee.zabankhan.learning

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.app.LocalAppContainer
import com.ziaee.zabankhan.data.AppSettings
import com.ziaee.zabankhan.discover.ContentSource
import com.ziaee.zabankhan.discover.ContentSources
import com.ziaee.zabankhan.discover.NewsSource
import com.ziaee.zabankhan.lang.LanguageSpec
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.plan.DoneColor
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.ui.*
import com.ziaee.zabankhan.ui.reader.formatReaderNumber
import com.ziaee.zabankhan.ui.theme.editorialStyle
import com.ziaee.zabankhan.watch.RecentVideo
import com.ziaee.zabankhan.watch.VideoCatalog
import com.ziaee.zabankhan.watch.VideoChannel
import com.ziaee.zabankhan.watch.WatchHistory
import com.ziaee.zabankhan.watch.mergeVideoChannels
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import com.ziaee.zabankhan.ui.IconToggleButton
import com.ziaee.zabankhan.ui.Icon

/** Opens a topic of a level, or the resources page of that level when the topic is null. Set by the app, used by lesson and grammar pages. */
internal val LocalOpenTopic = staticCompositionLocalOf<(level: String, topicId: String?) -> Unit> { { _, _ -> } }

internal class ResourceLinks(
    val openLesson: (DialoguePreviewLesson) -> Unit, val openPath: (String) -> Unit, val openNote: (String) -> Unit,
    val openVideo: (String) -> Unit, val openChannel: (String) -> Unit, val openSource: (String) -> Unit,
)

internal fun uiLocale(settings: AppSettings): String = settings.uiLang.takeUnless { it == "system" } ?: Locale.current.language

private const val GRID_TOPICS = 6
private const val GRID_SITUATIONS = 4
private const val MAX_SEGMENTS = 6
private val iconShape = RoundedCornerShape(11.dp)

/** What this learner has finished; read by every page that lists items. */
private class LearnerStatus(
    val progress: ResourceProgress, val lessonScores: Map<String, Int>, val assessmentScores: Map<String, Int>,
    val allUnlocked: Boolean, val planLevel: String?,
) {
    fun isDone(item: TopicItem) = item.isDone(progress.done, lessonScores)
    /** A finished lesson can always be opened again. */
    fun isLocked(item: TopicItem, unlocked: Set<String>) = item.lesson != null && !allUnlocked && item.lesson.id !in unlocked && !isDone(item)
    fun doneCount(topic: ResourceTopic) = topic.items.count(::isDone)
}

@Composable
private fun rememberStatus(language: LanguageSpec): LearnerStatus? {
    val settings = LocalAppContainer.current.settings
    return remember(settings, language) {
        combine(settings.resourceProgress.state, settings.lessonAnswers.best, settings.recapAnswers.best,
            settings.lessonFeedback.options, settings.dailyPlan.state) { progress, lessons, assessments, feedback, plan ->
            LearnerStatus(progress, lessons, assessments, feedback.unlockLessons, plan.levels[language.code])
        }
    }.collectAsState(null).value
}

@Composable
private fun rememberTopics(language: LanguageSpec, level: String?, locale: String): LevelTopics? = key(language, level, locale) {
    produceState<LevelTopics?>(null) {
        if (level == null) return@produceState
        value = try { loadTopics(language.code, level, locale) }
            catch (error: CancellationException) { throw error } catch (_: Exception) { LevelTopics(emptyList(), null) }
    }.value
}

@Composable
private fun rememberRecentVideos(language: LanguageSpec): List<RecentVideo> {
    val cache = LocalAppContainer.current.cache
    return produceState(emptyList<RecentVideo>(), language) { value = WatchHistory(cache).read(language) }.value
}

@Composable
private fun rememberDirectory(language: LanguageSpec): Result<List<DirectoryRow>>? {
    val channels = LocalAppContainer.current.database.videoChannels()
    return produceState<Result<List<DirectoryRow>>?>(null, language) {
        value = try {
            val own = channels.observe(language.code).first().map { VideoChannel(it.channelId, it.title, it.level, category = it.category, personal = true) }
            Result.success(loadDirectory(language, mergeVideoChannels(VideoCatalog.channels(language), own)))
        } catch (error: CancellationException) { throw error } catch (error: Exception) { Result.failure(error) }
    }.value
}

private fun openLessons(topics: LevelTopics, status: LearnerStatus, language: String, level: String): Set<String> =
    topics.bundle?.pathAccess(language, level, status.lessonScores, status.assessmentScores)?.lessons.orEmpty()

@Composable
private fun ResourcePage(title: String, back: () -> Unit, actions: @Composable RowScope.() -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    MaterialTheme(colorScheme = homeLibraryColors(MaterialTheme.colorScheme)) {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize()) {
                EditorialTopAppBar(title, back, actions = actions)
                content()
            }
        }
    }
}

@Composable
internal fun ResourcesScreen(
    settings: AppSettings, initialLevel: String?, links: ResourceLinks, back: () -> Unit,
    openTopic: (String, String) -> Unit, openAll: (String) -> Unit, openDatasets: () -> Unit,
) {
    val language = Languages.byCode(settings.learningLang.orEmpty()) ?: return
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    val status = rememberStatus(language)
    var chosen by rememberSaveable(language.code) { mutableStateOf(initialLevel?.takeIf { it in learningLevels }) }
    val level = chosen ?: status?.let { it.progress.levels[language.code] ?: it.planLevel ?: learningLevels.first() }
    val topics = rememberTopics(language, level, uiLocale(settings))
    val rows = rememberDirectory(language)?.getOrNull().orEmpty()
    val recent = rememberRecentVideos(language)
    var showAll by rememberSaveable(language.code) { mutableStateOf(false) }
    ResourcePage(stringResource(Res.string.resources_title), back, actions = {
        if (level != null) LevelMenu(level, allowAll = false) { picked ->
            chosen = picked
            scope.launch { container.settings.resourceProgress.setLevel(language.code, requireNotNull(picked)) }
        }
    }) {
        if (status == null || topics == null || level == null) { Loading(); return@ResourcePage }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val unlocked = remember(topics, status) { openLessons(topics, status, language.code, level) }
            val last = topics.topics.firstOrNull { it.id == status.progress.lastTopics[language.code] }
            val next = last?.items?.firstOrNull { !status.isDone(it) && !status.isLocked(it, unlocked) }
            if (last != null && next != null) ContinueCard(last, next, status) { openTopic(level, last.id) }

            Column(Modifier.padding(top = 4.dp)) {
                Heading(stringResource(Res.string.resources_topics))
                Text(stringResource(if (topics.topics.isEmpty()) Res.string.resources_topics_none else Res.string.resources_topics_hint),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val (grammar, situations) = topics.topics.partition { it.grammar }
            val open: (ResourceTopic) -> Unit = { openTopic(level, it.id) }
            if (showAll) {
                listOf(Res.string.resources_situations to situations, Res.string.resources_grammar to grammar).forEach { (title, group) ->
                    if (group.isNotEmpty()) {
                        Text(stringResource(title), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TopicGrid(group, status, open)
                    }
                }
            } else {
                // Unfinished topics first, so the short list moves on with the learner.
                val waiting = situations.sortedBy { status.doneCount(it) == it.items.size }
                val waitingGrammar = grammar.sortedBy { status.doneCount(it) == it.items.size }
                val first = waiting.take(if (grammar.isEmpty()) GRID_TOPICS else GRID_SITUATIONS)
                TopicGrid(first + waitingGrammar.take(GRID_TOPICS - first.size), status, open)
            }
            if (topics.topics.size > GRID_TOPICS) TextButton({ showAll = !showAll }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(if (showAll) Res.string.resources_topics_fewer else Res.string.resources_topics_all))
            }

            if (rows.isNotEmpty()) EditorialCard {
                Column(Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
                    val follow = remember(rows, level) { followSuggestions(rows, level) }
                    Column(Modifier.padding(horizontal = 16.dp)) {
                        Heading(stringResource(Res.string.resources_follow))
                        Text(stringResource(Res.string.resources_follow_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    follow.forEach { row ->
                        DirectoryRowView(row, uiLocale(settings), recent, links, detailed = true)
                        HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    }
                    TextButton({ openAll(level) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text(stringResource(Res.string.resources_all_level, level))
                    }
                }
            }
            EditorialCard(onClick = openDatasets) {
                ListRow(Icons.Default.CollectionsBookmark, stringResource(Res.string.home_shortcut_datasets),
                    listOf(stringResource(Res.string.resources_datasets_support)), external = false)
            }
        }
    }
}

@Composable
internal fun TopicScreen(settings: AppSettings, level: String, topicId: String, links: ResourceLinks, back: () -> Unit, openAll: (String) -> Unit) {
    val language = Languages.byCode(settings.learningLang.orEmpty()) ?: return
    val prefs = LocalAppContainer.current.settings.resourceProgress
    val scope = rememberCoroutineScope()
    val status = rememberStatus(language)
    val topics = rememberTopics(language, level, uiLocale(settings))
    val recent = rememberRecentVideos(language)
    val topic = topics?.topics?.firstOrNull { it.id == topicId }
    LaunchedEffect(topic?.id) { if (topic != null) prefs.setLastTopic(language.code, topic.id) }
    ResourcePage(topic?.title.orEmpty(), back, actions = {
        Text(level, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.titleSmall)
    }) {
        if (status == null || topics == null) { Loading(); return@ResourcePage }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (topic == null) {
                Text(stringResource(Res.string.resources_topic_missing), style = MaterialTheme.typography.bodyLarge)
            } else {
                val done = status.doneCount(topic)
                EditorialCard(containerColor = MaterialTheme.colorScheme.secondaryContainer) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(stringResource(Res.string.resources_progress, formatReaderNumber(done), formatReaderNumber(topic.items.size)), style = MaterialTheme.typography.titleSmall)
                        ProgressBar(done, topic.items.size)
                    }
                }
                val unlocked = remember(topics, status) { openLessons(topics, status, language.code, level) }
                val (locked, open) = topic.items.partition { status.isLocked(it, unlocked) }
                open.forEach { item ->
                    TopicItemCard(item, status.isDone(item), recent.any { it.videoId == item.videoId && it.positionMs > 0 }, links) {
                        scope.launch { prefs.setDone(item.key, it) }
                    }
                }
                if (locked.isNotEmpty()) LockedLessonsCard(locked) { links.openPath(level) }
            }
            TextButton({ openAll(level) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(Res.string.resources_all_level, level)) }
        }
    }
}

@Composable
internal fun AllResourcesScreen(
    settings: AppSettings, initialLevel: String?, links: ResourceLinks, back: () -> Unit,
    importPdf: () -> Unit, importPdfLink: suspend (String) -> Long, openPdf: (Long) -> Unit,
) {
    val language = Languages.byCode(settings.learningLang.orEmpty()) ?: return
    val result = rememberDirectory(language)
    val recent = rememberRecentVideos(language)
    val locale = uiLocale(settings)
    var level by rememberSaveable(language.code) { mutableStateOf(initialLevel?.takeIf { it in learningLevels }) }
    var query by rememberSaveable(language.code) { mutableStateOf("") }
    var kindName by rememberSaveable(language.code) { mutableStateOf<String?>(null) }
    var openSeries by rememberSaveable(language.code) { mutableStateOf<String?>(null) }
    var pdfMenu by remember { mutableStateOf(false) }
    var linkDialog by rememberSaveable { mutableStateOf(false) }
    val kind = kindName?.let(DirectoryKind::valueOf)
    if (linkDialog) PdfLinkDialog(importPdfLink, openPdf) { linkDialog = false }
    ResourcePage(stringResource(Res.string.resources_all), back, actions = {
        Box {
            EditorialIconButton({ pdfMenu = true }, Icons.Default.Add, stringResource(Res.string.resources_add_pdf))
            EditorialActionMenu(pdfMenu, { pdfMenu = false }) {
                DropdownMenuItem({ Text(stringResource(Res.string.pdf_import)) }, { pdfMenu = false; importPdf() })
                DropdownMenuItem({ Text(stringResource(Res.string.learn_import_pdf_link)) }, { pdfMenu = false; linkDialog = true })
            }
        }
        LevelMenu(level, allowAll = true) { level = it }
    }) {
        if (result == null) { Loading(); return@ResourcePage }
        val rows = result.getOrNull().orEmpty()
        val shown = remember(rows, query, level, kind) { filterDirectory(rows, query, level, kind) }
        val (books, others) = shown.partition { it.kind == DirectoryKind.BOOKS }
        val series = remember(books) { books.groupBy { it.series }.entries.sortedBy { foldForSearch(it.key) } }
        // A heading stands for a series of several files; one file needs none.
        val entries: List<Pair<String, DirectoryRow?>> = others.map { it.id to it } + series.flatMap { (name, files) ->
            if (files.size == 1) listOf(files.single().id to files.single())
            else listOf(name to null) + if (openSeries == name) files.map { it.id to it } else emptyList()
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(14.dp)) {
            item {
                Column(Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    EditorialSearchEntry(query, { query = it }, hint = stringResource(Res.string.resources_search), showFloatingLabel = false)
                    val kinds = remember(rows) { DirectoryKind.entries.filter { kind -> rows.any { it.kind == kind } } }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(kind == null, { kindName = null }, { Text(stringResource(Res.string.learn_filter_all)) })
                        kinds.forEach { FilterChip(kind == it, { kindName = it.name }, { Text(stringResource(kindLabel(it))) }) }
                    }
                    if (books.any { it.isTelegram } && (kind == DirectoryKind.BOOKS || query.isNotBlank())) {
                        Text(stringResource(Res.string.learn_telegram_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (entries.isEmpty()) Text(stringResource(when {
                        result.isFailure -> Res.string.learn_catalog_error
                        rows.isEmpty() -> Res.string.learn_catalog_empty
                        else -> Res.string.learn_no_matches
                    }), style = MaterialTheme.typography.bodyMedium)
                }
            }
            itemsIndexed(entries, key = { _, entry -> entry.first }) { index, (name, row) ->
                val top = if (index == 0) 18.dp else 0.dp
                val bottom = if (index == entries.lastIndex) 18.dp else 0.dp
                Surface(shape = RoundedCornerShape(top, top, bottom, bottom), color = MaterialTheme.colorScheme.surface) {
                    Column {
                        if (row != null) DirectoryRowView(row, locale, recent, links, detailed = false, nested = openSeries == row.series && row.kind == DirectoryKind.BOOKS)
                        else SeriesRow(name, series.first { it.key == name }.value.size, openSeries == name) { openSeries = name.takeUnless { it == openSeries } }
                        if (index != entries.lastIndex) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.Loading() = Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }

@Composable
private fun Heading(text: String) = Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

@Composable
private fun LevelMenu(level: String?, allowAll: Boolean, pick: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val all = stringResource(Res.string.learn_filter_all)
    Box(Modifier.padding(horizontal = 8.dp)) {
        Surface({ open = true }, shape = CircleShape, color = MaterialTheme.colorScheme.surfaceVariant) {
            Row(Modifier.heightIn(min = 40.dp).padding(start = 14.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (level == null) all else stringResource(Res.string.resources_level, level), style = MaterialTheme.typography.titleSmall)
                Icon(Icons.Default.ArrowDropDown, null)
            }
        }
        EditorialActionMenu(open, { open = false }) {
            (if (allowAll) listOf(null) + learningLevels else learningLevels).forEach { value ->
                DropdownMenuItem({ Text(value ?: all) }, { open = false; pick(value) },
                    trailingIcon = if (value == level) ({ Icon(Icons.Default.Check, null) }) else null)
            }
        }
    }
}

@Composable
private fun doneInk() = if (MaterialTheme.colorScheme.surface.luminance() < .5f) Color(0xFF8CCBC4) else DoneColor

/** One part per item while they can still be told apart, else a plain bar. */
@Composable
private fun ProgressBar(done: Int, total: Int) {
    val track = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .22f)
    val height = Modifier.height(6.dp)
    if (total <= MAX_SEGMENTS) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(total) { Box(height.weight(1f).clip(CircleShape).background(if (it < done) doneInk() else track)) }
    } else Box(height.fillMaxWidth().clip(CircleShape).background(track)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(done / total.toFloat()).background(doneInk()))
    }
}

/** Names in the learned language keep their own direction but start at the same edge as the rest of the row. */
@Composable
private fun edgeStyle(text: String, base: TextStyle, title: Boolean = false): TextStyle = base.copy(
    fontFamily = (if (title) editorialStyle(text) else contentStyle(text)).fontFamily ?: base.fontFamily,
    fontWeight = if (title) FontWeight.SemiBold else base.fontWeight, textDirection = TextDirection.Content,
    textAlign = if (LocalLayoutDirection.current == LayoutDirection.Rtl) TextAlign.Right else TextAlign.Left,
)

@Composable
private fun ContinueCard(topic: ResourceTopic, next: TopicItem, status: LearnerStatus, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    EditorialCard(onClick = open, containerColor = colors.primary) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val done = stringResource(Res.string.resources_continue, topic.title, formatReaderNumber(status.doneCount(topic)), formatReaderNumber(topic.items.size))
                Text(isolateLtrRuns(done), style = MaterialTheme.typography.bodySmall, color = colors.onPrimary)
                Text(next.title, style = edgeStyle(next.title, MaterialTheme.typography.titleMedium, title = true), color = colors.onPrimary)
                Text(stringResource(itemLabel(next.kind)), style = MaterialTheme.typography.bodySmall, color = colors.onPrimary)
            }
            Icon(itemIcon(next.kind), null, Modifier.size(32.dp), tint = colors.onPrimary)
        }
    }
}

@Composable
private fun TopicGrid(topics: List<ResourceTopic>, status: LearnerStatus, open: (ResourceTopic) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        topics.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                pair.forEach { topic ->
                    val done = status.doneCount(topic)
                    val total = topic.items.size
                    EditorialCard(Modifier.weight(1f).fillMaxHeight(), onClick = { open(topic) }) {
                        Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.SpaceBetween) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                TintedIcon(topicIcon(topic.icon), topicTint(topic.icon), 36)
                                Column(Modifier.weight(1f)) {
                                    Text(topic.title, style = edgeStyle(topic.title, MaterialTheme.typography.titleSmall, title = true))
                                    Text(when (done) {
                                        0 -> stringResource(Res.string.resources_items, formatReaderNumber(total))
                                        total -> stringResource(Res.string.resources_finished)
                                        else -> stringResource(Res.string.resources_done_of, formatReaderNumber(done), formatReaderNumber(total))
                                    }, style = MaterialTheme.typography.bodySmall, color = if (done == total) doneInk() else MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            ProgressBar(done, total)
                        }
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun TintedIcon(icon: ImageVector, tint: Color, size: Int = 40) = Box(
    Modifier.size(size.dp).clip(iconShape).background(tint.copy(alpha = .13f)), contentAlignment = Alignment.Center,
) { Icon(icon, null, Modifier.size((size / 2).dp), tint = tint) }

@Composable
private fun TopicItemCard(item: TopicItem, done: Boolean, halfWatched: Boolean, links: ResourceLinks, setDone: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val uriHandler = LocalUriHandler.current
    EditorialCard {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (done) Box(Modifier.size(40.dp).clip(iconShape).background(DoneColor), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Check, null, tint = Color.White)
                } else TintedIcon(itemIcon(item.kind), colors.primary)
                Column(Modifier.weight(1f)) {
                    Text(item.title, style = edgeStyle(item.title, MaterialTheme.typography.titleSmall, title = true))
                    val state = if (done) Res.string.resources_finished else if (halfWatched) Res.string.resources_half_watched else null
                    val details = listOfNotNull(stringResource(itemLabel(item.kind)), item.channel, state?.let { stringResource(it) }).joinToString(" · ")
                    Text(isolateLtrRuns(details), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
            }
            item.why?.let { Text(isolateLtrRuns(it), style = edgeStyle(it, MaterialTheme.typography.bodyMedium)) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                val label = when {
                    done -> Res.string.resources_again
                    item.kind == TopicItemKind.LESSON -> Res.string.resources_open_lesson
                    item.kind == TopicItemKind.NOTE -> Res.string.resources_open_note
                    item.kind == TopicItemKind.VIDEO -> if (halfWatched) Res.string.resources_watch_more else Res.string.resources_watch
                    else -> Res.string.resources_open_link
                }
                val open = {
                    when {
                        item.lesson != null -> links.openLesson(item.lesson)
                        item.noteId != null -> links.openNote(item.noteId)
                        item.videoId != null -> links.openVideo(item.videoId)
                        else -> { runCatching { uriHandler.openUri(requireNotNull(item.url)) }; Unit }
                    }
                }
                val size = Modifier.weight(1f).heightIn(min = 44.dp)
                if (halfWatched && !done) Button(open, size) { Text(stringResource(label)) }
                else OutlinedButton(open, size, border = BorderStroke(1.dp, colors.outlineVariant)) { Text(stringResource(label)) }
                // Lessons are finished by their questions, not by hand.
                if (item.lesson == null) TextButton({ setDone(!done) }, Modifier.heightIn(min = 44.dp)) {
                    Text(stringResource(if (done) Res.string.resources_unmark else Res.string.resources_mark_done), color = if (done) colors.onSurfaceVariant else doneInk())
                }
            }
        }
    }
}

/** Lessons that the path has not reached; one card, so that they do not bury what can be done now. */
@Composable
private fun LockedLessonsCard(lessons: List<TopicItem>, openPath: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    EditorialCard {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                TintedIcon(Icons.Default.Lock, colors.onSurfaceVariant)
                Column(Modifier.weight(1f)) {
                    Text(stringResource(Res.string.resources_locked_title), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(Res.string.resources_lesson_locked), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
            }
            lessons.forEach { Text(it.title, Modifier.fillMaxWidth(), style = edgeStyle(it.title, MaterialTheme.typography.bodyMedium, title = true)) }
            OutlinedButton(openPath, Modifier.fillMaxWidth().heightIn(min = 44.dp), border = BorderStroke(1.dp, colors.outlineVariant)) {
                Text(stringResource(Res.string.resources_open_path))
            }
        }
    }
}

@Composable
private fun SeriesRow(name: String, count: Int, open: Boolean, toggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = toggle).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        TintedIcon(Icons.Default.AutoStories, MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f)) {
            Text(name, style = edgeStyle(name, MaterialTheme.typography.titleSmall, title = true))
            Text(stringResource(Res.string.resources_kind_books) + " · " + stringResource(Res.string.resources_items, formatReaderNumber(count)),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** "A2–B2" would be turned around inside Persian text. */
@Composable
private fun levelRange(level: String): String = level.split('–').let { ends ->
    if (ends.size == 2) stringResource(Res.string.resources_level_range, ends[0], ends[1]) else level
}

/** [detailed] adds why the source is worth it; the long list keeps to one line of facts. */
@Composable
private fun DirectoryRowView(row: DirectoryRow, locale: String, recent: List<RecentVideo>, links: ResourceLinks, detailed: Boolean, nested: Boolean = false) {
    val uriHandler = LocalUriHandler.current
    val watched = if (row.channelId != null) recent.count { it.channel == row.title } else 0
    val external = row.channelId == null && row.source == null && row.videoId == null
    val facts = listOfNotNull(
        stringResource(kindLabel(row.kind)).takeUnless { nested }, row.level?.let { levelRange(it) }, row.fileInfo?.let { "\u2066$it\u2069" },
        if (watched > 0) stringResource(Res.string.resources_videos_watched, formatReaderNumber(watched)) else null,
        when {
            row.isTelegram -> stringResource(Res.string.resources_in_telegram).takeUnless { nested }
            external -> stringResource(Res.string.resources_in_browser)
            row.source != null -> stringResource(Res.string.resources_in_app)
            else -> null
        },
    ).joinToString(" · ") { isolateLtrRuns(it) }
    val why = if (!detailed) null else row.source?.let { stringResource(sourceDescription(it)) } ?: row.descriptions[locale] ?: row.descriptions["en"]
    Box(Modifier.fillMaxWidth().clickable(role = Role.Button) {
        when {
            row.channelId != null -> links.openChannel(row.channelId)
            row.source != null -> links.openSource(row.source.id)
            row.videoId != null -> links.openVideo(row.videoId)
            row.url != null -> runCatching { uriHandler.openUri(row.url) }
        }
    }) { ListRow(directoryIcon(row).takeUnless { nested }, row.title, listOfNotNull(why, facts), external) }
}

@Composable
private fun ListRow(icon: ImageVector?, title: String, lines: List<String>, external: Boolean) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (icon != null) TintedIcon(icon, colors.primary) else Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = edgeStyle(title, MaterialTheme.typography.titleSmall, title = true))
            lines.forEach { Text(isolateLtrRuns(it), style = edgeStyle(it, MaterialTheme.typography.bodySmall), color = colors.onSurfaceVariant) }
        }
        Icon(if (external) Icons.AutoMirrored.Filled.OpenInNew else Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(20.dp), tint = colors.onSurfaceVariant)
    }
}

/** Videos about [noteId] with their finished marks, for the end of a grammar note. */
@Composable
internal fun NoteVideosSection(language: String, noteId: String, level: String) {
    val videos by produceState(emptyList<TopicItem>(), language, noteId) {
        value = try { videosForNotes(listOf(noteId), loadNoteVideos(language), limit = 2) }
            catch (error: CancellationException) { throw error } catch (_: Exception) { emptyList() }
    }
    if (videos.isEmpty()) return
    val container = LocalAppContainer.current
    val progress by container.settings.resourceProgress.state.collectAsState(ResourceProgress())
    val scope = rememberCoroutineScope()
    val openTopic = LocalOpenTopic.current
    val colors = MaterialTheme.colorScheme
    EditorialCard {
        Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
            Box(Modifier.padding(horizontal = 16.dp)) { Heading(stringResource(Res.string.resources_related_videos)) }
            videos.forEach { item ->
                val done = item.key in progress.done
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { container.watchRequests.tryEmit(requireNotNull(item.videoId) to 0L) }
                    .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TintedIcon(Icons.Default.PlayCircle, colors.primary)
                    Column(Modifier.weight(1f)) {
                        Text(item.title, style = edgeStyle(item.title, MaterialTheme.typography.titleSmall, title = true))
                        item.channel?.let { Text(it, style = edgeStyle(it, MaterialTheme.typography.bodySmall), color = colors.onSurfaceVariant) }
                    }
                    IconToggleButton(done, { scope.launch { container.settings.resourceProgress.setDone(item.key, it) } }) {
                        Icon(if (done) Icons.Default.CheckCircle else Icons.Default.CheckCircleOutline,
                            stringResource(if (done) Res.string.resources_unmark else Res.string.resources_mark_done),
                            tint = if (done) doneInk() else colors.onSurfaceVariant)
                    }
                }
            }
            TextButton({ openTopic(level, grammarTopicId(noteId)) }, Modifier.padding(horizontal = 8.dp).heightIn(min = 48.dp)) {
                Text(stringResource(Res.string.resources_related_more))
            }
        }
    }
}

private fun sourceDescription(source: ContentSource): StringResource {
    val easy = ContentSources.isEasy(source)
    return when {
        source.id == "wikisource" -> Res.string.resources_wikisource
        source is NewsSource -> if (easy) Res.string.resources_news_easy else Res.string.resources_news_full
        else -> if (easy) Res.string.resources_wiki_easy else Res.string.resources_wiki_full
    }
}

private fun kindLabel(kind: DirectoryKind) = when (kind) {
    DirectoryKind.VIDEO -> Res.string.resources_kind_video
    DirectoryKind.READING -> Res.string.resources_kind_reading
    DirectoryKind.WEBSITE -> Res.string.resources_kind_website
    DirectoryKind.PODCAST -> Res.string.resources_kind_podcast
    DirectoryKind.BOOKS -> Res.string.resources_kind_books
}

private fun directoryIcon(row: DirectoryRow) = when (row.kind) {
    DirectoryKind.VIDEO -> Icons.Default.PlayCircle
    DirectoryKind.READING -> if (row.source is NewsSource) Icons.Default.Newspaper else Icons.Default.MenuBook
    DirectoryKind.WEBSITE -> Icons.Default.Language
    DirectoryKind.PODCAST -> Icons.Default.Headphones
    DirectoryKind.BOOKS -> Icons.Default.AutoStories
}

private fun itemLabel(kind: TopicItemKind) = when (kind) {
    TopicItemKind.LESSON -> Res.string.resources_kind_lesson
    TopicItemKind.NOTE -> Res.string.resources_kind_note
    TopicItemKind.VIDEO -> Res.string.resources_kind_video
    TopicItemKind.WEBSITE -> Res.string.resources_kind_website
    TopicItemKind.READING -> Res.string.resources_kind_reading
    TopicItemKind.PODCAST -> Res.string.resources_kind_podcast
}

private fun itemIcon(kind: TopicItemKind) = when (kind) {
    TopicItemKind.LESSON -> Icons.Default.School
    TopicItemKind.NOTE -> Icons.Default.Spellcheck
    TopicItemKind.VIDEO -> Icons.Default.PlayCircle
    TopicItemKind.WEBSITE -> Icons.Default.Language
    TopicItemKind.READING -> Icons.Default.MenuBook
    TopicItemKind.PODCAST -> Icons.Default.Headphones
}

private fun topicIcon(id: String) = when (id) {
    "people" -> Icons.Default.People
    "food" -> Icons.Default.Restaurant
    "shopping" -> Icons.Default.ShoppingCart
    "travel" -> Icons.Default.Train
    "work" -> Icons.Default.Work
    "day" -> Icons.Default.WbSunny
    "calendar" -> Icons.Default.CalendarMonth
    "home" -> Icons.Default.House
    "culture" -> Icons.Default.Palette
    "health" -> Icons.Default.LocalHospital
    "parcel" -> Icons.Default.Email
    "study" -> Icons.Default.School
    "news" -> Icons.Default.Newspaper
    "city" -> Icons.Default.LocationCity
    "weather" -> Icons.Default.Cloud
    "feelings" -> Icons.Default.Favorite
    else -> Icons.Default.Spellcheck
}

@Composable
private fun topicTint(id: String): Color {
    val dark = MaterialTheme.colorScheme.surface.luminance() < .5f
    fun tone(day: Long, night: Long) = Color(if (dark) night else day)
    return when (id) {
        "shopping", "work", "home", "parcel" -> tone(0xFF914D19, 0xFFFFD093)
        "food", "feelings", "health" -> tone(0xFF963F60, 0xFFFFC0D9)
        "culture", "people", "study" -> tone(0xFF7248A5, 0xFFDEC4FF)
        "grammar" -> doneInk()
        else -> tone(0xFF365D9D, 0xFFBDD3FF)
    }
}
