package com.ziaee.zabankhan.sync.progress

import com.ziaee.zabankhan.sync.library.canonical
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import okio.ByteString.Companion.encodeUtf8

internal const val PROGRESS_FILE_PREFIX = "zabankhan-progress-"
internal const val PROGRESS_SCHEMA_VERSION = 1

internal object ProgressKinds {
    /** A whole preference: what was written for a lesson, the place in its questions. */
    const val PREF = "pref"
    /** One id of a preference that holds best scores. */
    const val BEST = "best"
    /** One id of a preference that holds a map, such as the plan level by language. */
    const val ENTRY = "entry"
    /** One element of a set that is stored in a preference. */
    const val SET = "set"
    const val MISTAKE = "mistake"
    const val TOPIC = "topic"
    const val FOLDER = "folder"
    const val GRAMMAR_FAVOURITE = "grammarFavourite"
    const val GRAMMAR_RECENT = "grammarRecent"
    /** Study time of one device on one day; the times of all devices add up. */
    const val ACTIVITY = "activity"
    const val SHADOW = "shadow"
    const val EXAM = "exam"
    const val SOURCE = "source"
    const val SESSION = "session"

    /** Only ever grow: the larger value wins, whichever device wrote it last. */
    val growing = setOf(BEST, GRAMMAR_RECENT, ACTIVITY)
}

/** Kind, then the parts that name the item. A tab occurs in none of them. */
internal fun progressKey(vararg parts: String) = parts.joinToString("\t")
internal fun String.keyParts() = split('\t')

/** A missing [value] means that the item was deleted at [at]. */
@Serializable
internal data class ProgressItem(val at: Long, val value: JsonElement? = null)

/** [seen] is the hash of what this device itself held after the last sync, or null when it held nothing. */
@Serializable
internal data class ProgressShadow(val item: ProgressItem, val seen: String? = null)

/** Every device uploads all it knows, so its file is complete even when another device is gone. */
@Serializable
internal data class ProgressFile(val version: Int, val accountId: String, val deviceId: String, val items: Map<String, ProgressItem>)

internal val progressJson = Json { ignoreUnknownKeys = true }

internal fun decodeProgressFile(text: String, accountId: String, deviceId: String): ProgressFile {
    val file = progressJson.decodeFromString<ProgressFile>(text)
    require(file.version <= PROGRESS_SCHEMA_VERSION) { "Drive data was created by a newer app" }
    require(file.accountId == accountId) { "Drive data belongs to a different Google account" }
    require(file.deviceId == deviceId) { "Drive progress file has a mismatched device identity" }
    return file
}

internal fun progressHash(value: JsonElement?): String? = value?.canonical()?.toString()?.encodeUtf8()?.sha256()?.hex()

private fun larger(a: JsonElement, b: JsonElement): JsonElement =
    if (a is JsonArray && b is JsonArray) JsonArray(a.zip(b) { x, y -> larger(x, y) })
    else JsonPrimitive(maxOf(a.jsonPrimitive.long, b.jsonPrimitive.long))

/** The same result on every device and in every order. */
internal fun mergeProgress(key: String, a: ProgressItem, b: ProgressItem): ProgressItem {
    val x = a.value
    val y = b.value
    return when {
        x == null && y == null -> if (a.at >= b.at) a else b
        x == null -> if (b.at >= a.at) b else a
        y == null -> if (a.at >= b.at) a else b
        key.substringBefore('\t') in ProgressKinds.growing -> ProgressItem(maxOf(a.at, b.at), larger(x, y))
        a.at != b.at -> if (a.at > b.at) a else b
        // Two devices that both had something before their first sync: keep the longer text.
        else -> maxOf(a, b, compareBy<ProgressItem>({ it.value.toString().length }, { it.value.toString() }))
    }
}

internal fun mergeProgress(files: List<Map<String, ProgressItem>>): Map<String, ProgressItem> {
    val merged = mutableMapOf<String, ProgressItem>()
    files.forEach { items -> items.forEach { (key, item) -> merged[key] = merged[key]?.let { mergeProgress(key, it, item) } ?: item } }
    return merged
}

/**
 * What this device says about each item. A change since the last sync gets a time above the version that it
 * changed, so that a slow clock cannot lose it. On the first sync everything is of unknown age and yields to what other devices dated.
 * After a restore the restored items win over everything, and nothing counts as deleted.
 */
internal fun localProgress(
    current: Map<String, JsonElement>,
    shadow: Map<String, ProgressShadow>?,
    remote: Map<String, ProgressItem>,
    now: Long,
    restored: Boolean,
): Map<String, ProgressItem> {
    fun stamp(key: String) = maxOf(now, (shadow?.get(key)?.item?.at ?: -1) + 1, if (restored) (remote[key]?.at ?: -1) + 1 else 0)
    val items = mutableMapOf<String, ProgressItem>()
    current.forEach { (key, value) ->
        val old = shadow?.get(key)
        items[key] = when {
            !restored && old != null && old.seen == progressHash(value) -> old.item
            !restored && shadow == null -> ProgressItem(0, value)
            else -> ProgressItem(stamp(key), value)
        }
    }
    shadow?.forEach { (key, old) ->
        if (key !in current) items[key] =
            if (restored || old.seen == null || old.item.value == null) old.item else ProgressItem(stamp(key))
    }
    return items
}
