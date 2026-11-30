package com.ziaee.zabankhan.learning

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class ChannelEntry(
    val id: String,
    val title: String,
    val series: String,
    val category: String,
    val subcategory: String? = null,
    val level: String? = null,
    val audience: String? = null,
    val fileType: String? = null,
    val sizeBytes: Long? = null,
    val date: String? = null,
    val messageId: Long,
    val url: String,
)

@Serializable
private data class ChannelCatalog(val schemaVersion: Int, val entries: List<ChannelEntry>)

internal enum class ResourceSource { CURATED, CHANNEL }

/** One row of the Learning resources browser, from either the curated catalog or the Sorbonne channel index. */
internal data class ResourceItem(
    val id: String,
    val title: String,
    val series: String,
    val category: String,
    val subcategory: String?,
    val levels: List<String>,
    val source: ResourceSource,
    val url: String?,
    val descriptions: Map<String, String> = emptyMap(),
    val draft: Boolean = false,
    val fileType: String? = null,
    val sizeBytes: Long? = null,
    val date: String? = null,
)

internal val resourceCategories = listOf("magazines", "fle", "grammar", "readers", "exams", "media", "sites")

private val channelJson = Json { ignoreUnknownKeys = true }

internal fun parseChannelCatalog(text: String): List<ResourceItem> {
    val catalog = channelJson.decodeFromString<ChannelCatalog>(text)
    require(catalog.schemaVersion == 1) { "Unsupported channel catalog schema" }
    return catalog.entries.filter { it.category in resourceCategories && it.url.startsWith("https://t.me/") }.map {
        ResourceItem(
            it.id, it.title, it.series, it.category, it.subcategory, listOfNotNull(it.level), ResourceSource.CHANNEL, it.url,
            fileType = it.fileType, sizeBytes = it.sizeBytes, date = it.date,
        )
    }
}

internal fun LearningResource.toItem() = ResourceItem(
    id, series, series,
    when (type) {
        LearningResourceType.MAGAZINE -> "magazines"
        LearningResourceType.READER -> "readers"
        LearningResourceType.TEXTBOOK -> "fle"
        LearningResourceType.AUDIO, LearningResourceType.VIDEO -> "media"
        LearningResourceType.WEBSITE -> "sites"
    },
    null, levels, ResourceSource.CURATED, officialUrl, descriptions, status == LearningResourceStatus.DRAFT,
)

private const val accented = "àáâãäåçèéêëìíîïñòóôõöùúûüýÿ"
private const val plain = "aaaaaaceeeeiiiinooooouuuuyy"

/** Lowercase, accent-free text for search (no regex classes: \p{M} is unsupported on Kotlin/Native). */
internal fun foldForSearch(text: String): String = buildString {
    for (raw in text.lowercase()) {
        val index = accented.indexOf(raw)
        when {
            raw in '̀'..'ͯ' -> Unit
            index >= 0 -> append(plain[index])
            raw == 'œ' -> append("oe")
            raw == 'æ' -> append("ae")
            raw == '’' -> append('\'')
            else -> append(raw)
        }
    }
}

internal fun filterResources(
    items: List<ResourceItem>,
    query: String = "",
    level: String? = null,
    source: ResourceSource? = null,
): List<ResourceItem> {
    val words = foldForSearch(query).split(' ').filter { it.isNotBlank() }
    return items.filter { item ->
        (level == null || level in item.levels) && (source == null || item.source == source) &&
            words.all { word -> listOf(item.title, item.series, item.category, item.subcategory.orEmpty()).any { foldForSearch(it).contains(word) } }
    }
}

internal fun formatResourceSize(bytes: Long): String {
    val tenths = bytes * 10 / (1024 * 1024)
    return if (tenths >= 10) "${tenths / 10}.${tenths % 10} MB" else "${bytes / 1024} KB"
}
