package com.ziaee.zabankhan.learning

import com.ziaee.zabankhan.watch.VideoChannel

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
    val tags = keepLearningTags(lesson)
    data class Scored(val candidate: KeepCandidate, val score: Int)
    val scored = candidates.distinctBy { it.url }.mapNotNull { candidate ->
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
    val kind = when {
        link.isTelegram() -> KeepKind.TELEGRAM
        fileType == "mp3" || fileType == "m4a" -> KeepKind.PODCAST
        category == "media" -> KeepKind.VIDEO
        category == "sites" -> KeepKind.WEBSITE
        else -> KeepKind.READING
    }
    return KeepCandidate(
        id, kind, title, descriptions["fa"], levels, link, group = series,
        text = listOf(title, series, category, subcategory.orEmpty()).plus(descriptions.values).joinToString(" "),
    )
}

/** Curated YouTube channels; [VideoChannel.level] is a range such as "A2–B1" (null means unknown). */
internal fun VideoChannel.toKeepCandidate(): KeepCandidate {
    val bounds = level.orEmpty().split('–', '-').map { it.trim() }.filter { it in learningLevels }
    val levels = if (bounds.size == 2) learningLevels.subList(learningLevels.indexOf(bounds[0]), learningLevels.indexOf(bounds[1]) + 1) else bounds
    return KeepCandidate(
        "video.$channelId", KeepKind.VIDEO, title, description["fa"], levels,
        "https://www.youtube.com/channel/$channelId", text = title + " " + description.values.joinToString(" "),
    )
}
