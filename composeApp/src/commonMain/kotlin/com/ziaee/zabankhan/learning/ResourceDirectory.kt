package com.ziaee.zabankhan.learning

import com.ziaee.zabankhan.discover.ContentSource
import com.ziaee.zabankhan.discover.ContentSources
import com.ziaee.zabankhan.lang.LanguageSpec
import com.ziaee.zabankhan.watch.VideoChannel
import com.ziaee.zabankhan.watch.YoutubeUrl
import com.ziaee.zabankhan.watch.videoLevelOverlaps

/** In the order in which the page lists them. */
internal enum class DirectoryKind { VIDEO, READING, WEBSITE, PODCAST, BOOKS }

/** One row of "All resources". Rows of one [series] of [DirectoryKind.BOOKS] are shown under one heading. */
internal data class DirectoryRow(
    val id: String, val kind: DirectoryKind, val title: String, val level: String?, val series: String = title,
    val descriptions: Map<String, String> = emptyMap(), val searchText: String = title, val fileInfo: String? = null,
    val channelId: String? = null, val source: ContentSource? = null, val videoId: String? = null, val url: String? = null,
) {
    val isTelegram get() = url?.let(::isTelegramLink) == true
    /** Whole channels and sites, as opposed to one video or text. */
    val isCollection get() = channelId != null || source != null || kind == DirectoryKind.WEBSITE
}

private fun levelText(levels: List<String>): String? = when (levels.size) {
    0 -> null
    1 -> levels.single()
    else -> levels.sorted().let { "${it.first()}–${it.last()}" }
}

internal fun VideoChannel.toRow() = DirectoryRow(
    "channel:$channelId", DirectoryKind.VIDEO, title, level, descriptions = description, channelId = channelId,
    searchText = listOf(title, category).plus(description.values).joinToString(" "),
)

internal fun ContentSource.toRow() =
    DirectoryRow("source:$id", DirectoryKind.READING, name, ContentSources.level(this), source = this)

internal fun ResourceItem.toRow(): DirectoryRow? {
    val link = url ?: return null
    val kind = when {
        isTelegramLink(link) || category in setOf("magazines", "readers", "fle", "grammar", "exams") -> DirectoryKind.BOOKS
        category == "sites" -> DirectoryKind.WEBSITE
        else -> if (toKeepCandidate()?.kind == KeepKind.VIDEO) DirectoryKind.VIDEO else DirectoryKind.PODCAST
    }
    return DirectoryRow(
        id, kind, title, levelText(levels), series, descriptions, url = link,
        searchText = listOf(title, series, category, subcategory.orEmpty()).plus(descriptions.values).joinToString(" "),
        fileInfo = listOfNotNull(sizeBytes?.let(::formatResourceSize), date).joinToString(" · ").ifEmpty { null },
    )
}

private fun KeepCandidate.toRow() = DirectoryRow(
    id, when (kind) {
        KeepKind.VIDEO -> DirectoryKind.VIDEO
        KeepKind.PODCAST -> DirectoryKind.PODCAST
        KeepKind.WEBSITE -> DirectoryKind.WEBSITE
        KeepKind.READING, KeepKind.TELEGRAM -> DirectoryKind.READING
    }, title, levelText(levels), descriptions = listOfNotNull(whyFa?.let { "fa" to it }, whyEn?.let { "en" to it }).toMap(),
    searchText = listOfNotNull(title, whyFa, whyEn).plus(tags).joinToString(" "),
    videoId = if (kind == KeepKind.VIDEO) YoutubeUrl.videoId(url) else null, url = url,
)

internal suspend fun loadDirectory(language: LanguageSpec, channels: List<VideoChannel>): List<DirectoryRow> {
    val links = (LocalLearningResources.fromJson(learningFile("resources.json")).browse(language.code) +
        LocalLearningResources.fromJson(learningFile("suggested-links.json")).entries(language.code)).map { it.toItem() }
    val books = language.channelCatalogFile?.let { parseChannelCatalog(learningFile(it)) }.orEmpty()
    return (channels.map { it.toRow() } + ContentSources.forLanguage(language).map { it.toRow() } +
        (links + books).mapNotNull { it.toRow() } + parseKeepItems(learningFile("keep-items.json"), language.code).map { it.toRow() })
        .distinctBy { it.id }.sortedWith(compareBy({ it.kind }, { !it.isCollection }))
}

internal fun filterDirectory(rows: List<DirectoryRow>, query: String, level: String?, kind: DirectoryKind?): List<DirectoryRow> {
    val words = foldForSearch(query).split(' ').filter { it.isNotBlank() }
    return rows.filter { row ->
        (level == null || videoLevelOverlaps(row.level, level)) && (kind == null || row.kind == kind) &&
            foldForSearch(row.searchText).let { text -> words.all { it in text } }
    }
}

/** A channel, something to read and a site for [level]; more channels stand in for a kind that has none. */
internal fun followSuggestions(rows: List<DirectoryRow>, level: String, limit: Int = 3): List<DirectoryRow> {
    val fitting = rows.filter { it.isCollection && videoLevelOverlaps(it.level, level) }
    val varied = listOf(DirectoryKind.VIDEO, DirectoryKind.READING, DirectoryKind.WEBSITE).mapNotNull { kind -> fitting.firstOrNull { it.kind == kind } }
    return (varied + fitting).distinct().take(limit).sortedBy { it.kind }
}
