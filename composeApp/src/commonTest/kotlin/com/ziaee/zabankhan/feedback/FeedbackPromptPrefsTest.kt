package com.ziaee.zabankhan.feedback

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FeedbackPromptPrefsTest {
    private class Store : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())

        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
            transform(data.value).also { data.value = it }
    }

    private val firstDay = LocalDate(2026, 12, 3)
    private val secondDay = LocalDate(2026, 12, 5)
    private val thirdDay = LocalDate(2026, 12, 8)
    private val laterDay = LocalDate(2026, 12, 9)

    @Test fun invitationAppearsOnlyOnTheThirdDistinctDay() = runTest {
        val store = Store()
        val prefs = FeedbackPromptPrefs(store)
        repeat(5) { prefs.recordHomeVisit(firstDay) }
        prefs.recordHomeVisit(secondDay)
        assertFalse(prefs.showOn(secondDay).first())

        val reopened = FeedbackPromptPrefs(store)
        reopened.recordHomeVisit(thirdDay)
        assertTrue(reopened.showOn(thirdDay).first())
        reopened.recordHomeVisit(laterDay)
        assertFalse(reopened.showOn(laterDay).first())
    }

    @Test fun dismissingOrOpeningTheFormPreventsAnotherInvitation() = runTest {
        val store = Store()
        val prefs = FeedbackPromptPrefs(store)
        listOf(firstDay, secondDay, thirdDay).forEach { prefs.recordHomeVisit(it) }
        assertTrue(prefs.showOn(thirdDay).first())
        prefs.dismiss()
        val reopened = FeedbackPromptPrefs(store)
        listOf(firstDay, secondDay, thirdDay, laterDay).forEach { reopened.recordHomeVisit(it) }
        assertFalse(reopened.showOn(thirdDay).first())
        assertFalse(reopened.showOn(laterDay).first())
    }
}
