package com.ziaee.zabankhan.backup

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.ziaee.zabankhan.data.TextDocument
import com.ziaee.zabankhan.data.VocabEntry
import com.ziaee.zabankhan.data.VocabList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SignInPromptTest {
    private val dayMs = 24 * 60 * 60 * 1000L
    private val dismissedAt = 60 * dayMs

    @Test fun requiresConfiguredDisconnectedAccountAndUserContent() {
        assertFalse(shouldShowSignInCard(false, false, true, 0, 0, 0))
        assertFalse(shouldShowSignInCard(true, true, true, 0, 0, 0))
        assertFalse(shouldShowSignInCard(true, false, false, 0, 0, 0))
        assertTrue(shouldShowSignInCard(true, false, true, 0, 0, 0))
        assertFalse(shouldShowSignInCard(true, false, true, 3, 0, 365 * dayMs))
        assertFalse(shouldShowSignInCard(true, false, true, 4, 0, 365 * dayMs))
    }

    @Test fun showsAtSevenAndThirtyDayBoundaries() {
        assertFalse(showAfterDismissal(1, 7 * dayMs - 1))
        assertTrue(showAfterDismissal(1, 7 * dayMs))
        assertFalse(showAfterDismissal(2, 30 * dayMs - 1))
        assertTrue(showAfterDismissal(2, 30 * dayMs))
    }

    @Test fun appliesTheWaitInBothClockDirections() {
        assertFalse(showAfterDismissal(1, -1))
        assertTrue(showAfterDismissal(1, -365 * dayMs))
        assertFalse(showAfterDismissal(2, -30 * dayMs + 1))
        assertTrue(showAfterDismissal(2, -30 * dayMs))
    }

    @Test fun tenUserWordsAcrossLanguagesQualify() {
        val userList = VocabList(id = 1, lang = "de", name = "My words")
        val words = List(9) { VocabEntry(lang = "en", word = "word $it") }
        val tenth = VocabEntry(lang = "de", word = "Wort", listId = userList.id)
        assertFalse(hasSomethingToLose(words, listOf(userList), emptyList()))
        assertTrue(hasSomethingToLose(words + tenth, listOf(userList), emptyList()))
    }

    @Test fun datasetPackAndLessonWordsDoNotQualify() {
        val pack = VocabList(id = 1, lang = "en", name = "Pack", datasetPackKey = "pack")
        val lesson = VocabList(id = 2, lang = "en", name = "Lesson", datasetLesson = "lesson")
        val words = List(9) { VocabEntry(lang = "en", word = "word $it") }
        val bundledWords = listOf(
            VocabEntry(lang = "en", word = "pack word", listId = pack.id),
            VocabEntry(lang = "en", word = "lesson word", listId = lesson.id),
        )
        assertFalse(hasSomethingToLose(words + bundledWords, listOf(pack, lesson), emptyList()))
    }

    @Test fun countsUserTextsAndImportedPdfsButExcludesBundledTexts() {
        val userText = TextDocument(lang = "de", title = "My text", body = "Hallo")
        val importedPdf = userText.copy(pdfPath = "sample.pdf", externalKey = "import:pdf:de:sample")
        val bundledTexts = listOf(
            userText.copy(externalKey = "dataset:text"),
            userText.copy(externalKey = "learning:text"),
        )
        assertFalse(hasSomethingToLose(emptyList(), emptyList(), bundledTexts))
        assertTrue(hasSomethingToLose(emptyList(), emptyList(), listOf(userText)))
        assertTrue(hasSomethingToLose(emptyList(), emptyList(), listOf(importedPdf)))
    }

    @Test fun dismissalsPersistTheirCountAndLatestTimeAndCanBeFinished() = runTest {
        val store = Store()
        val prefs = BackupPrefs(store)
        assertEquals(0 to 0L, prefs.signInPrompt.first())
        prefs.recordSignInDismissal(100L)
        assertEquals(1 to 100L, prefs.signInPrompt.first())
        prefs.recordSignInDismissal(200L)
        assertEquals(2 to 200L, BackupPrefs(store).signInPrompt.first())
        prefs.finishSignInPrompt()
        assertEquals(3 to 200L, BackupPrefs(store).signInPrompt.first())
    }

    private fun showAfterDismissal(count: Int, elapsedMs: Long) =
        shouldShowSignInCard(true, false, true, count, dismissedAt, dismissedAt + elapsedMs)

    private class Store : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())

        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
            transform(data.value).also { data.value = it }
    }
}
