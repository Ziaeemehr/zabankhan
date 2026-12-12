package com.ziaee.zabankhan.learning

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LessonQuestionDraftTest {
    private class Store : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())
        var writeGate: CompletableDeferred<Unit>? = null

        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
            writeGate?.await()
            return transform(data.value).also { data.value = it }
        }
    }

    private fun question(id: String) = DialogueQuestion(
        id,
        reorder = ReorderExercise(id, "Je parle français", listOf("parle", "français", "Je"), mapOf("fa" to "مرتب کن")),
    )

    @Test
    fun reopeningRestoresCheckedAndPartialAnswersForOnlyTheMatchingLesson() = runTest {
        val store = Store()
        val prefs = LessonAnswerPrefs(store)
        val first = question("first")
        val second = question("second")
        val checked = LessonQuestionDraft(second.id, mapOf(first.id to "2,0,1", second.id to "0,1,2"), checked = true)
        prefs.saveDraft("fr", "A1", "same-id", checked)

        val reopened = LessonAnswerPrefs(store)
        assertTrue(reopened.hasDraft("fr", "A1", "same-id").first())
        assertFalse(reopened.hasDraft("fr", "A2", "same-id").first())
        assertEquals(LessonQuestionDraft(), reopened.readDraft("en", "A1", "same-id"))
        assertEquals(checked, reopened.readDraft("fr", "A1", "same-id").restoredFor(listOf(first, second)))

        val partial = checked.copy(answers = checked.answers + (second.id to "2,0"), checked = false)
        prefs.saveDraft("fr", "A1", "same-id", partial)
        assertEquals(partial, reopened.readDraft("fr", "A1", "same-id").restoredFor(listOf(first, second)))
    }

    @Test
    fun reopeningWhileTheLastAnswerIsSavingWaitsForThatWrite() = runTest {
        val store = Store()
        val prefs = LessonAnswerPrefs(store)
        val draft = LessonQuestionDraft("first", mapOf("first" to "2,0"))
        val gate = CompletableDeferred<Unit>()
        store.writeGate = gate

        launch { prefs.saveDraft("fr", "A1", "same-id", draft) }
        val reopened = async { prefs.readDraft("fr", "A1", "same-id") }
        testScheduler.runCurrent()
        assertFalse(reopened.isCompleted)

        gate.complete(Unit)
        assertEquals(draft, reopened.await())
    }

    @Test
    fun changedLessonRestartsAtTheFirstMissingAnswerAndFiltersInvalidAnswers() {
        val inserted = question("inserted")
        val current = question("current")
        val removed = question("removed")
        val draft = LessonQuestionDraft(
            current.id,
            mapOf(current.id to "2,0,1", inserted.id to "1,1,2", removed.id to "2,0,1"),
            checked = true,
        )
        assertEquals(
            LessonQuestionDraft(inserted.id, mapOf(current.id to "2,0,1"), checked = false),
            draft.restoredFor(listOf(inserted, current)),
        )
    }

    @Test
    fun submittingClearsOnlyThisDraftAndKeepsTheBestScoreInTheSameWrite() = runTest {
        val store = Store()
        val prefs = LessonAnswerPrefs(store)
        val draft = LessonQuestionDraft("first", mapOf("first" to "2,0,1"), checked = true)
        prefs.record("finished", 3)
        prefs.saveDraft("fr", "A1", "finished", draft)
        prefs.saveDraft("fr", "A1", "another", draft)
        prefs.finishPractice("fr", "A1", "finished", 1)

        val reopened = LessonAnswerPrefs(store)
        assertFalse(reopened.hasDraft("fr", "A1", "finished").first())
        assertEquals(LessonQuestionDraft(), reopened.readDraft("fr", "A1", "finished"))
        assertEquals(draft, reopened.readDraft("fr", "A1", "another"))
        assertEquals(mapOf("finished" to 3), reopened.best.first())

        reopened.finishPractice("fr", "A1", "another", 2)
        assertEquals(mapOf("finished" to 3, "another" to 2), prefs.best.first())
        assertFalse(prefs.hasDraft("fr", "A1", "another").first())
    }
}
