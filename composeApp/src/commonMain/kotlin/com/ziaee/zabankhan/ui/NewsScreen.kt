package com.ziaee.zabankhan.ui

import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material3.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import io.ktor.client.request.get
import io.ktor.client.statement.readRawBytes
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.decodeToImageBitmap
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.app.AppViewModel
import com.ziaee.zabankhan.data.AppSettings
import com.ziaee.zabankhan.data.TextDocument
import com.ziaee.zabankhan.discover.*
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.resources.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

// Ported from French Reader's ui/home/NewsScreen.kt; headlines come from the learning language's ContentSources.

data class Headline(val item: NewsItem, val source: NewsSource)

private fun personalizeNews(headlines: List<Headline>, rawKeywords: String, onlyMatching: Boolean): List<Headline> {
    val keywords = rawKeywords.split(',', '\n').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
    if (keywords.isEmpty()) return headlines
    val (matching, other) = headlines.partition { h -> keywords.any((h.item.title + " " + h.item.snippet).lowercase()::contains) }
    return when { onlyMatching -> matching; else -> matching + other }
}

/** Merged headlines of every news source of a language; [failed] counts sources that could not be refreshed. */
internal data class NewsLoad(val headlines: List<Headline>, val failed: Int)

internal suspend fun loadNews(sources: List<NewsSource>, fetch: suspend (NewsSource) -> List<NewsItem>): NewsLoad = coroutineScope {
    val results = sources.map { source ->
        async {
            try { fetch(source).map { Headline(it, source) } }
            catch (e: CancellationException) { throw e } catch (_: Exception) { null }
        }
    }.awaitAll()
    val bySource = results.filterNotNull()
    val merged = mergeHeadlines(*bySource.map { list -> list.map { it.item } }.toTypedArray(), limit = 50)
    // mergeHeadlines keeps the first copy of a duplicate link, so its source wins too.
    val sourceOf = bySource.flatten().distinctBy { normalizeArticleUrl(it.item.link) }.associate { normalizeArticleUrl(it.item.link) to it.source }
    NewsLoad(merged.mapNotNull { item -> sourceOf[normalizeArticleUrl(item.link)]?.let { Headline(item, it) } }, results.count { it == null })
}

/** The external key Discover also uses, so an article saved from either screen is found again. */
internal fun newsExternalKey(lang: String, url: String) = "discover:$lang:${normalizeArticleUrl(url)}"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewsScreen(vm: AppViewModel, settings: AppSettings, onBack: () -> Unit, onOpenText: (Long) -> Unit) {
    val lang = requireNotNull(settings.learningLang)
    val spec = requireNotNull(Languages.byCode(lang))
    val sources = remember(spec) { ContentSources.forLanguage(spec).filterIsInstance<NewsSource>() }
    var refresh by remember { mutableIntStateOf(0) }
    var isRefreshing by remember { mutableStateOf(true) }
    var load by remember(lang) { mutableStateOf(NewsLoad(emptyList(), 0)) }
    var selected by remember { mutableStateOf<Headline?>(null) }
    var existingId by remember { mutableStateOf<Long?>(null) }
    var importing by remember { mutableStateOf(false) }
    var previewError by remember { mutableStateOf(false) }
    var category by remember(lang) { mutableStateOf(settings.newsCategories[lang] ?: "all") }
    var keywords by remember(lang) { mutableStateOf(settings.newsKeywords[lang].orEmpty()) }
    var categoryMenu by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val http = vm.container.http
    LaunchedEffect(lang, refresh) {
        isRefreshing = true
        val stored = vm.container.database.headlines().getRecent(lang, 100).mapNotNull { row ->
            val source = sources.firstOrNull { it.id == row.sourceId } ?: return@mapNotNull null
            Headline(NewsItem(row.title, row.snippet, row.articleUrl, row.externalId, row.publishedAtMs, row.imageUrl), source)
        }
        load = load.copy(headlines = stored)
        val fresh = loadNews(sources) { source ->
            val items = NewsFetcher(http).fetchItems(source.feedUrl, 25)
            vm.container.database.headlines().replaceSource(lang, source.id, items.map { item ->
                com.ziaee.zabankhan.data.HeadlineEntity(source.id, source.name, item.guid, item.title, item.snippet, item.link,
                    item.imageUrl, item.publishedAtMs, com.ziaee.zabankhan.data.nowMs(), lang)
            })
            items
        }
        load = if (fresh.headlines.isEmpty() && fresh.failed > 0) NewsLoad(stored, fresh.failed) else fresh
        isRefreshing = false
    }
    LaunchedEffect(selected) {
        existingId = selected?.let { vm.container.texts.getByExternalKey(newsExternalKey(lang, it.item.link))?.id }
    }
    Column(Modifier.fillMaxSize()) {
        EditorialTopAppBar(stringResource(Res.string.home_section_today_news), onBack)
        if (sources.isEmpty()) {
            val language = languageName(spec)
            EditorialEmptyState(Icons.Default.Newspaper, stringResource(Res.string.news_no_sources_title, language),
                stringResource(Res.string.news_no_sources_body), Modifier.fillMaxSize())
            return@Column
        }
        val visible = personalizeNews(load.headlines.filter { category == "all" || category in it.source.categories }, keywords, settings.newsOnlyMatching)
        PullToRefreshBox(isRefreshing = isRefreshing, onRefresh = { refresh++ }, modifier = Modifier.fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item { Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)) {
                    Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    val categories = (listOf("all") + sources.flatMap { it.categories }).distinct()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box {
                            AssistChip(onClick = { categoryMenu = true }, label = { Text(category) },
                                leadingIcon = { Icon(Icons.Default.Newspaper, null, Modifier.size(18.dp)) })
                            EditorialActionMenu(expanded = categoryMenu, onDismissRequest = { categoryMenu = false }) {
                                categories.forEach { value -> DropdownMenuItem(text = { Text(value) },
                                    leadingIcon = { if (category == value) Icon(Icons.Default.Check, null) }, onClick = {
                                    category = value; categoryMenu = false; scope.launch { vm.container.settings.setNewsCategory(lang, value) }
                                }) }
                            }
                        }
                    }
                    OutlinedTextField(keywords, { value -> keywords = value; scope.launch { vm.container.settings.setNewsKeywords(lang, value) } },
                        modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
                        label = { Text(stringResource(Res.string.batch_e_news_keywords)) })
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(settings.newsOnlyMatching, { value -> scope.launch { vm.container.settings.setNewsOnlyMatching(value) } })
                        Text(stringResource(Res.string.batch_e_news_only_matching))
                    }
                } } }
                item { NewsStatus(load.failed > 0 && load.headlines.isNotEmpty(), !isRefreshing && load.headlines.isEmpty(), { refresh++ }) }
                items(visible, key = { it.source.id + it.item.guid }) { headline ->
                    NewsHeadlineCard(headline, http, onClick = { previewError = false; selected = headline })
                }
            }
        }
    }
    selected?.let { headline ->
        NewsPreviewSheet(
            headline = headline, image = rememberNewsImage(headline, http), isImporting = importing, hasError = previewError, isAlreadyDownloaded = existingId != null,
            onDownloadOrOpen = {
                scope.launch {
                    importing = true; previewError = false
                    try {
                        val id = existingId ?: run {
                            val body = ArticleExtractor.extract(http.contentGet(headline.item.link))
                            check(!body.isNullOrBlank()) { "No article text" }
                            val document = TextDocument(lang = lang, title = headline.item.title, body = body,
                                sourceUrl = headline.item.link, sourceName = headline.source.name, externalKey = newsExternalKey(lang, headline.item.link))
                            val documentId = vm.container.texts.insert(document)
                            // French Reader ArticleImportRepository.persistImage: image failure never loses the article.
                            headline.item.imageUrl?.let { url ->
                                val relative = com.ziaee.zabankhan.images.ArticleImageStore(http).downloadAndStore(documentId, url)
                                if (relative != null) vm.container.texts.update(document.copy(id = documentId,
                                    imagePath = "${com.ziaee.zabankhan.pdf.AppFiles.filesDir}/$relative"))
                            }
                            documentId
                        }
                        selected = null
                        onOpenText(id)
                    } catch (e: CancellationException) { throw e } catch (_: Exception) { previewError = true }
                    finally { importing = false }
                }
            },
            onDismiss = { if (!importing) selected = null },
        )
    }
}

private val newsTints = listOf(Color(0xFF2E5A88), Color(0xFFB5562F), Color(0xFF3F7D5C), Color(0xFF7A4E9C), Color(0xFFA8325E))

/** The feed image, or null while it loads, when the feed has none, or when it cannot be loaded. */
@Composable
internal fun rememberNewsImage(headline: Headline, http: io.ktor.client.HttpClient): ImageBitmap? {
    val image by produceState<ImageBitmap?>(null, headline.item.imageUrl) {
        val url = headline.item.imageUrl ?: return@produceState
        value = withContext(Dispatchers.IO) {
            try {
                val response = http.get(url)
                val length = response.headers[HttpHeaders.ContentLength]?.toLongOrNull() ?: 0L
                if (response.status.value !in 200..299 || length > 3_000_000) null
                else response.readRawBytes().takeIf { it.size <= 3_000_000 }?.decodeToImageBitmap()
            } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
        }
    }
    return image
}

/** Card with the feed thumbnail; a colored source tile stands in when the feed has no image or it fails to load. */
@Composable
private fun NewsHeadlineCard(headline: Headline, http: io.ktor.client.HttpClient, onClick: () -> Unit) {
    val tint = newsTints[(headline.source.id.hashCode() and Int.MAX_VALUE) % newsTints.size]
    val image = rememberNewsImage(headline, http)
    ElevatedCard(onClick = onClick, shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            Box(Modifier.width(5.dp).fillMaxHeight().background(tint))
            Row(Modifier.weight(1f).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(84.dp).clip(RoundedCornerShape(14.dp))
                    .background(Brush.linearGradient(listOf(tint, tint.copy(alpha = 0.55f)))), contentAlignment = Alignment.Center) {
                    val bitmap = image
                    if (bitmap != null) Image(bitmap, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    else Icon(Icons.Default.Newspaper, null, Modifier.size(34.dp), tint = Color.White)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Surface(shape = RoundedCornerShape(50), color = tint.copy(alpha = 0.14f)) {
                        Text(headline.source.name, Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall, color = tint, fontWeight = FontWeight.Bold)
                    }
                    Text(headline.item.title, Modifier.fillMaxWidth(),
                        style = MaterialTheme.typography.titleSmall.merge(contentStyle(headline.item.title)),
                        fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    if (headline.item.snippet.isNotBlank()) Text(headline.item.snippet, Modifier.fillMaxWidth(),
                        style = MaterialTheme.typography.bodySmall.merge(contentStyle(headline.item.snippet)),
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
