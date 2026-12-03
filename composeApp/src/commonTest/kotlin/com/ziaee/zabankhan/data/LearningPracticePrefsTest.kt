package com.ziaee.zabankhan.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import com.ziaee.zabankhan.learning.LearningPracticeState
import com.ziaee.zabankhan.learning.LearningPracticePrefs
import kotlin.test.Test
import kotlin.test.assertEquals

class LearningPracticePrefsTest {
    private class Store : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
            transform(data.value).also { data.value = it }
    }

    @Test fun draftAndChecklistPersistSeparatelyPerLessonAndUpdatesPreserveOtherFields() = runTest {
        val store = Store()
        val prefs = LearningPracticePrefs(store)
        prefs.updateDraft("lesson-one", "Je travaille à Lyon.")
        prefs.updateCheckedItems("lesson-one", setOf(0, 2))
        prefs.updateDraft("lesson-two", "Bonjour !")

        val restored = LearningPracticePrefs(store)
        assertEquals(LearningPracticeState("Je travaille à Lyon.", setOf(0, 2)), restored.observe("lesson-one").first())
        assertEquals(LearningPracticeState("Bonjour !"), restored.observe("lesson-two").first())
        restored.setCheckedItem("lesson-one", 1, true)
        restored.setCheckedItem("lesson-one", 0, false)
        restored.setCheckedItem("lesson-one", 2, false)
        assertEquals(LearningPracticeState("Je travaille à Lyon.", setOf(1)), restored.observe("lesson-one").first())
    }

    @Test fun dailyCompletionPersistsSeparatelyForEachDateAndLevel() = runTest {
        val store = Store()
        val prefs = LearningPracticePrefs(store)
        prefs.setCompleted("daily-writing:A2:20791", true)
        val restored = LearningPracticePrefs(store)
        assertEquals(true, restored.observe("daily-writing:A2:20791").first().completed)
        assertEquals(false, restored.observe("daily-writing:A1:20791").first().completed)
        assertEquals(false, restored.observe("daily-writing:A2:20792").first().completed)
        restored.setCompleted("daily-writing:A2:20791", false)
        assertEquals(false, prefs.observe("daily-writing:A2:20791").first().completed)
    }
}
