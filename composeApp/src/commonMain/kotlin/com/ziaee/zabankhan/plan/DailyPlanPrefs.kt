package com.ziaee.zabankhan.plan

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class PlanVideo(val id: String, val title: String, val channel: String)

@Serializable
data class PlanLesson(val id: String, val title: String)

/** Today's suggestions for one language; kept so that they do not change each time Home opens. */
@Serializable
data class PlanPicks(
    val date: String, val level: String,
    val lessons: List<PlanLesson> = emptyList(), val lessonIndex: Int = 0,
    val videos: List<PlanVideo> = emptyList(), val videoIndex: Int = 0,
) {
    val lesson get() = lessons.getOrNull(lessonIndex)
    val video get() = videos.getOrNull(videoIndex)
}

data class DailyPlanState(
    val levels: Map<String, String> = emptyMap(),
    val days: Map<String, PlanTargets> = emptyMap(),
    val picks: Map<String, PlanPicks> = emptyMap(),
    val lessons: Map<String, Set<String>> = emptyMap(),
    val hidden: Boolean = false,
    val minimized: Boolean = false,
)

class DailyPlanPrefs(private val store: DataStore<Preferences>) {
    val state: Flow<DailyPlanState> = store.data.map(::read).distinctUntilChanged()

    /** A new level or time makes a new plan for [today], and shows it in full. */
    suspend fun setLevel(language: String, level: String, today: String) {
        require(level in planLevels)
        store.edit { prefs ->
            val old = read(prefs)
            prefs[levelsKey] = Json.encodeToString(old.levels + (language to level))
            prefs[daysKey] = Json.encodeToString(old.days - planKey(today, language))
            prefs[picksKey] = Json.encodeToString(old.picks - language)
            prefs[hiddenKey] = false
            prefs[minimizedKey] = false
        }
    }

    suspend fun setHidden(hidden: Boolean) { store.edit { it[hiddenKey] = hidden } }

    suspend fun setMinimized(minimized: Boolean) { store.edit { it[minimizedKey] = minimized } }

    suspend fun setTargets(today: String, language: String, targets: PlanTargets) {
        store.edit { it[daysKey] = Json.encodeToString(read(it).days + (planKey(today, language) to targets)) }
    }

    suspend fun updatePicks(language: String, change: (PlanPicks?) -> PlanPicks) {
        store.edit { prefs ->
            val picks = read(prefs).picks
            prefs[picksKey] = Json.encodeToString(picks + (language to change(picks[language])))
        }
    }

    /** Backup restore: days and finished lessons of this device are kept beside those of the backup. */
    internal fun mergeInto(prefs: MutablePreferences, current: DailyPlanState) {
        val restored = read(prefs)
        prefs[daysKey] = Json.encodeToString(restored.days + current.days)
        prefs[lessonsKey] = Json.encodeToString((restored.lessons.keys + current.lessons.keys).associateWith {
            restored.lessons[it].orEmpty() + current.lessons[it].orEmpty()
        })
    }

    companion object {
        private val levelsKey = stringPreferencesKey("daily_plan_levels")
        private val daysKey = stringPreferencesKey("daily_plan_days")
        private val picksKey = stringPreferencesKey("daily_plan_picks")
        private val lessonsKey = stringPreferencesKey("daily_finished_lessons")
        private val hiddenKey = booleanPreferencesKey("daily_plan_hidden")
        private val minimizedKey = booleanPreferencesKey("daily_plan_minimized")

        // Days stored by older versions also hold a review task.
        private val json = Json { ignoreUnknownKeys = true }

        private inline fun <reified T> decode(raw: String?): Map<String, T> =
            runCatching { json.decodeFromString<Map<String, T>>(raw ?: "{}") }.getOrDefault(emptyMap())

        private fun read(prefs: Preferences) = DailyPlanState(
            decode(prefs[levelsKey]), decode(prefs[daysKey]), decode(prefs[picksKey]), decode(prefs[lessonsKey]), prefs[hiddenKey] ?: false, prefs[minimizedKey] ?: false)

        /** Runs inside the transaction that stores the lesson score. */
        internal fun recordLesson(prefs: MutablePreferences, date: String, language: String, lesson: String) {
            val lessons = decode<Set<String>>(prefs[lessonsKey])
            val key = planKey(date, language)
            prefs[lessonsKey] = Json.encodeToString(lessons + (key to lessons[key].orEmpty() + lesson))
        }
    }
}
