package com.ziaee.zabankhan.sync.progress

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.ziaee.zabankhan.learning.CustomWriting
import com.ziaee.zabankhan.learning.DictationSentence
import com.ziaee.zabankhan.learning.MAX_SAVED_MISTAKES
import com.ziaee.zabankhan.learning.WritingTopic
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private const val RESULTS = "dictation_results:"
private const val MISTAKES = "dictation_mistakes:"
private const val CUSTOM_WRITING = "writing:custom:"
private const val RESOURCES_DONE = "resources_done"
private const val FINISHED_LESSONS = "daily_finished_lessons"
private val bestScores = setOf("learning_lesson_best_correct", "learning_unit_recap_best_correct")
private val maps = setOf("daily_plan_levels", "daily_plan_days", "daily_plan_picks", "resources_levels", "resources_last_topics")
private val wholePrefixes = listOf("learning_practice:", "learning_lesson_best_correct:draft:", "learning_unit_recap_best_correct:draft:")
private val whole = setOf("writing:recent-drafts", "writing:last-daily-draft")

private fun isBest(name: String) = name in bestScores || name.startsWith(RESULTS)

/** A sentence from a flashcard or a video file is named after something that only this device has. */
private val DictationSentence.shared get() = path.isEmpty() && !turnId.startsWith("card-")

/** Results of finished exercises; a change is worth a sync of its own, unlike each typed letter of a draft. */
internal fun finishedProgress(prefs: Preferences): Map<String, String> = prefs.asMap().entries
    .filter { isBest(it.key.name) || it.key.name == FINISHED_LESSONS }.associate { it.key.name to it.value.toString() }

/** Unreadable data fails here: taken as empty it would be deleted on the other devices. */
internal fun preferenceProgress(prefs: Preferences): Map<String, JsonElement> = buildMap {
    prefs.asMap().forEach { (key, raw) ->
        val name = key.name
        fun json() = progressJson.parseToJsonElement(raw as String)
        when {
            isBest(name) -> json().jsonObject.forEach { (id, value) -> put(progressKey(ProgressKinds.BEST, name, id), value) }
            name in maps -> json().jsonObject.forEach { (id, value) -> put(progressKey(ProgressKinds.ENTRY, name, id), value) }
            name == FINISHED_LESSONS -> json().jsonObject.forEach { (day, lessons) ->
                lessons.jsonArray.forEach { put(progressKey(ProgressKinds.SET, name, day, it.jsonPrimitive.content), JsonPrimitive(true)) }
            }
            name == RESOURCES_DONE -> (raw as Set<*>).forEach { put(progressKey(ProgressKinds.SET, name, it as String), JsonPrimitive(true)) }
            name.startsWith(MISTAKES) -> progressJson.decodeFromJsonElement<List<DictationSentence>>(json()).filter { it.shared }
                .forEach { put(progressKey(ProgressKinds.MISTAKE, name, it.id), progressJson.encodeToJsonElement(it)) }
            name.startsWith(CUSTOM_WRITING) -> progressJson.decodeFromJsonElement<CustomWriting>(json()).let { writing ->
                writing.folders.forEach { put(progressKey(ProgressKinds.FOLDER, name, it), JsonPrimitive(true)) }
                writing.topics.forEach { put(progressKey(ProgressKinds.TOPIC, name, it.id), progressJson.encodeToJsonElement(it)) }
            }
            name in whole || wholePrefixes.any(name::startsWith) -> put(progressKey(ProgressKinds.PREF, name), JsonPrimitive(raw as String))
        }
    }
}

/** Writes [changes] (null deletes) of the preference kinds and leaves everything else as it is. */
internal fun applyPreferenceProgress(prefs: MutablePreferences, changes: Map<String, JsonElement?>) {
    val byName = changes.entries.map { it.key.keyParts() to it.value }.groupBy { (parts, _) -> parts[0] to parts.getOrElse(1) { "" } }
    byName.forEach { (kindAndName, group) ->
        val (kind, name) = kindAndName
        val key = stringPreferencesKey(name)
        when (kind) {
            ProgressKinds.PREF -> group.single().second.let { if (it == null) prefs.remove(key) else prefs[key] = it.jsonPrimitive.content }
            ProgressKinds.BEST, ProgressKinds.ENTRY -> {
                val map = progressJson.parseToJsonElement(prefs[key] ?: "{}").jsonObject.toMutableMap()
                group.forEach { (parts, value) -> if (value == null) map -= parts[2] else map[parts[2]] = value }
                prefs[key] = JsonObject(map).toString()
            }
            ProgressKinds.SET -> if (name == RESOURCES_DONE) {
                val set = stringSetPreferencesKey(name)
                val (added, removed) = group.partition { it.second != null }
                prefs[set] = prefs[set].orEmpty() + added.map { it.first[2] } - removed.map { it.first[2] }.toSet()
            } else {
                val days = progressJson.parseToJsonElement(prefs[key] ?: "{}").jsonObject.toMutableMap()
                group.forEach { (parts, value) ->
                    val lessons = days[parts[2]]?.jsonArray.orEmpty() - JsonPrimitive(parts[3])
                    days[parts[2]] = JsonArray(if (value == null) lessons else lessons + JsonPrimitive(parts[3]))
                }
                prefs[key] = JsonObject(days.filterValues { it.jsonArray.isNotEmpty() }).toString()
            }
            ProgressKinds.MISTAKE -> {
                val touched = group.mapTo(mutableSetOf()) { it.first[2] }
                val kept = progressJson.decodeFromString<List<DictationSentence>>(prefs[key] ?: "[]").filter { it.id !in touched }
                val added = group.mapNotNull { (_, value) -> value?.let { progressJson.decodeFromJsonElement<DictationSentence>(it) } }
                prefs[key] = progressJson.encodeToString((added + kept).take(MAX_SAVED_MISTAKES))
            }
            ProgressKinds.FOLDER -> changeWriting(prefs, name) { old ->
                group.fold(old) { writing, (parts, value) ->
                    writing.copy(folders = if (value == null) writing.folders - parts[2] else (writing.folders + parts[2]).distinct())
                }
            }
            ProgressKinds.TOPIC -> changeWriting(prefs, name) { old ->
                group.fold(old) { writing, (parts, value) ->
                    val topic = value?.let { progressJson.decodeFromJsonElement<WritingTopic>(it) }
                    val known = writing.topics.any { it.id == parts[2] }
                    writing.copy(topics = when {
                        topic == null -> writing.topics.filterNot { it.id == parts[2] }
                        known -> writing.topics.map { if (it.id == topic.id) topic else it }
                        else -> listOf(topic) + writing.topics
                    })
                }
            }
        }
    }
}

private fun changeWriting(prefs: MutablePreferences, name: String, change: (CustomWriting) -> CustomWriting) {
    val key = stringPreferencesKey(name)
    prefs[key] = progressJson.encodeToString(change(prefs[key]?.let { progressJson.decodeFromString<CustomWriting>(it) } ?: CustomWriting()))
}
