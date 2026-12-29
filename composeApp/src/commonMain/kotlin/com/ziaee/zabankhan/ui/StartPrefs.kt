package com.ziaee.zabankhan.ui

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** GUIDE leads with the next step and explains each section; COMPACT is the original dashboard. */
enum class HomeView { GUIDE, COMPACT }

internal data class StartState(
    val homeView: HomeView = HomeView.COMPACT,
    /** Languages whose alphabet the learner already knows. */
    val alphabetSkipped: Set<String> = emptySet(),
    val toursSeen: Set<String> = emptySet(),
    /** A tour asked for again in Settings; it opens on the next visit to its section. */
    val replay: String? = null,
) {
    fun tourDue(section: TourSection) = replay == section.name ||
        section.name !in toursSeen && (section != TourSection.HOME || homeView == HomeView.GUIDE)
}

/** What helps a new learner find the way: the Home layout and the short tours. */
class StartPrefs(private val store: DataStore<Preferences>) {
    internal val state: Flow<StartState> = store.data.map { prefs ->
        StartState(
            // Without a stored choice the learner is not new, so Home stays as they know it.
            HomeView.entries.firstOrNull { it.name == prefs[homeViewKey] } ?: HomeView.COMPACT,
            prefs[alphabetSkippedKey].orEmpty(), prefs[toursSeenKey].orEmpty(), prefs[replayKey],
        )
    }.distinctUntilChanged()

    suspend fun setHomeView(view: HomeView) { store.edit { it[homeViewKey] = view.name } }

    suspend fun skipAlphabet(language: String) { store.edit { it[alphabetSkippedKey] = it[alphabetSkippedKey].orEmpty() + language } }

    internal suspend fun finishTour(section: TourSection) {
        store.edit { prefs ->
            prefs[toursSeenKey] = prefs[toursSeenKey].orEmpty() + section.name
            if (prefs[replayKey] == section.name) prefs.remove(replayKey)
        }
    }

    internal suspend fun replayTour(section: TourSection) { store.edit { it[replayKey] = section.name } }

    private companion object {
        val homeViewKey = stringPreferencesKey("home_view")
        val alphabetSkippedKey = stringSetPreferencesKey("alphabet_skipped")
        val toursSeenKey = stringSetPreferencesKey("tours_seen")
        val replayKey = stringPreferencesKey("tour_replay")
    }
}
