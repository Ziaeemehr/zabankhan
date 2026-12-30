package com.ziaee.zabankhan.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import com.ziaee.zabankhan.learning.LearningPracticeState
import com.ziaee.zabankhan.learning.LessonFeedbackOptions
import com.ziaee.zabankhan.learning.LessonFeedbackPrefs
import com.ziaee.zabankhan.learning.LessonResponseEffects
import com.ziaee.zabankhan.learning.CustomWriting
import com.ziaee.zabankhan.learning.LearningPracticePrefs
import com.ziaee.zabankhan.learning.WritingTopic
import com.ziaee.zabankhan.learning.customWritingPracticeId
import com.ziaee.zabankhan.learning.WritingFeedbackLanguage
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

class LearningPracticePrefsTest {
    private class Store : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
            transform(data.value).also { data.value = it }
    }

    @Test fun lessonFeedbackRequestsDistinctTonesAndHonorsBothControls() {
        val effects = LessonResponseEffects()
        effects.start(true, LessonFeedbackOptions(motion = true, sound = true))
        assertEquals(true, effects.moving)
        assertEquals(true, effects.tone)

        effects.start(false, LessonFeedbackOptions(motion = false, sound = true))
        assertEquals(false, effects.moving)
        assertEquals(false, effects.tone)

        effects.start(false, LessonFeedbackOptions(motion = true, sound = false))
        assertEquals(true, effects.moving)
        assertEquals(null, effects.tone)
        effects.stop()
        assertEquals(false, effects.active)
    }

    @Test fun lessonMotionAndSoundHaveIndependentDefaultsAndPersist() = runTest {
        val store = Store()
        val prefs = LessonFeedbackPrefs(store)
        assertEquals(LessonFeedbackOptions(motion = true, sound = true), prefs.options.first())

        prefs.setMotion(false)
        assertEquals(LessonFeedbackOptions(motion = false, sound = true), prefs.options.first())
        prefs.setSound(false)

        val restored = LessonFeedbackPrefs(store)
        assertEquals(LessonFeedbackOptions(motion = false, sound = false), restored.options.first())
        restored.setMotion(true)
        assertEquals(LessonFeedbackOptions(motion = true, sound = false), prefs.options.first())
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

    @Test fun lastWritingDraftFollowsNonemptyDraftAndPreservesCompletion() = runTest {
        val store = Store()
        val prefs = LearningPracticePrefs(store)
        prefs.setCompleted("daily-writing:A1:20791", true)
        prefs.updateWritingDraft("daily-writing:A1:20791", "Bonjour !")
        prefs.updateWritingDraft("path-writing:fr:voyage:1", "Je vois un train.")
        val restored = LearningPracticePrefs(store)
        assertEquals("path-writing:fr:voyage:1", restored.observeLastWritingDraft().first())
        restored.updateWritingDraft("daily-writing:A1:20791", "")
        assertEquals("path-writing:fr:voyage:1", restored.observeLastWritingDraft().first())
        assertEquals(true, restored.observe("daily-writing:A1:20791").first().completed)
        restored.updateWritingDraft("path-writing:fr:voyage:1", "")
        assertEquals(null, restored.observeLastWritingDraft().first())
    }

    @Test fun feedbackLanguagePersistsAcrossPracticePrefInstances() = runTest {
        val store = Store()
        val prefs = LearningPracticePrefs(store)
        assertEquals(null, prefs.observeFeedbackLanguage().first())

        prefs.setFeedbackLanguage(WritingFeedbackLanguage.PERSIAN)
        val restored = LearningPracticePrefs(store)
        assertEquals(WritingFeedbackLanguage.PERSIAN, restored.observeFeedbackLanguage().first())

        restored.setFeedbackLanguage(WritingFeedbackLanguage.FRENCH)
        assertEquals(WritingFeedbackLanguage.FRENCH, prefs.observeFeedbackLanguage().first())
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

    @Test fun writingHistoryReadsPriorCompletionsAndRemovesUndoneExercises() = runTest {
        val store = Store()
        val prefs = LearningPracticePrefs(store)
        val day = LocalDate(2026, 12, 3)
        val epoch = day.toEpochDays()
        val a1 = "daily-writing:A1:$epoch"
        val a2 = "daily-writing:A2:$epoch"
        prefs.setCompleted(a1, true)
        prefs.setCompleted(a1, true)
        prefs.setCompleted(a2, true)
        prefs.setCompleted("fr:ordinary-lesson", true)
        prefs.setCompleted("daily-writing:B2:$epoch", true)
        prefs.setCompleted("daily-writing:B1:invalid", true)

        val restored = LearningPracticePrefs(store)
        assertEquals(mapOf(day to 2), restored.observeDailyWriting().first())
        restored.setCompleted(a1, false)
        assertEquals(mapOf(day to 1), prefs.observeDailyWriting().first())
        restored.setCompleted(a2, false)
        assertEquals(emptyMap(), prefs.observeDailyWriting().first())
    }

    @Test fun ownWritingTopicsKeepTheirFoldersAndAskForABackup() = runTest {
        val store = Store()
        val prefs = LearningPracticePrefs(store)
        val stamp = com.ziaee.zabankhan.backup.databaseStampKey
        store.updateData { it.toMutablePreferences().apply { this[stamp] = "1" } }
        prefs.updateCustomWriting("fr") { it.withTopic(WritingTopic("a", "", " Décris ta ville. ", "Voyage")).withTopic(WritingTopic("b", "B", "Pourquoi ?")) }
        assertEquals(null, store.data.first()[stamp])
        prefs.updateCustomWriting("fr") { it.renameFolder("Voyage", "سفر").withTopic(WritingTopic("c", "", "  ")) }
        val saved = LearningPracticePrefs(store).observeCustomWriting("fr").first()
        assertEquals(CustomWriting(listOf("سفر"), listOf(WritingTopic("b", "B", "Pourquoi ?"), WritingTopic("a", "", "Décris ta ville.", "سفر"))), saved)
        assertEquals("Décris ta ville.", saved.topics.last().label)
        assertEquals(listOf("", ""), saved.withoutFolder("سفر").topics.map { it.folder })
        assertEquals(CustomWriting(), prefs.observeCustomWriting("de").first())

        val id = customWritingPracticeId("fr", "a")
        prefs.updateWritingDraft(id, "J'habite à Lyon.")
        prefs.deleteCustomTopic("fr", "a")
        assertEquals(listOf("b"), prefs.observeCustomWriting("fr").first().topics.map { it.id })
        assertEquals("", prefs.observe(id).first().draft)
        assertEquals(null, prefs.observeLastWritingDraft().first())
    }
}
