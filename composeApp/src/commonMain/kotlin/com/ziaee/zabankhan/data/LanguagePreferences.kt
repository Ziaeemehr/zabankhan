package com.ziaee.zabankhan.data

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

internal fun clearLanguagePreferences(prefs: MutablePreferences, code: String, lessonIds: Set<String>) {
    val names = setOf("dictation_mistakes:$code", "dictation_results:$code", "review_deck_$code", "writing:custom:$code")
    val prefixes = listOf(
        "learning_lesson_best_correct:draft:$code:", "learning_unit_recap_best_correct:draft:$code:",
        "learning_practice:$code:", "learning_practice:retell:$code:", "learning_practice:tcf-writing:$code:",
        "learning_practice:custom-writing:$code:",
    )
    prefs.asMap().keys.filter { key -> key.name in names || prefixes.any(key.name::startsWith) }.forEach { prefs.remove(it) }

    fun removeEntries(name: String, belongs: (String) -> Boolean) {
        val key = stringPreferencesKey(name)
        val old = prefs[key]?.let { raw -> runCatching { Json.parseToJsonElement(raw).jsonObject }.getOrNull() } ?: return
        prefs[key] = JsonObject(old.filterKeys { !belongs(it) }).toString()
    }
    listOf("daily_plan_levels", "daily_plan_picks", "resources_levels", "resources_last_topics").forEach { name -> removeEntries(name) { it == code } }
    listOf("daily_plan_days", "daily_finished_lessons").forEach { name -> removeEntries(name) { it.endsWith("|$code") } }
    removeEntries("learning_lesson_best_correct") { it in lessonIds }
    removeEntries("learning_unit_recap_best_correct") { ":$code:" in it }

    val done = stringSetPreferencesKey("resources_done")
    prefs[done]?.let { old -> prefs[done] = old.filterNotTo(mutableSetOf()) { it.startsWith("note:$code:") || it.removePrefix("lesson:") in lessonIds } }
}
