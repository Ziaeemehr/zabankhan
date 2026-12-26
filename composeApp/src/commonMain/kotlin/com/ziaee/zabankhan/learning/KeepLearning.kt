package com.ziaee.zabankhan.learning

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal enum class KeepKind { VIDEO, TELEGRAM, WEBSITE, READING, PODCAST }

/** One suggestable resource, already flattened from any catalog. [text] is searched for topic keywords. */
internal data class KeepCandidate(
    val id: String,
    val kind: KeepKind,
    val title: String,
    val whyFa: String?,
    val levels: List<String>,
    val url: String,
    val group: String = id,
    val text: String = title,
    val showTelegramPdfHint: Boolean = false,
    val lessonIds: List<String> = emptyList(),
    val whyEn: String? = null,
    val tags: List<String> = emptyList(),
)

private const val MAX_PER_KIND = 2
private const val EXACT_LEVEL = 100
private const val NEAR_LEVEL = 40
private const val UNKNOWN_LEVEL = 5
private const val PER_TAG = 30

private val topicWords = mapOf(
    "presentation" to listOf("presenter", "salutation", "bonjour", "introduc", "famille"),
    "restaurant" to listOf("restaurant", "cafe", "repas", "cuisine", "manger", "nourriture"),
    "courses" to listOf("courses", "marche", "magasin", "achat", "shopping", "acheter", "boutique"),
    "travail" to listOf("travail", "metier", "profession", "emploi", "bureau", "entreprise"),
    "rendez-vous" to listOf("rendez-vous", "rendez vous", "agenda", "date et heure", "heure"),
    "voyage" to listOf("voyage", "deplace", "transport", "gare", "ville", "vacances"),
    "passe-compose" to listOf("passe compose", "passe-compose", "conjugaison", "imparfait"),
    "journee" to listOf("journee", "routine", "quotidien", "vie quotidienne"),
)

/** Tags: the lesson's own [DialoguePreviewLesson.resourceTags], else topics found in its title, objective and grammar note ids. */
internal fun keepLearningTags(lesson: DialoguePreviewLesson): List<String> {
    if (lesson.resourceTags.isNotEmpty()) return lesson.resourceTags.map { foldForSearch(it).trim() }.filter { it.isNotEmpty() }.distinct()
    val text = foldForSearch(lesson.titleFr + " " + lesson.objectiveFr + " " + lesson.linkedGrammarNotes.joinToString(" ").replace('-', ' '))
    return topicWords.filter { (_, words) -> words.any { it in text } }.keys.toList()
}

private fun keywords(tag: String): List<String> = topicWords[tag] ?: listOf(tag.replace('-', ' '))

private fun levelDistance(level: String, levels: List<String>): Int? =
    levels.mapNotNull { learningLevels.indexOf(it).takeIf { i -> i >= 0 } }
        .minOfOrNull { kotlin.math.abs(it - learningLevels.indexOf(level)) }

/** Ranked next resources: levels at most 1 away (or unknown), exact level first, then tag hits; max 2 per kind and 1 per series. */
internal fun keepLearning(
    lesson: DialoguePreviewLesson,
    candidates: List<KeepCandidate>,
    limit: Int = 6,
): List<KeepCandidate> {
    val curated = candidates.filter { lesson.id in it.lessonIds }
    val eligible = curated.ifEmpty { candidates.filter { it.lessonIds.isEmpty() } }
    val tags = keepLearningTags(lesson)
    data class Scored(val candidate: KeepCandidate, val score: Int)
    val scored = eligible.distinctBy { it.url }.mapNotNull { candidate ->
        val distance = levelDistance(lesson.level, candidate.levels)
        val levelScore = when {
            candidate.levels.isEmpty() -> UNKNOWN_LEVEL
            distance == 0 -> EXACT_LEVEL
            distance == 1 -> NEAR_LEVEL
            else -> return@mapNotNull null
        }
        val text = foldForSearch(candidate.text)
        val hits = tags.count { tag -> keywords(tag).any { it in text } }
        Scored(candidate, levelScore + PER_TAG * hits)
    }.sortedWith(compareByDescending<Scored> { it.score }.thenBy { it.candidate.id })

    val perKind = mutableMapOf<KeepKind, Int>()
    val groups = mutableSetOf<String>()
    val result = mutableListOf<KeepCandidate>()
    for ((candidate, _) in scored) {
        if (result.size >= limit) break
        if (perKind.getOrElse(candidate.kind) { 0 } >= MAX_PER_KIND || !groups.add(candidate.group)) continue
        perKind[candidate.kind] = perKind.getOrElse(candidate.kind) { 0 } + 1
        result += candidate
    }
    return result
}

private fun String.isTelegram() = startsWith("https://t.me/")

/** Candidates from the Learning resources catalogs (curated + Sorbonne channel); every URL comes from the catalog. */
internal fun ResourceItem.toKeepCandidate(): KeepCandidate? {
    val link = url ?: return null
    if (!isSpecificKeepUrl(link)) return null
    // Curated magazines, readers and textbooks link to publisher shop pages; Keep learning suggests only freely readable items.
    if (source == ResourceSource.CURATED && category in setOf("magazines", "readers", "fle")) return null
    val kind = when {
        link.isTelegram() -> KeepKind.TELEGRAM
        fileType == "mp3" || fileType == "m4a" || id.contains(".podcast.") -> KeepKind.PODCAST
        category == "media" -> KeepKind.VIDEO
        category == "sites" -> KeepKind.WEBSITE
        else -> KeepKind.READING
    }
    return KeepCandidate(
        id, kind, title, descriptions["fa"], levels, link, group = series,
        text = listOf(title, series, category, subcategory.orEmpty()).plus(descriptions.values).joinToString(" "),
        showTelegramPdfHint = kind == KeepKind.TELEGRAM && source == ResourceSource.CHANNEL && fileType == "pdf",
    )
}

private val telegramPost = Regex("https://t\\.me/[A-Za-z0-9_]+/[0-9]+(\\?.*)?")

/** True for a specific item; false for a Telegram channel root or a YouTube channel/user/@handle page. */
internal fun isSpecificKeepUrl(url: String): Boolean {
    if (url.isTelegram()) return telegramPost.matches(url)
    val rest = url.substringAfter("://", "").substringAfter('/', "")
    val host = url.substringAfter("://", "").substringBefore('/').lowercase()
    if (host.endsWith("youtube.com")) {
        val first = rest.substringBefore('?').substringBefore('/')
        if (first.startsWith("@") || first in listOf("channel", "user", "c")) return false
    }
    return true
}

@Serializable
internal data class KeepItemEntry(
    val id: String,
    val language: String,
    val kind: String,
    val title: String,
    val levels: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val url: String,
    val whyFa: String? = null,
    val whyEn: String? = null,
    val lessonIds: List<String> = emptyList(),
)

@Serializable
internal data class KeepItemsFile(val schemaVersion: Int = 1, val entries: List<KeepItemEntry> = emptyList())

private val keepJson = Json { ignoreUnknownKeys = true }

/** Curated keep-items for [language]; entries with a bad id, non-https URL, unknown kind or channel/root URL are dropped. */
internal fun parseKeepItems(json: String, language: String): List<KeepCandidate> =
    keepJson.decodeFromString<KeepItemsFile>(json).entries.mapNotNull { e ->
        val kind = when (e.kind) {
            "video" -> KeepKind.VIDEO
            "website" -> KeepKind.WEBSITE
            "podcast" -> KeepKind.PODCAST
            "reading" -> KeepKind.READING
            else -> return@mapNotNull null
        }
        if (e.language != language || e.id.isBlank() || e.title.isBlank() || !e.url.startsWith("https://") || !isSpecificKeepUrl(e.url)) return@mapNotNull null
        KeepCandidate(
            e.id, kind, e.title, e.whyFa, e.levels, e.url,
            text = e.title + " " + e.tags.joinToString(" "),
            lessonIds = e.lessonIds, whyEn = e.whyEn, tags = e.tags,
        )
    }
