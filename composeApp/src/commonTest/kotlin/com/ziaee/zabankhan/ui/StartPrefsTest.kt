package com.ziaee.zabankhan.ui

import androidx.compose.ui.geometry.Rect
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class StartPrefsTest {
    @Test fun existingLearnersKeepTheCompactHomeWithoutAHomeTour() = runTest {
        val state = StartPrefs(MemoryStore()).state.first()
        assertEquals(HomeView.COMPACT, state.homeView)
        assertFalse(state.tourDue(TourSection.HOME))
        assertTrue(state.tourDue(TourSection.READER))
    }

    @Test fun aTourShowsOnceAndCanBeReplayed() = runTest {
        val prefs = StartPrefs(MemoryStore())
        prefs.setHomeView(HomeView.GUIDE)
        assertTrue(prefs.state.first().tourDue(TourSection.HOME))
        prefs.finishTour(TourSection.HOME)
        assertFalse(prefs.state.first().tourDue(TourSection.HOME))
        prefs.setHomeView(HomeView.COMPACT)
        prefs.replayTour(TourSection.HOME)
        assertTrue(prefs.state.first().tourDue(TourSection.HOME))
        prefs.finishTour(TourSection.HOME)
        assertFalse(prefs.state.first().tourDue(TourSection.HOME))
    }

    @Test fun aSkippedAlphabetIsRememberedPerLanguage() = runTest {
        val prefs = StartPrefs(MemoryStore())
        prefs.skipAlphabet("ru")
        prefs.skipAlphabet("it")
        assertEquals(setOf("ru", "it"), prefs.state.first().alphabetSkipped)
    }

    @Test fun aTourLeavesOutPartsThatTheScreenDoesNotHave() {
        val tour = TourState(StartPrefs(MemoryStore()))
        val old = Any()
        val new = Any()
        assertFalse(tour.start(TourSection.VIDEO, emptySet()) {})
        tour.place(TourTarget.SUBTITLE, old, Rect(0f, 0f, 10f, 10f), true)
        tour.place(TourTarget.SUBTITLE, new, Rect(0f, 5f, 10f, 15f), true)
        tour.leave(TourTarget.SUBTITLE, old)
        tour.place(TourTarget.PRACTICE, old, Rect(0f, 0f, 5f, 5f), true)
        assertTrue(tour.start(TourSection.VIDEO, emptySet()) {})
        assertEquals(listOf(TourTarget.SUBTITLE, TourTarget.PRACTICE), tour.run?.steps?.map { it.target })
        assertTrue(tour.next())
        assertFalse(tour.next())
    }

    private class MemoryStore : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            transform(data.value).also { data.value = it }
    }
}
