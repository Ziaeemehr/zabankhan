package com.ziaee.zabankhan.learning

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.ziaee.zabankhan.backup.databaseStampKey
import kotlinx.datetime.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
internal data class LearningPracticeState(val draft: String = "", val checkedItems: Set<Int> = emptySet(), val completed: Boolean = false)

internal enum class DailyWritingDayStatus { NOT_STARTED, DRAFT, COMPLETED }

internal val dailyWritingLevels = listOf("A1", "A2", "B1")
private const val PRACTICE_PREFIX = "learning_practice:"
private const val DAILY_WRITING_PREFIX = "daily-writing:"

internal fun dailyWritingPracticeId(level: String, epochDay: Long) = "$DAILY_WRITING_PREFIX$level:$epochDay"

/** Each lesson has one atomically updated record so editing one field preserves the latest value of the other. */
internal class LearningPracticePrefs(private val store: DataStore<Preferences>) {
    fun observe(lessonId: String): Flow<LearningPracticeState> {
        require(lessonId.isNotBlank())
        val key = stringPreferencesKey("$PRACTICE_PREFIX$lessonId")
        return store.data.map { decode(it[key]) }.distinctUntilChanged()
    }

    fun observeDailyWritingPlan(level: String, cycleStart: Long, days: Int): Flow<List<DailyWritingDayStatus>> {
        val keys = List(days) { index -> stringPreferencesKey("$PRACTICE_PREFIX${dailyWritingPracticeId(level, cycleStart + index)}") }
        return store.data.map { preferences ->
            keys.map { key ->
                val state = decode(preferences[key])
                when {
                    state.completed -> DailyWritingDayStatus.COMPLETED
                    state.draft.isNotBlank() -> DailyWritingDayStatus.DRAFT
                    else -> DailyWritingDayStatus.NOT_STARTED
                }
            }
        }.distinctUntilChanged()
    }

    fun observeDailyWriting(): Flow<Map<LocalDate, Int>> = store.data.map { preferences ->
        val counts = mutableMapOf<LocalDate, Int>()
        val prefix = PRACTICE_PREFIX + DAILY_WRITING_PREFIX
        preferences.asMap().forEach { (key, value) ->
            if (!key.name.startsWith(prefix) || value !is String) return@forEach
            val parts = key.name.removePrefix(prefix).split(':')
            if (parts.size != 2 || parts[0] !in dailyWritingLevels) return@forEach
            val epochDay = parts[1].toIntOrNull() ?: return@forEach
            if (parts[1] != epochDay.toString() || !decode(value).completed) return@forEach
            val date = runCatching { LocalDate.fromEpochDays(epochDay) }.getOrNull() ?: return@forEach
            counts[date] = (counts[date] ?: 0) + 1
        }
        counts.toMap()
    }.distinctUntilChanged()

    suspend fun setCompleted(lessonId: String, completed: Boolean) = update(lessonId) { it.copy(completed = completed) }

    suspend fun updateDraft(lessonId: String, draft: String) = update(lessonId) { it.copy(draft = draft) }

    private val feedbackLanguage = stringPreferencesKey("writing:feedback-language")

    fun observeFeedbackLanguage(): Flow<WritingFeedbackLanguage?> = store.data.map { preferences ->
        WritingFeedbackLanguage.entries.firstOrNull { it.name == preferences[feedbackLanguage] }
    }.distinctUntilChanged()

    suspend fun setFeedbackLanguage(language: WritingFeedbackLanguage) {
        store.edit { it[feedbackLanguage] = language.name }
    }

    private val recentWritingDrafts = stringPreferencesKey("writing:recent-drafts")
    private val lastDailyWritingDraft = stringPreferencesKey("writing:last-daily-draft")

    private fun recentDraftIds(value: String?): List<String> =
        runCatching { Json.decodeFromString<List<String>>(value.orEmpty()) }.getOrDefault(emptyList())

    fun observeLastWritingDraft(): Flow<String?> =
        store.data.map { recentDraftIds(it[recentWritingDrafts]).firstOrNull() }.distinctUntilChanged()

    suspend fun readLastDailyWritingDraft(): String? {
        val prefs = store.data.first()
        return prefs[lastDailyWritingDraft]
            ?: recentDraftIds(prefs[recentWritingDrafts]).firstOrNull { it.startsWith(DAILY_WRITING_PREFIX) }
    }

    suspend fun updateWritingDraft(id: String, draft: String) {
        require(id.isNotBlank())
        val key = stringPreferencesKey("$PRACTICE_PREFIX$id")
        store.edit { prefs ->
            prefs[key] = Json.encodeToString(LearningPracticeState.serializer(), decode(prefs[key]).copy(draft = draft))
            val recent = recentDraftIds(prefs[recentWritingDrafts]).filterNot { it == id }
            val updated = if (draft.isBlank()) recent else listOf(id) + recent
            prefs[recentWritingDrafts] = Json.encodeToString(updated.take(30))
            prefs.remove(databaseStampKey)
            if (draft.isNotBlank() && id.startsWith(DAILY_WRITING_PREFIX)) {
                prefs[lastDailyWritingDraft] = id
            }
        }
    }

    private fun customWritingKey(language: String) = stringPreferencesKey("writing:custom:$language")
    private fun customWriting(value: String?): CustomWriting = value?.let { Json.decodeFromString(it) } ?: CustomWriting()

    fun observeCustomWriting(language: String): Flow<CustomWriting> =
        store.data.map { prefs -> runCatching { customWriting(prefs[customWritingKey(language)]) }.getOrDefault(CustomWriting()) }.distinctUntilChanged()

    // Unreadable data fails here instead of being replaced by an empty list.
    suspend fun updateCustomWriting(language: String, change: (CustomWriting) -> CustomWriting) {
        store.edit { prefs ->
            val key = customWritingKey(language)
            prefs[key] = Json.encodeToString(change(customWriting(prefs[key])))
            prefs.remove(databaseStampKey)
        }
    }

    /** Deletes a question together with what was written for it. */
    suspend fun deleteCustomTopic(language: String, topicId: String) {
        val id = customWritingPracticeId(language, topicId)
        updateCustomWriting(language) { it.withoutTopic(topicId) }
        store.edit { prefs ->
            prefs.remove(stringPreferencesKey("$PRACTICE_PREFIX$id"))
            prefs[recentWritingDrafts] = Json.encodeToString(recentDraftIds(prefs[recentWritingDrafts]) - id)
        }
    }

    suspend fun updateCheckedItems(lessonId: String, checkedItems: Set<Int>) =
        update(lessonId) { it.copy(checkedItems = checkedItems) }

    suspend fun setCheckedItem(lessonId: String, index: Int, checked: Boolean) {
        require(index >= 0)
        update(lessonId) { state ->
            state.copy(checkedItems = if (checked) state.checkedItems + index else state.checkedItems - index)
        }
    }

    private suspend fun update(lessonId: String, transform: (LearningPracticeState) -> LearningPracticeState) {
        require(lessonId.isNotBlank())
        val key = stringPreferencesKey("$PRACTICE_PREFIX$lessonId")
        store.edit { prefs ->
            prefs[key] = Json.encodeToString(LearningPracticeState.serializer(), transform(decode(prefs[key])))
            prefs.remove(databaseStampKey)
        }
    }

    private fun decode(value: String?): LearningPracticeState = runCatching {
        Json.decodeFromString(LearningPracticeState.serializer(), value ?: "{}")
    }.getOrDefault(LearningPracticeState())
}
