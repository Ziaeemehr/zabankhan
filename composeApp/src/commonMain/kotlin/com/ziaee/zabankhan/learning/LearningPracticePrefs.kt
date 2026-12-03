package com.ziaee.zabankhan.learning

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class LearningPracticeState(val draft: String = "", val checkedItems: Set<Int> = emptySet(), val completed: Boolean = false)

/** Each lesson has one atomically updated record so editing one field preserves the latest value of the other. */
internal class LearningPracticePrefs(private val store: DataStore<Preferences>) {
    fun observe(lessonId: String): Flow<LearningPracticeState> {
        require(lessonId.isNotBlank())
        val key = stringPreferencesKey("learning_practice:$lessonId")
        return store.data.map { decode(it[key]) }.distinctUntilChanged()
    }

    suspend fun setCompleted(lessonId: String, completed: Boolean) = update(lessonId) { it.copy(completed = completed) }

    suspend fun updateDraft(lessonId: String, draft: String) = update(lessonId) { it.copy(draft = draft) }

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
        val key = stringPreferencesKey("learning_practice:$lessonId")
        store.edit { prefs -> prefs[key] = Json.encodeToString(LearningPracticeState.serializer(), transform(decode(prefs[key]))) }
    }

    private fun decode(value: String?): LearningPracticeState = runCatching {
        Json.decodeFromString(LearningPracticeState.serializer(), value ?: "{}")
    }.getOrDefault(LearningPracticeState())
}
